package org.example.logisticsservice.scheduling;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.TriggerKey;

import java.time.DateTimeException;
import java.util.List;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.example.logisticsservice.scheduling.QuartzJobsConfig.*;

/**
 * ЛР6: сценарії «Jobs і тригери в одному місці», «Параметри тригера мають пріоритет»,
 * «Кожен тригер має misfire-інструкцію», «Cron-тригери не залежать від пояса сервера».
 */
class QuartzJobsConfigTest {

    private final QuartzJobsConfig config = new QuartzJobsConfig();

    private final JobDetail cleanupJob = config.staleShipmentCleanupJobDetail();
    private final JobDetail reportJob = config.dailyShipmentReportJobDetail();
    private final CronTrigger nightly = config.nightlyCleanupTrigger();
    private final CronTrigger weekly = config.weeklyDeepCleanupTrigger();
    private final CronTrigger daily = config.dailyReportTrigger();

    @Test
    @DisplayName("Every job and trigger has an explicit name and group; each trigger points to its job by JobKey")
    void jobsAndTriggers_haveExplicitKeys_andTriggersPointToJobs() {
        assertThat(cleanupJob.getKey()).isEqualTo(JobKey.jobKey(CLEANUP_JOB, MAINTENANCE_GROUP));
        assertThat(reportJob.getKey()).isEqualTo(JobKey.jobKey(REPORT_JOB, REPORTS_GROUP));

        assertThat(nightly.getKey()).isEqualTo(TriggerKey.triggerKey(NIGHTLY_CLEANUP_TRIGGER, MAINTENANCE_GROUP));
        assertThat(weekly.getKey()).isEqualTo(TriggerKey.triggerKey(WEEKLY_DEEP_CLEANUP_TRIGGER, MAINTENANCE_GROUP));
        assertThat(daily.getKey()).isEqualTo(TriggerKey.triggerKey(DAILY_REPORT_TRIGGER, REPORTS_GROUP));

        // Job 1 має два тригери, Job 2 — один
        assertThat(nightly.getJobKey()).isEqualTo(cleanupJob.getKey());
        assertThat(weekly.getJobKey()).isEqualTo(cleanupJob.getKey());
        assertThat(daily.getJobKey()).isEqualTo(reportJob.getKey());
    }

    @Test
    @DisplayName("Trigger value wins over job default; keys absent in trigger keep job defaults (merged as Quartz does)")
    void triggerData_overridesJobDefaults() {
        JobDataMap weeklyParams = QuartzTestSupport.firedContext(cleanupJob, weekly).getMergedJobDataMap();
        JobDataMap nightlyParams = QuartzTestSupport.firedContext(cleanupJob, nightly).getMergedJobDataMap();

        // Weekly перекриває staleAfterDays, maxShipments успадковує від job-а
        assertThat(weeklyParams.getString(StaleShipmentCleanupJob.STALE_AFTER_DAYS)).isEqualTo("3");
        assertThat(weeklyParams.getString(StaleShipmentCleanupJob.MAX_SHIPMENTS)).isEqualTo("100");
        // Nightly нічого не перекриває
        assertThat(nightlyParams.getString(StaleShipmentCleanupJob.STALE_AFTER_DAYS)).isEqualTo("7");
        assertThat(nightlyParams.getString(StaleShipmentCleanupJob.MAX_SHIPMENTS)).isEqualTo("100");
        // Самі значення за замовчуванням у job-і не змінились
        assertThat(cleanupJob.getJobDataMap().getString(StaleShipmentCleanupJob.STALE_AFTER_DAYS)).isEqualTo("7");
    }

    @Test
    @DisplayName("Each trigger has an explicit misfire instruction")
    void eachTrigger_hasExplicitMisfireInstruction() {
        assertThat(nightly.getMisfireInstruction()).isEqualTo(CronTrigger.MISFIRE_INSTRUCTION_FIRE_ONCE_NOW);
        assertThat(weekly.getMisfireInstruction()).isEqualTo(CronTrigger.MISFIRE_INSTRUCTION_DO_NOTHING);
        assertThat(daily.getMisfireInstruction()).isEqualTo(CronTrigger.MISFIRE_INSTRUCTION_FIRE_ONCE_NOW);
    }

    @Test
    @DisplayName("Cron triggers have explicit time zone Europe/Kyiv and their cron expressions")
    void cronTriggers_haveExplicitTimeZone() {
        for (CronTrigger trigger : List.of(nightly, weekly, daily)) {
            assertThat(trigger.getTimeZone().getID()).isEqualTo("Europe/Kyiv");
        }
        assertThat(nightly.getCronExpression()).isEqualTo("0 0 2 * * ?");
        assertThat(weekly.getCronExpression()).isEqualTo("0 30 3 ? * SUN");
        assertThat(daily.getCronExpression()).isEqualTo("0 5 0 * * ?");
    }

    @Test
    @DisplayName("Unknown zone id: TimeZone.getTimeZone silently gives GMT, our timeZone() fails fast")
    void unknownZoneId_fallsBackToGmt_butConfigRejectsIt() {
        assertThat(TimeZone.getTimeZone("Europe/Kyvi").getID()).isEqualTo("GMT");

        assertThatThrownBy(() -> QuartzJobsConfig.timeZone("Europe/Kyvi")).isInstanceOf(DateTimeException.class);
        assertThat(QuartzJobsConfig.timeZone(BUSINESS_ZONE).getID()).isEqualTo("Europe/Kyiv");
    }
}
