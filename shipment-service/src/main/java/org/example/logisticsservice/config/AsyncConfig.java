package org.example.logisticsservice.config;

import org.example.logisticsservice.async.LoggingAsyncUncaughtExceptionHandler;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    public static final String EXECUTOR = "logisticsTaskExecutor";
    public static final String THREAD_PREFIX = "logistics-async-";

    static final int CORE_POOL_SIZE = 4;
    static final int MAX_POOL_SIZE = 8;
    static final int QUEUE_CAPACITY = 50;

    @Bean(name = EXECUTOR)
    public ThreadPoolTaskExecutor logisticsTaskExecutor() {
        return createExecutor(CORE_POOL_SIZE, MAX_POOL_SIZE, QUEUE_CAPACITY);
    }

    public static ThreadPoolTaskExecutor createExecutor(int corePoolSize, int maxPoolSize, int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(THREAD_PREFIX);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        // При зупинці застосунку дочекатися задач у черзі, але не довше 10 с.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    @Override
    public Executor getAsyncExecutor() {
        return logisticsTaskExecutor();
    }

    @Bean
    public LoggingAsyncUncaughtExceptionHandler asyncUncaughtExceptionHandler() {
        return new LoggingAsyncUncaughtExceptionHandler();
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return asyncUncaughtExceptionHandler();
    }
}
