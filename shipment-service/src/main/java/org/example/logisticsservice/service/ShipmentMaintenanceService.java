package org.example.logisticsservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** ЛР6: логіка StaleShipmentCleanupJob. Ідемпотентно: вибираються лише CREATED, тож повтор нічого не знаходить. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShipmentMaintenanceService {

    private final ShipmentRepository shipmentRepository;

    /** @return скільки відправлень скасовано */
    @Transactional
    public int cancelStaleShipments(int staleAfterDays, int maxShipments) {
        if (staleAfterDays <= 0 || maxShipments <= 0) {
            throw new IllegalArgumentException("staleAfterDays and maxShipments must be positive");
        }
        Instant cutoff = Instant.now().minus(Duration.ofDays(staleAfterDays));
        List<Shipment> stale = shipmentRepository.findByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                ShipmentStatus.CREATED, cutoff, PageRequest.of(0, maxShipments));
        stale.forEach(shipment -> shipment.setStatus(ShipmentStatus.CANCELLED));
        log.info("Stale shipment cleanup: {} shipment(s) cancelled", stale.size());
        return stale.size();
    }
}
