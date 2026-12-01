package org.example.logisticsservice.aop;

import org.aspectj.lang.ProceedingJoinPoint;
import org.example.logisticsservice.exception.ShipmentNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ЛР4: unit-тест @Around-advice. ProceedingJoinPoint — mock, без Spring-контексту.
 * Перевіряємо, скільки разів advice викликає proceed() у різних ситуаціях.
 */
@ExtendWith(MockitoExtension.class)
class RetryOnTransientFailureAspectTest {

    @Mock
    private ProceedingJoinPoint joinPoint;

    private final RetryOnTransientFailureAspect aspect = new RetryOnTransientFailureAspect();

    /** Справжній екземпляр анотації (maxAttempts = 3) беремо з цього методу через reflection. */
    @RetryOnTransientFailure
    void annotated() {
    }

    private RetryOnTransientFailure annotation() throws NoSuchMethodException {
        return getClass().getDeclaredMethod("annotated").getAnnotation(RetryOnTransientFailure.class);
    }

    @Test
    @DisplayName("success -> proceed() called once, result returned")
    void retry_whenSuccess_proceedsOnce() throws Throwable {
        when(joinPoint.proceed()).thenReturn("OK");

        Object result = aspect.retry(joinPoint, annotation());

        assertThat(result).isEqualTo("OK");
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    @DisplayName("deadlock, then success -> proceed() called twice")
    void retry_whenTransientThenSuccess_retries() throws Throwable {
        when(joinPoint.proceed())
                .thenThrow(new CannotAcquireLockException("deadlock"))
                .thenReturn("OK");

        Object result = aspect.retry(joinPoint, annotation());

        assertThat(result).isEqualTo("OK");
        verify(joinPoint, times(2)).proceed();
    }

    @Test
    @DisplayName("deadlock every time -> proceed() called maxAttempts (3) times, exception rethrown")
    void retry_whenAlwaysTransient_givesUpAfterMaxAttempts() throws Throwable {
        when(joinPoint.proceed()).thenThrow(new CannotAcquireLockException("deadlock"));

        assertThatThrownBy(() -> aspect.retry(joinPoint, annotation()))
                .isInstanceOf(CannotAcquireLockException.class);
        verify(joinPoint, times(3)).proceed();
    }

    @Test
    @DisplayName("business exception (404) -> no retry, proceed() called once")
    void retry_whenNotTransient_doesNotRetry() throws Throwable {
        when(joinPoint.proceed()).thenThrow(new ShipmentNotFoundException("not found"));

        assertThatThrownBy(() -> aspect.retry(joinPoint, annotation()))
                .isInstanceOf(ShipmentNotFoundException.class);
        verify(joinPoint, times(1)).proceed();
    }
}
