package org.example.logisticsservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.example.logisticsservice.annotation.ValidCargoWeight;
import org.example.logistics.common.CargoType;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ValidCargoWeight
public class CreateShipmentDto implements CargoDetails {

    @NotBlank(message = "Tracking number is required")
    @Size(min = 3, max = 64, message = "Tracking number must be between 3 and 64 characters")
    private String trackingNumber;

    @NotBlank(message = "Sender location is required")
    private String senderLocation;

    @NotBlank(message = "Destination is required")
    private String destination;

    @NotNull(message = "Weight is required")
    @Positive(message = "Weight must be greater than zero")
    private Double weight;

    @NotNull(message = "Cargo type is required")
    private CargoType cargoType;

    private String assignedDriver;
}
