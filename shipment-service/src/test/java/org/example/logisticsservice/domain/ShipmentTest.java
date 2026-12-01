package org.example.logisticsservice.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ShipmentTest {

    @Test
    @DisplayName("prePersist: fills timestamps and default CREATED status when empty")
    void prePersist_whenFieldsEmpty_setsTimestampsAndCreatedStatus() {
        // Arrange
        Shipment shipment = new Shipment();

        // Act
        shipment.prePersist();

        // Assert
        assertThat(shipment.getCreatedAt()).isNotNull();
        assertThat(shipment.getUpdatedAt()).isEqualTo(shipment.getCreatedAt());
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CREATED);
    }

    @Test
    @DisplayName("prePersist: does not overwrite already set timestamps and status")
    void prePersist_whenFieldsAlreadySet_keepsExistingValues() {
        // Arrange
        Shipment shipment = Shipment.builder()
                .createdAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH.plusSeconds(10))
                .status(ShipmentStatus.IN_TRANSIT)
                .build();

        // Act
        shipment.prePersist();

        // Assert
        assertThat(shipment.getCreatedAt()).isEqualTo(Instant.EPOCH);
        assertThat(shipment.getUpdatedAt()).isEqualTo(Instant.EPOCH.plusSeconds(10));
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
    }

    @Test
    @DisplayName("preUpdate: refreshes updatedAt and leaves createdAt untouched")
    void preUpdate_whenCalled_refreshesUpdatedAtOnly() {
        // Arrange
        Shipment shipment = Shipment.builder()
                .createdAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH)
                .build();

        // Act
        shipment.preUpdate();

        // Assert
        assertThat(shipment.getUpdatedAt()).isAfter(Instant.EPOCH);
        assertThat(shipment.getCreatedAt()).isEqualTo(Instant.EPOCH);
    }
}
