package org.example.logisticsservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** ЛР6: щоденний звіт. Ключ — дата, тому повторне формування не створює дублів. */
@Entity
@Table(name = "shipment_daily_reports")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShipmentDailyReport {

    @Id
    @Column(name = "report_date")
    private LocalDate reportDate;

    @Column(name = "created_count")
    private long createdCount;

    @Column(name = "in_transit_count")
    private long inTransitCount;

    @Column(name = "delivered_count")
    private long deliveredCount;

    @Column(name = "cancelled_count")
    private long cancelledCount;

    @Column(name = "generated_at")
    private Instant generatedAt;
}
