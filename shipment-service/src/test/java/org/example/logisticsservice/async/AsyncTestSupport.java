package org.example.logisticsservice.async;

import org.example.logistics.common.CargoType;
import org.example.logisticsservice.integration.PricingApi;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Допоміжні класи для тестів ЛР5. */
public final class AsyncTestSupport {

    private AsyncTestSupport() {
    }

    /** Чекає умову з опитуванням (замість Thread.sleep «на око»). */
    public static void awaitCondition(BooleanSupplier condition, Duration timeout, String description) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met within " + timeout.toMillis() + " ms: " + description);
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted", e);
            }
        }
    }

    public static void awaitIdle(ThreadPoolTaskExecutor executor) {
        awaitCondition(() -> executor.getActiveCount() == 0 && executor.getQueueSize() == 0,
                Duration.ofSeconds(5), "executor becomes idle");
    }

    /**
     * Керований «мережевий виклик» для асинхронних сервісів: тест вирішує, що відбувається під час виклику
     * (нічого, бар'єр, засувка, виняток), і бачить, у яких потоках виклики виконувались.
     */
    public static class ControllableCall implements Runnable {

        private final List<String> threads = new CopyOnWriteArrayList<>();
        private volatile Runnable behavior = () -> { };

        @Override
        public void run() {
            threads.add(Thread.currentThread().getName());
            behavior.run();
        }

        public void set(Runnable behavior) {
            this.behavior = behavior;
        }

        public List<String> threads() {
            return threads;
        }

        public void reset() {
            threads.clear();
            behavior = () -> { };
        }

        /** Блокує виклик, доки тест не відкриє засувку (не довше 10 с, щоб тест ніколи не завис). */
        public static Runnable blockUntil(CountDownLatch gate) {
            return () -> {
                try {
                    gate.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            };
        }
    }

    /**
     * ЛР7: фейковий pricing-service. Спершу виконує керований «мережевий виклик», потім відповідає так,
     * як справжній сервіс для STANDARD: відстань 540 км, тариф 150 + 4.5 × кг; HAZARDOUS → помилка.
     */
    public static PricingApi fakePricing(Runnable networkCall) {
        return new PricingApi() {
            @Override
            public double distanceKm(String origin, String destination) {
                networkCall.run();
                return 540.0;
            }

            @Override
            public BigDecimal tariff(double weightKg, CargoType cargoType) {
                networkCall.run();
                if (cargoType == CargoType.HAZARDOUS) {
                    throw new IllegalStateException("Tariff provider does not price HAZARDOUS cargo automatically");
                }
                return BigDecimal.valueOf(150 + 4.5 * weightKg).setScale(2, RoundingMode.HALF_UP);
            }
        };
    }
}
