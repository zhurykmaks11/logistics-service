package org.example.logisticsservice.controller;

import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminRestControllerTest {

    @Mock
    private ShipmentRepository shipmentRepository;

    @InjectMocks
    private AdminRestController controller;

    private List<Shipment> shipments(int count) {
        return Collections.nCopies(count, new Shipment());
    }

    @Test
    @DisplayName("getSystemStats: aggregates total and per-status counts from repository")
    void getSystemStats_whenShipmentsExist_returnsCountsPerStatus() {
        // Arrange
        when(shipmentRepository.count()).thenReturn(10L);
        when(shipmentRepository.findByStatus(ShipmentStatus.CREATED)).thenReturn(shipments(4));
        when(shipmentRepository.findByStatus(ShipmentStatus.IN_TRANSIT)).thenReturn(shipments(3));
        when(shipmentRepository.findByStatus(ShipmentStatus.DELIVERED)).thenReturn(shipments(2));
        when(shipmentRepository.findByStatus(ShipmentStatus.CANCELLED)).thenReturn(shipments(1));

        // Act
        ResponseEntity<Map<String, Object>> response = controller.getSystemStats();

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .containsEntry("totalShipments", 10L)
                .containsEntry("created", 4L)
                .containsEntry("inTransit", 3L)
                .containsEntry("delivered", 2L)
                .containsEntry("cancelled", 1L)
                .containsEntry("accessLevel", "ADMIN_ONLY_VIA_SECURITY_FILTER_CHAIN");
    }

    @Test
    @DisplayName("getSystemStats: returns zeros when there are no shipments")
    void getSystemStats_whenNoShipments_returnsZeros() {
        // Arrange
        when(shipmentRepository.count()).thenReturn(0L);
        when(shipmentRepository.findByStatus(any())).thenReturn(List.of());

        // Act
        ResponseEntity<Map<String, Object>> response = controller.getSystemStats();

        // Assert
        assertThat(response.getBody())
                .containsEntry("totalShipments", 0L)
                .containsEntry("created", 0L)
                .containsEntry("inTransit", 0L)
                .containsEntry("delivered", 0L)
                .containsEntry("cancelled", 0L);
    }
}
