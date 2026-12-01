package org.example.logisticsservice.scheduling;

import lombok.extern.slf4j.Slf4j;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

import java.util.Set;
import java.util.TreeSet;

/** ЛР6: читання параметрів з JobDataMap (помилка → явний виняток) і стратегія обробки збою. */
@Slf4j
final class JobParameters {

    private JobParameters() {
    }

    /** Одруківка в ключі тригера (наприклад, staleAferDays) не ігнорується мовчки. */
    static void rejectUnknownKeys(JobDataMap params, Set<String> allowed) throws JobExecutionException {
        Set<String> unknown = new TreeSet<>(params.keySet());
        unknown.removeAll(allowed);
        if (!unknown.isEmpty()) {
            throw new JobExecutionException("Unknown job parameter(s) " + unknown + ", allowed: " + new TreeSet<>(allowed));
        }
    }

    static int requireInt(JobDataMap params, String key) throws JobExecutionException {
        String raw = params.getString(key);
        if (raw == null) {
            throw new JobExecutionException("Missing job parameter '" + key + "'");
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new JobExecutionException("Job parameter '" + key + "' must be an integer, got '" + raw + "'");
        }
    }

    /** Збій сервісу: ERROR у лог, без негайного повтору (refireImmediately=false), чекаємо наступного запуску. */
    static void callService(JobExecutionContext context, Runnable serviceCall) throws JobExecutionException {
        try {
            serviceCall.run();
        } catch (RuntimeException e) {
            log.error("Job {} failed, will run again at the next scheduled time", context.getJobDetail().getKey(), e);
            throw new JobExecutionException(e, false);
        }
    }
}
