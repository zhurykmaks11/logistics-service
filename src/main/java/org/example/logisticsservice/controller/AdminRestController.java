package org.example.logisticsservice.controller;

import lombok.RequiredArgsConstructor;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * Controller used to demonstrate AC 6:
 * Access to /api/v1/admin/** is restricted strictly at the SecurityFilterChain level (requires ROLE_ADMIN).
 * Requests from VIEWER or DISPATCHER will receive 403 Forbidden before reaching this controller.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminRestController {

    private final ShipmentRepository shipmentRepository;

    @GetMapping("/stats")
    public ResponseEntity<Map<String, Object>> getSystemStats() {
        Map<String, Object> stats = new HashMap<>();
        long totalCount = shipmentRepository.count();
        long createdCount = shipmentRepository.findByStatus(ShipmentStatus.CREATED).size();
        long inTransitCount = shipmentRepository.findByStatus(ShipmentStatus.IN_TRANSIT).size();
        long deliveredCount = shipmentRepository.findByStatus(ShipmentStatus.DELIVERED).size();
        long cancelledCount = shipmentRepository.findByStatus(ShipmentStatus.CANCELLED).size();

        stats.put("totalShipments", totalCount);
        stats.put("created", createdCount);
        stats.put("inTransit", inTransitCount);
        stats.put("delivered", deliveredCount);
        stats.put("cancelled", cancelledCount);
        stats.put("accessLevel", "ADMIN_ONLY_VIA_SECURITY_FILTER_CHAIN");

        return ResponseEntity.ok(stats);
    }
}
