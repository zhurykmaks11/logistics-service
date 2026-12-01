package org.example.logisticsservice.repository;

import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    Optional<Shipment> findByTrackingNumber(String trackingNumber);

    boolean existsByTrackingNumber(String trackingNumber);

    List<Shipment> findByStatus(ShipmentStatus status);

    /** ЛР6: «завислі» відправлення — у статусі status, створені раніше за момент before. */
    List<Shipment> findByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(ShipmentStatus status, Instant before, Pageable pageable);

    /** ЛР6: для щоденного звіту. */
    long countByStatus(ShipmentStatus status);

    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant from, Instant to);
}
