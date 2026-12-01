package org.example.logisticsservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.example.logisticsservice.annotation.ValidCargoWeight;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.ShipmentStatus;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ValidCargoWeight
public class UpdateShipmentDto implements CargoDetails {

    @NotBlank(message = "Sender location is required")
    private String senderLocation;

    @NotBlank(message = "Destination is required")
    private String destination;

    @NotNull(message = "Weight is required")
    @Positive(message = "Weight must be greater than zero")
    private Double weight;

    @NotNull(message = "Cargo type is required")
    private CargoType cargoType;

    @NotNull(message = "Status is required")
    private ShipmentStatus status;

    private String assignedDriver;
}
