package org.example.logisticsservice.service;

import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.example.logisticsservice.dto.UpdateStatusDto;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;

public interface ShipmentService {

    @PreAuthorize("hasAnyRole('VIEWER', 'DISPATCHER', 'ADMIN')")
    List<ShipmentResponseDto> getAllShipments();

    @PreAuthorize("hasAnyRole('VIEWER', 'DISPATCHER', 'ADMIN')")
    ShipmentResponseDto getShipmentById(Long id);

    @PreAuthorize("hasAnyRole('VIEWER', 'DISPATCHER', 'ADMIN')")
    ShipmentResponseDto getShipmentByTrackingNumber(String trackingNumber);

    @PreAuthorize("hasAnyRole('DISPATCHER', 'ADMIN')")
    ShipmentResponseDto createShipment(CreateShipmentDto dto);

    @PreAuthorize("hasAnyRole('DISPATCHER', 'ADMIN')")
    ShipmentResponseDto updateShipment(Long id, UpdateShipmentDto dto);

    @PreAuthorize("hasAnyRole('DISPATCHER', 'ADMIN')")
    ShipmentResponseDto updateShipmentStatus(Long id, UpdateStatusDto dto);

    @PreAuthorize("hasRole('ADMIN')")
    void deleteShipment(Long id);
}
