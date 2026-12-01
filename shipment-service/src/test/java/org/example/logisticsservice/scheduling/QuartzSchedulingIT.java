package org.example.logisticsservice.scheduling;

import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.domain.ShipmentDailyReport;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.repository.ShipmentDailyReportRepository;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.example.logisticsservice.service.ShipmentMaintenanceService;
import org.example.logisticsservice.service.ShipmentReportService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.TriggerKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ЛР6, інтеграційний тест на справжньому PostgreSQL (потрібен docker compose).
 * Сценарії «Розклад зберігається в БД через Liquibase» і «Повторний запуск завдання є безпечним».
 */
@SpringBootTest
class QuartzSchedulingIT {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Environment environment;

    @Autowired
    private Scheduler scheduler;

    @Autowired
    private ShipmentMaintenanceService maintenanceService;

    @Autowired
    private ShipmentReportService reportService;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private ShipmentDailyReportRepository reportRepository;

    private Long staleShipmentId;
    private final LocalDate testReportDate = LocalDate.of(2000, 1, 1);

    @AfterEach
    void cleanUp() {
        if (staleShipmentId != null) {
            shipmentRepository.deleteById(staleShipmentId);
        }
        reportRepository.deleteById(testReportDate);
    }

    @Test
    @DisplayName("QRTZ_* tables exist thanks to the Liquibase changeset; Spring Boot schema init is 'never'")
    void quartzTables_createdByLiquibase() {
        Integer qrtzTables = jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name LIKE 'qrtz\\_%'",
                Integer.class);
        Integer changeset = jdbc.queryForObject(
                "SELECT count(*) FROM databasechangelog WHERE id = '03-create-quartz-tables'", Integer.class);

        assertThat(qrtzTables).isEqualTo(11);
        assertThat(changeset).isEqualTo(1);
        assertThat(environment.getProperty("spring.quartz.jdbc.initialize-schema")).isEqualTo("never");
        assertThat(environment.getProperty("spring.quartz.job-store-type")).isEqualTo("jdbc");
    }

    @Test
    @DisplayName("Jobs and triggers are stored in the JDBC job store (survive restart), without duplicates")
    void schedule_isPersistedInDatabase() throws Exception {
        assertThat(scheduler.getMetaData().isJobStoreSupportsPersistence()).isTrue();
        assertThat(scheduler.checkExists(JobKey.jobKey(QuartzJobsConfig.CLEANUP_JOB, QuartzJobsConfig.MAINTENANCE_GROUP))).isTrue();
        CronTrigger weekly = (CronTrigger) scheduler.getTrigger(
                TriggerKey.triggerKey(QuartzJobsConfig.WEEKLY_DEEP_CLEANUP_TRIGGER, QuartzJobsConfig.MAINTENANCE_GROUP));
        assertThat(weekly.getTimeZone().getID()).isEqualTo("Europe/Kyiv");

        Integer storedTriggers = jdbc.queryForObject(
                "SELECT count(*) FROM qrtz_triggers WHERE sched_name = 'logistics-scheduler'", Integer.class);
        assertThat(storedTriggers).isEqualTo(3);
    }

    @Test
    @DisplayName("Cleanup run twice in a row: first cancels the stale shipment, second changes nothing")
    void cleanup_isIdempotent() {
        // Arrange: відправлення, «забуте» в CREATED 400 днів тому (поріг 365 днів не зачепить інші дані БД)
        Shipment stale = shipmentRepository.save(Shipment.builder()
                .trackingNumber("TRK-STALE-" + System.currentTimeMillis())
                .senderLocation("Київ").destination("Львів").weight(5.0)
                .cargoType(CargoType.STANDARD).status(ShipmentStatus.CREATED)
                .createdAt(Instant.now().minus(Duration.ofDays(400)))
                .build());
        staleShipmentId = stale.getId();

        // Act
        int first = maintenanceService.cancelStaleShipments(365, 1000);
        int second = maintenanceService.cancelStaleShipments(365, 1000);

        // Assert
        assertThat(first).isGreaterThanOrEqualTo(1);
        assertThat(second).isZero();
        assertThat(shipmentRepository.findById(staleShipmentId).orElseThrow().getStatus())
                .isEqualTo(ShipmentStatus.CANCELLED);
    }

    @Test
    @DisplayName("Daily report run twice for the same date: one row, second run changes nothing")
    void dailyReport_isIdempotent() {
        ShipmentDailyReport first = reportService.generateDailyReport(testReportDate);
        ShipmentDailyReport second = reportService.generateDailyReport(testReportDate);

        assertThat(reportRepository.findAll()).filteredOn(r -> r.getReportDate().equals(testReportDate)).hasSize(1);
        assertThat(second.getGeneratedAt()).as("not rewritten").isEqualTo(first.getGeneratedAt());
    }
}
