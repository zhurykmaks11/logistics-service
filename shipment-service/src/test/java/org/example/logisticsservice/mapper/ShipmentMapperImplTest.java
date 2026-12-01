package org.example.logisticsservice.mapper;

import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ShipmentMapperImplTest {

    private final ShipmentMapper mapper = new ShipmentMapperImpl();

    private Shipment shipment() {
        return Shipment.builder()
                .id(3L)
                .trackingNumber("TRK-3")
                .senderLocation("Kyiv")
                .destination("Lviv")
                .weight(12.5)
                .cargoType(CargoType.PERISHABLE)
                .status(ShipmentStatus.IN_TRANSIT)
                .assignedDriver("Ivan")
                .createdAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH.plusSeconds(60))
                .build();
    }

    @Test
    @DisplayName("toDto: copies every field of the entity")
    void toDto_whenEntityGiven_copiesAllFields() {
        // Arrange
        Shipment entity = shipment();

        // Act
        ShipmentResponseDto dto = mapper.toDto(entity);

        // Assert
        assertThat(dto.getId()).isEqualTo(3L);
        assertThat(dto.getTrackingNumber()).isEqualTo("TRK-3");
        assertThat(dto.getSenderLocation()).isEqualTo("Kyiv");
        assertThat(dto.getDestination()).isEqualTo("Lviv");
        assertThat(dto.getWeight()).isEqualTo(12.5);
        assertThat(dto.getCargoType()).isEqualTo(CargoType.PERISHABLE);
        assertThat(dto.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
        assertThat(dto.getAssignedDriver()).isEqualTo("Ivan");
        assertThat(dto.getCreatedAt()).isEqualTo(Instant.EPOCH);
        assertThat(dto.getUpdatedAt()).isEqualTo(Instant.EPOCH.plusSeconds(60));
    }

    @Test
    @DisplayName("toDto: returns null for null entity")
    void toDto_whenNull_returnsNull() {
        // Act
        ShipmentResponseDto dto = mapper.toDto(null);

        // Assert
        assertThat(dto).isNull();
    }

    @Test
    @DisplayName("toDtoList: maps each entity preserving order")
    void toDtoList_whenEntitiesGiven_mapsEachInOrder() {
        // Arrange
        Shipment first = shipment();
        Shipment second = shipment();
        second.setTrackingNumber("TRK-4");

        // Act
        List<ShipmentResponseDto> result = mapper.toDtoList(List.of(first, second));

        // Assert
        assertThat(result).extracting(ShipmentResponseDto::getTrackingNumber)
                .containsExactly("TRK-3", "TRK-4");
    }

    @Test
    @DisplayName("toDtoList: returns null for null list")
    void toDtoList_whenNull_returnsNull() {
        // Act
        List<ShipmentResponseDto> result = mapper.toDtoList(null);

        // Assert
        assertThat(result).isNull();
    }

    @Test
    @DisplayName("toEntity: sets status CREATED and leaves id/timestamps empty")
    void toEntity_whenDtoGiven_setsCreatedStatusAndIgnoresId() {
        // Arrange
        CreateShipmentDto dto = CreateShipmentDto.builder()
                .trackingNumber("TRK-NEW")
                .senderLocation("Odesa")
                .destination("Dnipro")
                .weight(4.0)
                .cargoType(CargoType.HAZARDOUS)
                .assignedDriver("Petro")
                .build();

        // Act
        Shipment entity = mapper.toEntity(dto);

        // Assert
        assertThat(entity.getStatus()).isEqualTo(ShipmentStatus.CREATED);
        assertThat(entity.getId()).isNull();
        assertThat(entity.getCreatedAt()).isNull();
        assertThat(entity.getUpdatedAt()).isNull();
        assertThat(entity.getTrackingNumber()).isEqualTo("TRK-NEW");
        assertThat(entity.getSenderLocation()).isEqualTo("Odesa");
        assertThat(entity.getDestination()).isEqualTo("Dnipro");
        assertThat(entity.getWeight()).isEqualTo(4.0);
        assertThat(entity.getCargoType()).isEqualTo(CargoType.HAZARDOUS);
        assertThat(entity.getAssignedDriver()).isEqualTo("Petro");
    }

    @Test
    @DisplayName("toEntity: returns null for null DTO")
    void toEntity_whenNull_returnsNull() {
        // Act
        Shipment entity = mapper.toEntity(null);

        // Assert
        assertThat(entity).isNull();
    }

    @Test
    @DisplayName("updateEntityFromDto: overwrites editable fields, keeps id and tracking number")
    void updateEntityFromDto_whenDtoGiven_updatesEditableFieldsOnly() {
        // Arrange
        Shipment entity = shipment();
        UpdateShipmentDto dto = UpdateShipmentDto.builder()
                .senderLocation("Kharkiv")
                .destination("Poltava")
                .weight(1.5)
                .cargoType(CargoType.FRAGILE)
                .status(ShipmentStatus.DELIVERED)
                .assignedDriver("Olena")
                .build();

        // Act
        mapper.updateEntityFromDto(dto, entity);

        // Assert
        assertThat(entity.getId()).isEqualTo(3L);
        assertThat(entity.getTrackingNumber()).isEqualTo("TRK-3");
        assertThat(entity.getCreatedAt()).isEqualTo(Instant.EPOCH);
        assertThat(entity.getSenderLocation()).isEqualTo("Kharkiv");
        assertThat(entity.getDestination()).isEqualTo("Poltava");
        assertThat(entity.getWeight()).isEqualTo(1.5);
        assertThat(entity.getCargoType()).isEqualTo(CargoType.FRAGILE);
        assertThat(entity.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(entity.getAssignedDriver()).isEqualTo("Olena");
    }

    @Test
    @DisplayName("updateEntityFromDto: null DTO leaves entity unchanged")
    void updateEntityFromDto_whenDtoNull_leavesEntityUnchanged() {
        // Arrange
        Shipment entity = shipment();

        // Act
        mapper.updateEntityFromDto(null, entity);

        // Assert
        assertThat(entity.getDestination()).isEqualTo("Lviv");
        assertThat(entity.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
    }
}
