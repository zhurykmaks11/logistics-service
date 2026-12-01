package org.example.logisticsservice.service;

import lombok.RequiredArgsConstructor;
import org.example.logisticsservice.domain.ShipmentDailyReport;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.repository.ShipmentDailyReportRepository;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** ЛР6: логіка DailyShipmentReportJob. Ідемпотентно: звіт за дату формується один раз, повтор повертає наявний. */
@Service
@RequiredArgsConstructor
public class ShipmentReportService {

    static final ZoneId ZONE = ZoneId.of("Europe/Kyiv");

    private final ShipmentRepository shipmentRepository;
    private final ShipmentDailyReportRepository reportRepository;

    /** Звіт за день, що був daysBack днів тому (1 = вчора). */
    @Transactional
    public ShipmentDailyReport generateDailyReport(int daysBack) {
        return generateDailyReport(LocalDate.now(ZONE).minusDays(daysBack));
    }

    @Transactional
    public ShipmentDailyReport generateDailyReport(LocalDate date) {
        return reportRepository.findById(date).orElseGet(() -> reportRepository.save(ShipmentDailyReport.builder()
                .reportDate(date)
                .createdCount(shipmentRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        date.atStartOfDay(ZONE).toInstant(), date.plusDays(1).atStartOfDay(ZONE).toInstant()))
                .inTransitCount(shipmentRepository.countByStatus(ShipmentStatus.IN_TRANSIT))
                .deliveredCount(shipmentRepository.countByStatus(ShipmentStatus.DELIVERED))
                .cancelledCount(shipmentRepository.countByStatus(ShipmentStatus.CANCELLED))
                .generatedAt(Instant.now().truncatedTo(ChronoUnit.MICROS)) // точність PostgreSQL
                .build()));
    }
}
