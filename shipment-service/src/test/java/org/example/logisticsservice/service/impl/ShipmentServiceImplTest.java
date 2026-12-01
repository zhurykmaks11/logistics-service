package org.example.logisticsservice.service.impl;

import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.example.logisticsservice.dto.UpdateStatusDto;
import org.example.logisticsservice.exception.DuplicateTrackingNumberException;
import org.example.logisticsservice.exception.ShipmentNotFoundException;
import org.example.logisticsservice.mapper.ShipmentMapper;
import org.example.logisticsservice.notification.ShipmentNotificationService;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShipmentServiceImplTest {

    @Mock
    private ShipmentRepository shipmentRepository;

    @Mock
    private ShipmentMapper shipmentMapper;

    @Mock
    private ShipmentNotificationService notificationService;

    @InjectMocks
    private ShipmentServiceImpl shipmentService;


    private Shipment shipment(Long id, String tracking) {
        return Shipment.builder()
                .id(id)
                .trackingNumber(tracking)
                .senderLocation("Kyiv")
                .destination("Lviv")
                .weight(10.5)
                .cargoType(CargoType.STANDARD)
                .status(ShipmentStatus.CREATED)
                .build();
    }

    private ShipmentResponseDto dto(Long id, String tracking) {
        return ShipmentResponseDto.builder()
                .id(id)
                .trackingNumber(tracking)
                .status(ShipmentStatus.CREATED)
                .build();
    }


    @Test
    @DisplayName("getAllShipments: returns mapped list when shipments exist")
    void getAllShipments_whenShipmentsExist_returnsDtoList() {
        // Arrange
        List<Shipment> entities = List.of(shipment(1L, "TRK-1"), shipment(2L, "TRK-2"));
        List<ShipmentResponseDto> dtos = List.of(dto(1L, "TRK-1"), dto(2L, "TRK-2"));
        when(shipmentRepository.findAll()).thenReturn(entities);
        when(shipmentMapper.toDtoList(entities)).thenReturn(dtos);

        // Act
        List<ShipmentResponseDto> result = shipmentService.getAllShipments();

        // Assert
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getTrackingNumber()).isEqualTo("TRK-1");
        assertThat(result.get(1).getTrackingNumber()).isEqualTo("TRK-2");
    }

    @Test
    @DisplayName("getAllShipments: returns empty list when there are no shipments")
    void getAllShipments_whenNoShipments_returnsEmptyList() {
        // Arrange
        when(shipmentRepository.findAll()).thenReturn(List.of());
        when(shipmentMapper.toDtoList(List.of())).thenReturn(List.of());

        // Act
        List<ShipmentResponseDto> result = shipmentService.getAllShipments();

        // Assert
        assertThat(result).isEmpty();
    }


    @Test
    @DisplayName("getShipmentById: returns DTO when shipment exists")
    void getShipmentById_whenShipmentExists_returnsDto() {
        // Arrange
        Shipment entity = shipment(1L, "TRK-1");
        when(shipmentRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(shipmentMapper.toDto(entity)).thenReturn(dto(1L, "TRK-1"));

        // Act
        ShipmentResponseDto result = shipmentService.getShipmentById(1L);

        // Assert
        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getTrackingNumber()).isEqualTo("TRK-1");
    }

    @Test
    @DisplayName("getShipmentById: throws ShipmentNotFoundException when id is unknown")
    void getShipmentById_whenNotFound_throwsShipmentNotFoundException() {
        // Arrange
        when(shipmentRepository.findById(99L)).thenReturn(Optional.empty());

        // Act + Assert
        assertThatThrownBy(() -> shipmentService.getShipmentById(99L))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with id 99 not found");
    }

    @Test
    @DisplayName("getShipmentByTrackingNumber: returns DTO when tracking number exists")
    void getShipmentByTrackingNumber_whenExists_returnsDto() {
        // Arrange
        Shipment entity = shipment(1L, "TRK-1");
        when(shipmentRepository.findByTrackingNumber("TRK-1")).thenReturn(Optional.of(entity));
        when(shipmentMapper.toDto(entity)).thenReturn(dto(1L, "TRK-1"));

        // Act
        ShipmentResponseDto result = shipmentService.getShipmentByTrackingNumber("TRK-1");

        // Assert
        assertThat(result.getTrackingNumber()).isEqualTo("TRK-1");
    }

    @Test
    @DisplayName("getShipmentByTrackingNumber: throws when tracking number is unknown")
    void getShipmentByTrackingNumber_whenNotFound_throwsShipmentNotFoundException() {
        // Arrange
        when(shipmentRepository.findByTrackingNumber("NOPE")).thenReturn(Optional.empty());

        // Act + Assert
        assertThatThrownBy(() -> shipmentService.getShipmentByTrackingNumber("NOPE"))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with tracking number NOPE not found");
    }

    @Test
    @DisplayName("createShipment: saves mapped entity and returns DTO (ArgumentCaptor)")
    void createShipment_whenValidDto_savesEntityAndReturnsDto() {
        // Arrange
        CreateShipmentDto createDto = CreateShipmentDto.builder()
                .trackingNumber("TRK-NEW")
                .senderLocation("Kyiv")
                .destination("Odesa")
                .weight(5.0)
                .cargoType(CargoType.FRAGILE)
                .build();
        Shipment mapped = shipment(null, "TRK-NEW");
        mapped.setDestination("Odesa");
        mapped.setCargoType(CargoType.FRAGILE);
        Shipment saved = shipment(7L, "TRK-NEW");
        when(shipmentRepository.existsByTrackingNumber("TRK-NEW")).thenReturn(false);
        when(shipmentMapper.toEntity(createDto)).thenReturn(mapped);
        when(shipmentRepository.save(mapped)).thenReturn(saved);
        when(shipmentMapper.toDto(saved)).thenReturn(dto(7L, "TRK-NEW"));

        // Act
        ShipmentResponseDto result = shipmentService.createShipment(createDto);

        // Assert
        ArgumentCaptor<Shipment> captor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepository).save(captor.capture());
        assertThat(captor.getValue().getTrackingNumber()).isEqualTo("TRK-NEW");
        assertThat(captor.getValue().getDestination()).isEqualTo("Odesa");
        assertThat(captor.getValue().getCargoType()).isEqualTo(CargoType.FRAGILE);
        assertThat(result.getId()).isEqualTo(7L);
        // ЛР5: лист водію поставлено у фон з результатом операції
        verify(notificationService).sendShipmentNotification(result);
    }

    @Test
    @DisplayName("createShipment: throws on duplicate tracking number and never saves")
    void createShipment_whenDuplicateTrackingNumber_throwsAndDoesNotSave() {
        // Arrange
        CreateShipmentDto createDto = CreateShipmentDto.builder().trackingNumber("TRK-DUP").build();
        when(shipmentRepository.existsByTrackingNumber("TRK-DUP")).thenReturn(true);

        // Act + Assert
        assertThatThrownBy(() -> shipmentService.createShipment(createDto))
                .isInstanceOf(DuplicateTrackingNumberException.class)
                .hasMessage("Shipment with tracking number TRK-DUP already exists");
        verify(shipmentRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }


    @Test
    @DisplayName("updateShipment: applies DTO to entity, saves and returns DTO")
    void updateShipment_whenExists_updatesAndReturnsDto() {
        // Arrange
        Shipment existing = shipment(1L, "TRK-1");
        UpdateShipmentDto updateDto = UpdateShipmentDto.builder()
                .destination("Kharkiv")
                .status(ShipmentStatus.IN_TRANSIT)
                .build();
        when(shipmentRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(shipmentRepository.save(existing)).thenReturn(existing);
        when(shipmentMapper.toDto(existing)).thenReturn(dto(1L, "TRK-1"));

        // Act
        ShipmentResponseDto result = shipmentService.updateShipment(1L, updateDto);

        // Assert
        verify(shipmentMapper).updateEntityFromDto(updateDto, existing);
        verify(shipmentRepository).save(existing);
        assertThat(result.getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("updateShipment: throws when shipment does not exist and never saves")
    void updateShipment_whenNotFound_throwsAndDoesNotSave() {
        // Arrange
        when(shipmentRepository.findById(5L)).thenReturn(Optional.empty());

        // Act + Assert
        assertThatThrownBy(() -> shipmentService.updateShipment(5L, new UpdateShipmentDto()))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with id 5 not found");
        verify(shipmentRepository, never()).save(any());
    }


    @Test
    @DisplayName("updateShipmentStatus: changes status and saves (ArgumentCaptor)")
    void updateShipmentStatus_whenExists_changesStatusAndSaves() {
        // Arrange
        Shipment existing = shipment(1L, "TRK-1");
        when(shipmentRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(shipmentRepository.save(existing)).thenReturn(existing);
        when(shipmentMapper.toDto(existing)).thenReturn(dto(1L, "TRK-1"));

        // Act
        shipmentService.updateShipmentStatus(1L, new UpdateStatusDto(ShipmentStatus.DELIVERED));

        // Assert
        ArgumentCaptor<Shipment> captor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        verify(notificationService).sendShipmentNotification(any(ShipmentResponseDto.class));
    }

    @Test
    @DisplayName("updateShipmentStatus: throws when shipment does not exist and never saves")
    void updateShipmentStatus_whenNotFound_throwsAndDoesNotSave() {
        // Arrange
        when(shipmentRepository.findById(8L)).thenReturn(Optional.empty());

        // Act + Assert
        assertThatThrownBy(() -> shipmentService.updateShipmentStatus(8L, new UpdateStatusDto(ShipmentStatus.DELIVERED)))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with id 8 not found");
        verify(shipmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("deleteShipment: deletes by id when shipment exists")
    void deleteShipment_whenExists_deletesById() {
        // Arrange
        when(shipmentRepository.existsById(1L)).thenReturn(true);

        // Act
        shipmentService.deleteShipment(1L);

        // Assert
        verify(shipmentRepository).deleteById(1L);
    }

    @Test
    @DisplayName("deleteShipment: throws when shipment does not exist and never deletes")
    void deleteShipment_whenNotFound_throwsAndDoesNotDelete() {
        // Arrange
        when(shipmentRepository.existsById(404L)).thenReturn(false);

        // Act + Assert
        assertThatThrownBy(() -> shipmentService.deleteShipment(404L))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with id 404 not found");
        verify(shipmentRepository, never()).deleteById(any());
    }

    @ParameterizedTest(name = "updateShipmentStatus: updates status successfully to {0}")
    @EnumSource(value = ShipmentStatus.class, names = {"IN_TRANSIT", "DELIVERED", "CANCELLED"})
    @DisplayName("updateShipmentStatus: parameterized test across multiple target statuses")
    void updateShipmentStatus_parameterized_updatesToVariousStatuses(ShipmentStatus targetStatus) {
        // Arrange
        Shipment existing = shipment(1L, "TRK-PARAM");
        when(shipmentRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(shipmentRepository.save(existing)).thenReturn(existing);
        when(shipmentMapper.toDto(existing)).thenReturn(dto(1L, "TRK-PARAM"));

        // Act
        ShipmentResponseDto result = shipmentService.updateShipmentStatus(1L, new UpdateStatusDto(targetStatus));

        // Assert
        ArgumentCaptor<Shipment> captor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(targetStatus);
        assertThat(result).isNotNull();
    }

    @ParameterizedTest(name = "getShipmentByTrackingNumber: finds shipment for tracking {0}")
    @ValueSource(strings = {"TRK-100", "TRK-200", "TRK-ABC-999"})
    @DisplayName("getShipmentByTrackingNumber: parameterized test with various tracking formats")
    void getShipmentByTrackingNumber_parameterized_findsShipment(String trackingNumber) {
        // Arrange
        Shipment entity = shipment(10L, trackingNumber);
        when(shipmentRepository.findByTrackingNumber(trackingNumber)).thenReturn(Optional.of(entity));
        when(shipmentMapper.toDto(entity)).thenReturn(dto(10L, trackingNumber));

        // Act
        ShipmentResponseDto result = shipmentService.getShipmentByTrackingNumber(trackingNumber);

        // Assert
        assertThat(result.getTrackingNumber()).isEqualTo(trackingNumber);
        verify(shipmentRepository).findByTrackingNumber(trackingNumber);
    }
}
