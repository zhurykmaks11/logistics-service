package org.example.logisticsservice.aop;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;

/**
 * ЛР4, аспект 1: викликає метод через {@code proceed()} і при тимчасовій помилці БД повторює виклик.
 * Інші винятки (наприклад, 404) пробрасуються одразу, без повторів.
 * <p>
 * {@code @Order(0)} ставить аспект ЗОВНІ {@code @Transactional}, тож кожна спроба йде в новій транзакції.
 */
@Slf4j
@Aspect
@Component
@Order(0)
public class RetryOnTransientFailureAspect {

    @Around("@annotation(retry)")
    public Object retry(ProceedingJoinPoint joinPoint, RetryOnTransientFailure retry) throws Throwable {
        for (int attempt = 1; ; attempt++) {
            try {
                return joinPoint.proceed();
            } catch (TransientDataAccessException ex) {
                if (attempt >= retry.maxAttempts()) {
                    log.error("RETRY {}: giving up after {} attempts", joinPoint.toShortString(), attempt);
                    throw ex;
                }
                log.warn("RETRY {}: attempt {} failed ({}), retrying",
                        joinPoint.toShortString(), attempt, ex.getClass().getSimpleName());
            }
        }
    }
}
