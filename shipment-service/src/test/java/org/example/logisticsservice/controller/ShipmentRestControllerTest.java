package org.example.logisticsservice.controller;

import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.example.logisticsservice.dto.UpdateStatusDto;
import org.example.logisticsservice.exception.DuplicateTrackingNumberException;
import org.example.logisticsservice.exception.ShipmentNotFoundException;
import org.example.logisticsservice.dto.DeliveryQuoteDto;
import org.example.logisticsservice.service.DeliveryQuoteService;
import org.example.logisticsservice.service.ShipmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShipmentRestControllerTest {

    @Mock
    private ShipmentService shipmentService;

    @Mock
    private DeliveryQuoteService deliveryQuoteService;

    @InjectMocks
    private ShipmentRestController controller;

    private ShipmentResponseDto dto(Long id, String tracking) {
        return ShipmentResponseDto.builder().id(id).trackingNumber(tracking).status(ShipmentStatus.CREATED).build();
    }

    @Test
    @DisplayName("getAllShipments: 200 with list from service")
    void getAllShipments_returnsOkWithServiceResult() {
        // Arrange
        List<ShipmentResponseDto> dtos = List.of(dto(1L, "TRK-1"), dto(2L, "TRK-2"));
        when(shipmentService.getAllShipments()).thenReturn(dtos);

        // Act
        ResponseEntity<List<ShipmentResponseDto>> response = controller.getAllShipments();

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(dtos);
    }

    @Test
    @DisplayName("getShipmentById: 200 with DTO from service")
    void getShipmentById_whenExists_returnsOk() {
        // Arrange
        when(shipmentService.getShipmentById(1L)).thenReturn(dto(1L, "TRK-1"));

        // Act
        ResponseEntity<ShipmentResponseDto> response = controller.getShipmentById(1L);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getShipmentById: propagates ShipmentNotFoundException to exception handler")
    void getShipmentById_whenNotFound_propagatesException() {
        // Arrange
        when(shipmentService.getShipmentById(9L)).thenThrow(new ShipmentNotFoundException("Shipment with id 9 not found"));

        // Act + Assert
        assertThatThrownBy(() -> controller.getShipmentById(9L))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with id 9 not found");
    }

    @Test
    @DisplayName("getShipmentByTrackingNumber: 200 with DTO from service")
    void getShipmentByTrackingNumber_whenExists_returnsOk() {
        // Arrange
        when(shipmentService.getShipmentByTrackingNumber("TRK-1")).thenReturn(dto(1L, "TRK-1"));

        // Act
        ResponseEntity<ShipmentResponseDto> response = controller.getShipmentByTrackingNumber("TRK-1");

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getTrackingNumber()).isEqualTo("TRK-1");
    }

    @Test
    @DisplayName("createShipment: returns body from service (201 comes from @PostCreated, see PostCreatedTest)")
    void createShipment_whenValid_returnsCreatedDto() {
        // Arrange
        CreateShipmentDto request = CreateShipmentDto.builder().trackingNumber("TRK-NEW").build();
        when(shipmentService.createShipment(request)).thenReturn(dto(5L, "TRK-NEW"));

        // Act
        ShipmentResponseDto response = controller.createShipment(request);

        // Assert
        assertThat(response.getId()).isEqualTo(5L);
        verify(shipmentService).createShipment(request);
    }

    @Test
    @DisplayName("createShipment: propagates DuplicateTrackingNumberException")
    void createShipment_whenDuplicate_propagatesException() {
        // Arrange
        CreateShipmentDto request = CreateShipmentDto.builder().trackingNumber("TRK-DUP").build();
        when(shipmentService.createShipment(request)).thenThrow(new DuplicateTrackingNumberException("duplicate"));

        // Act + Assert
        assertThatThrownBy(() -> controller.createShipment(request))
                .isInstanceOf(DuplicateTrackingNumberException.class);
    }

    @Test
    @DisplayName("updateShipment: 200 and delegates id + DTO to service")
    void updateShipment_whenExists_returnsOk() {
        // Arrange
        UpdateShipmentDto request = UpdateShipmentDto.builder().destination("Kharkiv").build();
        when(shipmentService.updateShipment(1L, request)).thenReturn(dto(1L, "TRK-1"));

        // Act
        ResponseEntity<ShipmentResponseDto> response = controller.updateShipment(1L, request);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(shipmentService).updateShipment(1L, request);
    }

    @Test
    @DisplayName("updateStatus: 200 and delegates id + status DTO to service")
    void updateStatus_whenExists_returnsOk() {
        // Arrange
        UpdateStatusDto request = new UpdateStatusDto(ShipmentStatus.DELIVERED);
        ShipmentResponseDto delivered = dto(1L, "TRK-1");
        delivered.setStatus(ShipmentStatus.DELIVERED);
        when(shipmentService.updateShipmentStatus(1L, request)).thenReturn(delivered);

        // Act
        ResponseEntity<ShipmentResponseDto> response = controller.updateStatus(1L, request);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
    }

    @Test
    @DisplayName("deleteShipment: 204 No Content and calls service")
    void deleteShipment_whenExists_returnsNoContent() {
        // Act
        ResponseEntity<Void> response = controller.deleteShipment(1L);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(response.getBody()).isNull();
        verify(shipmentService).deleteShipment(1L);
    }

    @Test
    @DisplayName("deleteShipment: propagates ShipmentNotFoundException")
    void deleteShipment_whenNotFound_propagatesException() {
        // Arrange
        doThrow(new ShipmentNotFoundException("Shipment with id 404 not found"))
                .when(shipmentService).deleteShipment(404L);

        // Act + Assert
        assertThatThrownBy(() -> controller.deleteShipment(404L))
                .isInstanceOf(ShipmentNotFoundException.class)
                .hasMessage("Shipment with id 404 not found");
    }

    @Test
    @DisplayName("getDeliveryQuote (ЛР5): 200 with combined quote from DeliveryQuoteService")
    void getDeliveryQuote_returnsOkWithQuote() {
        // Arrange
        DeliveryQuoteDto quote = DeliveryQuoteDto.builder().shipmentId(1L).complete(true).build();
        when(deliveryQuoteService.quote(1L)).thenReturn(quote);

        // Act
        ResponseEntity<DeliveryQuoteDto> response = controller.getDeliveryQuote(1L);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(quote);
    }
}
