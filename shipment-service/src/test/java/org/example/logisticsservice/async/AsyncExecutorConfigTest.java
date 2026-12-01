package org.example.logisticsservice.async;

import org.example.logisticsservice.config.AsyncConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** ЛР5, сценарій 2 «Виконавець є явно визначеним і має обмежені ресурси». */
class AsyncExecutorConfigTest {

    @Test
    @DisplayName("ThreadPoolTaskExecutor: core 4 / max 8 / queue 50 / prefix logistics-async- / AbortPolicy")
    void executor_hasExplicitBoundedConfiguration() {
        ThreadPoolTaskExecutor executor = new AsyncConfig().logisticsTaskExecutor();
        executor.initialize();
        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(4);
            assertThat(executor.getMaxPoolSize()).isEqualTo(8);
            assertThat(executor.getQueueCapacity()).isEqualTo(50);
            assertThat(executor.getThreadNamePrefix()).isEqualTo(AsyncConfig.THREAD_PREFIX);
            // Переповнення → виняток (не тиха CallerRuns і не безмежна черга)
            assertThat(executor.getThreadPoolExecutor().getRejectedExecutionHandler())
                    .isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
        } finally {
            executor.shutdown();
        }
    }

    @Test
    @DisplayName("AsyncConfigurer exposes the custom AsyncUncaughtExceptionHandler")
    void asyncConfigurer_providesLoggingUncaughtExceptionHandler() {
        assertThat(new AsyncConfig().getAsyncUncaughtExceptionHandler())
                .isInstanceOf(LoggingAsyncUncaughtExceptionHandler.class);
    }

    /** Справжній Spring-контекст: @Async-методи виконуються саме в потоках нашого пулу. */
    @Nested
    @SpringJUnitConfig(InContext.Config.class)
    class InContext {

        @Configuration
        @Import(AsyncConfig.class)
        static class Config {
            @Bean
            ThreadProbe threadProbe() {
                return new ThreadProbe();
            }
        }

        static class ThreadProbe {
            @Async(AsyncConfig.EXECUTOR)
            public CompletableFuture<String> qualified() {
                return CompletableFuture.completedFuture(Thread.currentThread().getName());
            }

            /** Без кваліфікатора виконавець береться з AsyncConfigurer, тобто той самий пул. */
            @Async
            public CompletableFuture<String> unqualified() {
                return CompletableFuture.completedFuture(Thread.currentThread().getName());
            }
        }

        @Autowired
        private ThreadProbe probe;

        @Test
        @DisplayName("@Async runs in logistics-async-* thread, not Boot's task-* or SimpleAsyncTaskExecutor")
        void async_runsInCustomPool() throws Exception {
            String qualified = probe.qualified().get(2, TimeUnit.SECONDS);
            String unqualified = probe.unqualified().get(2, TimeUnit.SECONDS);

            assertThat(qualified)
                    .startsWith(AsyncConfig.THREAD_PREFIX)
                    .doesNotStartWith("task-")
                    .doesNotStartWith("SimpleAsyncTaskExecutor")
                    .isNotEqualTo(Thread.currentThread().getName());
            assertThat(unqualified).startsWith(AsyncConfig.THREAD_PREFIX);
        }
    }
}
