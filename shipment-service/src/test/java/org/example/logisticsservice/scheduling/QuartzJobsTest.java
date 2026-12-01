package org.example.logisticsservice.scheduling;

import org.example.logisticsservice.service.ShipmentMaintenanceService;
import org.example.logisticsservice.service.ShipmentReportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.JobExecutionException;
import org.quartz.TriggerBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.example.logisticsservice.scheduling.QuartzTestSupport.firedContext;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** ЛР6: «Jobs легкі», «Невідповідність параметрів → явна помилка», «Невдале виконання обробляється цілеспрямовано». */
class QuartzJobsTest {

    private final QuartzJobsConfig config = new QuartzJobsConfig();
    private final ShipmentMaintenanceService maintenanceService = mock(ShipmentMaintenanceService.class);
    private final ShipmentReportService reportService = mock(ShipmentReportService.class);

    private final StaleShipmentCleanupJob cleanupJob = new StaleShipmentCleanupJob(maintenanceService);
    private final DailyShipmentReportJob reportJob = new DailyShipmentReportJob(reportService);

    @Test
    @DisplayName("Jobs read their parameters and make exactly one service call (weekly trigger overrides staleAfterDays)")
    void jobs_makeOneServiceCall() throws Exception {
        cleanupJob.execute(firedContext(config.staleShipmentCleanupJobDetail(), config.nightlyCleanupTrigger()));
        cleanupJob.execute(firedContext(config.staleShipmentCleanupJobDetail(), config.weeklyDeepCleanupTrigger()));
        reportJob.execute(firedContext(config.dailyShipmentReportJobDetail(), config.dailyReportTrigger()));

        verify(maintenanceService).cancelStaleShipments(7, 100);
        verify(maintenanceService).cancelStaleShipments(3, 100);
        verify(reportService).generateDailyReport(1);
    }

    @Test
    @DisplayName("Misspelled key in trigger (staleAferDays) → explicit JobExecutionException, service not called")
    void misspelledKey_failsExplicitly() {
        CronTrigger typo = trigger().usingJobData("staleAferDays", "3").build();

        assertThatThrownBy(() -> cleanupJob.execute(firedContext(config.staleShipmentCleanupJobDetail(), typo)))
                .isInstanceOf(JobExecutionException.class)
                .hasMessage("Unknown job parameter(s) [staleAferDays], allowed: [maxShipments, staleAfterDays]");
        verifyNoInteractions(maintenanceService);
    }

    @Test
    @DisplayName("Missing key or non-numeric value → explicit JobExecutionException, service not called")
    void missingOrInvalidValue_failsExplicitly() {
        JobDetail withoutMax = JobBuilder.newJob(StaleShipmentCleanupJob.class).withIdentity("broken", "test")
                .usingJobData(StaleShipmentCleanupJob.STALE_AFTER_DAYS, "7").build();

        assertThatThrownBy(() -> cleanupJob.execute(firedContext(withoutMax, trigger().build())))
                .isInstanceOf(JobExecutionException.class)
                .hasMessage("Missing job parameter 'maxShipments'");
        assertThatThrownBy(() -> cleanupJob.execute(firedContext(config.staleShipmentCleanupJobDetail(),
                trigger().usingJobData(StaleShipmentCleanupJob.STALE_AFTER_DAYS, "seven").build())))
                .hasMessage("Job parameter 'staleAfterDays' must be an integer, got 'seven'");
        verifyNoInteractions(maintenanceService);
    }

    @Test
    @DisplayName("Service failure → recorded as JobExecutionException WITHOUT immediate refire (no loop); one call only")
    void serviceFailure_isRecorded_andWaitsForNextFire() {
        when(maintenanceService.cancelStaleShipments(anyInt(), anyInt())).thenThrow(new IllegalStateException("DB is down"));

        assertThatThrownBy(() -> cleanupJob.execute(
                firedContext(config.staleShipmentCleanupJobDetail(), config.nightlyCleanupTrigger())))
                .isInstanceOfSatisfying(JobExecutionException.class, e -> {
                    assertThat(e.refireImmediately()).as("no immediate refire").isFalse();
                    assertThat(e.unscheduleAllTriggers()).as("schedule stays, next fire as planned").isFalse();
                    assertThat(e.getCause()).hasMessage("DB is down");
                });
        verify(maintenanceService).cancelStaleShipments(7, 100);
    }

    private static TriggerBuilder<CronTrigger> trigger() {
        return TriggerBuilder.newTrigger().withIdentity("test-trigger", "test")
                .withSchedule(CronScheduleBuilder.cronSchedule("0 0 2 * * ?"));
    }
}
