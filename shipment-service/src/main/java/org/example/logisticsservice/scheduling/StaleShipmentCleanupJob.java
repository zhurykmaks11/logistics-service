package org.example.logisticsservice.scheduling;

import org.example.logisticsservice.service.ShipmentMaintenanceService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

import java.util.Set;

/** ЛР6, job №1: скасування відправлень, що «зависли» в CREATED. Легкий: параметри → один виклик сервісу. */
@DisallowConcurrentExecution
public class StaleShipmentCleanupJob implements Job {

    public static final String STALE_AFTER_DAYS = "staleAfterDays";
    public static final String MAX_SHIPMENTS = "maxShipments";

    private final ShipmentMaintenanceService maintenanceService;

    public StaleShipmentCleanupJob(ShipmentMaintenanceService maintenanceService) {
        this.maintenanceService = maintenanceService;
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        JobDataMap params = context.getMergedJobDataMap(); // значення тригера перекривають значення job-а
        JobParameters.rejectUnknownKeys(params, Set.of(STALE_AFTER_DAYS, MAX_SHIPMENTS));
        int staleAfterDays = JobParameters.requireInt(params, STALE_AFTER_DAYS);
        int maxShipments = JobParameters.requireInt(params, MAX_SHIPMENTS);
        JobParameters.callService(context, () -> maintenanceService.cancelStaleShipments(staleAfterDays, maxShipments));
    }
}
