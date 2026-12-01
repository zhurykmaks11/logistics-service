package org.example.logisticsservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeliveryQuoteDto {
    private Long shipmentId;
    private String trackingNumber;
    private Double distanceKm;
    private Double transitHours;
    private BigDecimal cost;
    private boolean complete;
    private List<String> warnings;
    private long elapsedMs;
}
