package org.example.logisticsservice.scheduling;

import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * ЛР6: усі jobs і тригери в одному місці. Кожен має name + group, тригер вказує на job через JobKey,
 * має misfire-інструкцію і часовий пояс. Розклад зберігається в QRTZ_* і переживає перезапуск.
 */
@Configuration
public class QuartzJobsConfig {

    public static final String MAINTENANCE_GROUP = "maintenance";
    public static final String REPORTS_GROUP = "reports";
    public static final String CLEANUP_JOB = "staleShipmentCleanupJob";
    public static final String NIGHTLY_CLEANUP_TRIGGER = "nightlyCleanupTrigger";
    public static final String WEEKLY_DEEP_CLEANUP_TRIGGER = "weeklyDeepCleanupTrigger";
    public static final String REPORT_JOB = "dailyShipmentReportJob";
    public static final String DAILY_REPORT_TRIGGER = "dailyReportTrigger";
    public static final String BUSINESS_ZONE = "Europe/Kyiv";

    // Job 1: очищення, два тригери

    @Bean
    public JobDetail staleShipmentCleanupJobDetail() {
        return JobBuilder.newJob(StaleShipmentCleanupJob.class)
                .withIdentity(CLEANUP_JOB, MAINTENANCE_GROUP)
                .usingJobData(StaleShipmentCleanupJob.STALE_AFTER_DAYS, "7") // значення за замовчуванням
                .usingJobData(StaleShipmentCleanupJob.MAX_SHIPMENTS, "100")
                .storeDurably()
                .requestRecovery() // вузол упав посеред виконання → повторити після рестарту (job ідемпотентний)
                .build();
    }

    /** Щоночі 02:00 з параметрами job-а. Пропущений запуск виконується один раз після старту. */
    @Bean
    public CronTrigger nightlyCleanupTrigger() {
        return TriggerBuilder.newTrigger()
                .forJob(staleShipmentCleanupJobDetail().getKey())
                .withIdentity(NIGHTLY_CLEANUP_TRIGGER, MAINTENANCE_GROUP)
                .withSchedule(CronScheduleBuilder.cronSchedule("0 0 2 * * ?")
                        .inTimeZone(timeZone(BUSINESS_ZONE))
                        .withMisfireHandlingInstructionFireAndProceed())
                .build();
    }

    /** Щонеділі 03:30: перекриває лише staleAfterDays, maxShipments береться з job-а. Пропуск ігнорується. */
    @Bean
    public CronTrigger weeklyDeepCleanupTrigger() {
        return TriggerBuilder.newTrigger()
                .forJob(staleShipmentCleanupJobDetail().getKey())
                .withIdentity(WEEKLY_DEEP_CLEANUP_TRIGGER, MAINTENANCE_GROUP)
                .usingJobData(StaleShipmentCleanupJob.STALE_AFTER_DAYS, "3")
                .withSchedule(CronScheduleBuilder.cronSchedule("0 30 3 ? * SUN")
                        .inTimeZone(timeZone(BUSINESS_ZONE))
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }
    // Job 2: щоденний звіт
    @Bean
    public JobDetail dailyShipmentReportJobDetail() {
        return JobBuilder.newJob(DailyShipmentReportJob.class)
                .withIdentity(REPORT_JOB, REPORTS_GROUP)
                .usingJobData(DailyShipmentReportJob.DAYS_BACK, "1") // звіт за вчора
                .storeDurably()
                .requestRecovery()
                .build();
    }

    /** Щодня 00:05. Пропущений звіт формується один раз після старту. */
    @Bean
    public CronTrigger dailyReportTrigger() {
        return TriggerBuilder.newTrigger()
                .forJob(dailyShipmentReportJobDetail().getKey())
                .withIdentity(DAILY_REPORT_TRIGGER, REPORTS_GROUP)
                .withSchedule(CronScheduleBuilder.cronSchedule("0 5 0 * * ?")
                        .inTimeZone(timeZone(BUSINESS_ZONE))
                        .withMisfireHandlingInstructionFireAndProceed())
                .build();
    }

    /** TimeZone.getTimeZone з одруківкою мовчки дає GMT; ZoneId.of кидає виняток, і старт зупиниться. */
    static TimeZone timeZone(String zoneId) {
        return TimeZone.getTimeZone(ZoneId.of(zoneId));
    }
}
