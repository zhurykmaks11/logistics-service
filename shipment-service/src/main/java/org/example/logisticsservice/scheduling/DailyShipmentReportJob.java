package org.example.logisticsservice.scheduling;

import org.example.logisticsservice.service.ShipmentReportService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

import java.util.Set;

/** ЛР6, job №2: щоденний звіт по відправленнях. Легкий: параметри → один виклик сервісу. */
@DisallowConcurrentExecution
public class DailyShipmentReportJob implements Job {

    public static final String DAYS_BACK = "daysBack";

    private final ShipmentReportService reportService;

    public DailyShipmentReportJob(ShipmentReportService reportService) {
        this.reportService = reportService;
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        JobDataMap params = context.getMergedJobDataMap();
        JobParameters.rejectUnknownKeys(params, Set.of(DAYS_BACK));
        int daysBack = JobParameters.requireInt(params, DAYS_BACK);
        JobParameters.callService(context, () -> reportService.generateDailyReport(daysBack));
    }
}
