package org.example.logisticsservice.repository;

import org.example.logisticsservice.domain.ShipmentDailyReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface ShipmentDailyReportRepository extends JpaRepository<ShipmentDailyReport, LocalDate> {
}
