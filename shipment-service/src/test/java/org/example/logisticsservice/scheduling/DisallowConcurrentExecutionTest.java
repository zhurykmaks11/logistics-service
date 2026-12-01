package org.example.logisticsservice.scheduling;

import org.example.logisticsservice.service.ShipmentMaintenanceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.Scheduler;
import org.quartz.SimpleScheduleBuilder;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.impl.StdSchedulerFactory;

import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ЛР6, сценарій «Паралельне виконання заборонено».
 * <p>
 * Справжній Quartz-планувальник (у пам'яті, 3 потоки) і справжній {@link StaleShipmentCleanupJob}. Тригер спрацьовує
 * кожні 50 мс, а один запуск триває 200 мс. Без {@code @DisallowConcurrentExecution} запуски накладались би
 * (вільних потоків вистачає). З анотацією наступний запуск чекає завершення попереднього.
 */
class DisallowConcurrentExecutionTest {

    private Scheduler scheduler;

    @AfterEach
    void shutdown() throws Exception {
        if (scheduler != null) {
            scheduler.shutdown(true);
        }
    }

    @Test
    @DisplayName("Fires every 50 ms, each run takes 200 ms → runs never overlap (max 1 at a time)")
    void nextRun_waitsForPrevious() throws Exception {
        // Arrange: «сервіс» рахує, скільки запусків виконується одночасно
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        AtomicInteger finished = new AtomicInteger();
        ShipmentMaintenanceService service = mock(ShipmentMaintenanceService.class);
        when(service.cancelStaleShipments(anyInt(), anyInt())).thenAnswer(invocation -> {
            maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            Thread.sleep(200);
            running.decrementAndGet();
            finished.incrementAndGet();
            return 0;
        });

        Properties props = new Properties();
        props.setProperty("org.quartz.scheduler.instanceName", "concurrency-test-" + UUID.randomUUID());
        props.setProperty("org.quartz.threadPool.threadCount", "3");
        props.setProperty("org.quartz.jobStore.class", "org.quartz.simpl.RAMJobStore");
        scheduler = new StdSchedulerFactory(props).getScheduler();
        scheduler.setJobFactory((bundle, sched) -> new StaleShipmentCleanupJob(service));

        QuartzJobsConfig config = new QuartzJobsConfig();
        Trigger everyFiftyMs = TriggerBuilder.newTrigger()
                .withIdentity("fast", "test")
                .forJob(config.staleShipmentCleanupJobDetail())
                .withSchedule(SimpleScheduleBuilder.simpleSchedule().withIntervalInMilliseconds(50).withRepeatCount(5))
                .build();
        scheduler.scheduleJob(config.staleShipmentCleanupJobDetail(), everyFiftyMs);

        // Act
        scheduler.start();
        long deadline = System.currentTimeMillis() + 5000;
        while (finished.get() < 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }

        // Assert: кілька запусків відбулись, але жодного разу не одночасно
        assertThat(finished.get()).isGreaterThanOrEqualTo(3);
        assertThat(maxRunning.get()).isEqualTo(1);
    }
}
