package org.example.logisticsservice.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * ЛР4, аспект 1 (@Around): повторити метод, якщо БД відхилила його через паралельний доступ
 * (deadlock, таймаут блокування). Spring перетворює такі помилки на {@code TransientDataAccessException}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RetryOnTransientFailure {

    int maxAttempts() default 3;
}
