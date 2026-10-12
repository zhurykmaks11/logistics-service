package org.example.logisticsservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.example.logisticsservice.domain.CargoType;
import org.example.logisticsservice.domain.ShipmentStatus;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShipmentResponseDto {
    private Long id;
    private String trackingNumber;
    private String senderLocation;
    private String destination;
    private Double weight;
    private CargoType cargoType;
    private ShipmentStatus status;
    private String assignedDriver;
    private Instant createdAt;
    private Instant updatedAt;
}
