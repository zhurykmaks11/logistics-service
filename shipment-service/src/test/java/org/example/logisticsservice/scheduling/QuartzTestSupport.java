package org.example.logisticsservice.scheduling;

import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.Trigger;
import org.quartz.impl.JobExecutionContextImpl;
import org.quartz.spi.OperableTrigger;
import org.quartz.spi.TriggerFiredBundle;

import java.util.Date;

/** Допоміжні методи для тестів ЛР6. */
final class QuartzTestSupport {

    private QuartzTestSupport() {
    }

    /**
     * Контекст виконання, який створює сам Quartz при спрацюванні тригера. {@link JobExecutionContextImpl}
     * об'єднує JobDataMap так само, як у роботі: спершу значення job-а, потім тригера (тригер перекриває).
     */
    static JobExecutionContext firedContext(JobDetail job, Trigger trigger) {
        TriggerFiredBundle bundle = new TriggerFiredBundle(
                job, (OperableTrigger) trigger, null, false, new Date(), null, null, null);
        return new JobExecutionContextImpl(null, bundle, null);
    }
}
