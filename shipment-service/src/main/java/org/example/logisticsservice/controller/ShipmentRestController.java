package org.example.logisticsservice.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.logisticsservice.annotation.CurrentUsername;
import org.example.logisticsservice.annotation.PostCreated;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.DeliveryQuoteDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.example.logisticsservice.dto.UpdateStatusDto;
import org.example.logisticsservice.service.DeliveryQuoteService;
import org.example.logisticsservice.service.ShipmentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/shipments")
@RequiredArgsConstructor
public class ShipmentRestController {

    private final ShipmentService shipmentService;
    private final DeliveryQuoteService deliveryQuoteService;

    @GetMapping
    public ResponseEntity<List<ShipmentResponseDto>> getAllShipments() {
        return ResponseEntity.ok(shipmentService.getAllShipments());
    }

    @GetMapping("/my")
    public ResponseEntity<List<ShipmentResponseDto>> getMyShipments(@CurrentUsername String username) {
        List<ShipmentResponseDto> mine = shipmentService.getAllShipments().stream()
                .filter(shipment -> username.equalsIgnoreCase(shipment.getAssignedDriver()))
                .toList();
        return ResponseEntity.ok(mine);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ShipmentResponseDto> getShipmentById(@PathVariable Long id) {
        return ResponseEntity.ok(shipmentService.getShipmentById(id));
    }

    @GetMapping("/{id}/quote")
    public ResponseEntity<DeliveryQuoteDto> getDeliveryQuote(@PathVariable Long id) {
        return ResponseEntity.ok(deliveryQuoteService.quote(id));
    }

    @GetMapping("/tracking/{trackingNumber}")
    public ResponseEntity<ShipmentResponseDto> getShipmentByTrackingNumber(@PathVariable String trackingNumber) {
        return ResponseEntity.ok(shipmentService.getShipmentByTrackingNumber(trackingNumber));
    }

    /*ЛР3, Тип 2: @PostCreated = @PostMapping + @ResponseStatus(HttpStatus.CREATED).*/
    @PostCreated
    public ShipmentResponseDto createShipment(@Valid @RequestBody CreateShipmentDto dto) {
        return shipmentService.createShipment(dto);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ShipmentResponseDto> updateShipment(
            @PathVariable Long id,
            @Valid @RequestBody UpdateShipmentDto dto) {
        return ResponseEntity.ok(shipmentService.updateShipment(id, dto));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ShipmentResponseDto> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStatusDto dto) {
        return ResponseEntity.ok(shipmentService.updateShipmentStatus(id, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteShipment(@PathVariable Long id) {
        shipmentService.deleteShipment(id);
        return ResponseEntity.noContent().build();
    }
}
