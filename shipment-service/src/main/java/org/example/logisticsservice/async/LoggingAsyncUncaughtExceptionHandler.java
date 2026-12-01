package org.example.logisticsservice.async;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;

/*ЛР5: обробник винятків */
@Slf4j
public class LoggingAsyncUncaughtExceptionHandler implements AsyncUncaughtExceptionHandler {

    private final AtomicLong failureCount = new AtomicLong();
    private volatile String lastFailure;

    @Override
    public void handleUncaughtException(Throwable ex, Method method, Object... params) {
        String source = method.getDeclaringClass().getSimpleName() + "." + method.getName();
        log.error("Async method {} failed in thread {} (params: {})",
                source, Thread.currentThread().getName(), Arrays.toString(params), ex);
        lastFailure = source + " in " + Thread.currentThread().getName() + ": " + ex;
        failureCount.incrementAndGet();
    }

    public long failureCount() {
        return failureCount.get();
    }

    public String lastFailure() {
        return lastFailure;
    }
}
