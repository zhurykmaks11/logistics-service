package org.example.logisticsservice.aop;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.example.logisticsservice.exception.DuplicateTrackingNumberException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * ЛР4, аспект 3: якщо анотований метод кинув {@link DataIntegrityViolationException},
 * кидаємо замість нього {@link DuplicateTrackingNumberException} (GlobalExceptionHandler → 409).
 * Виняток, кинутий з @AfterThrowing, замінює оригінальний для того, хто викликав метод.
 */
@Slf4j
@Aspect
@Component
public class UniqueViolationTranslationAspect {

    @AfterThrowing(
            pointcut = "@annotation(org.example.logisticsservice.aop.TranslateUniqueViolation)",
            throwing = "ex")
    public void translate(DataIntegrityViolationException ex) {
        log.warn("UNIQUE VIOLATION translated to 409: {}", ex.getMostSpecificCause().getMessage());
        throw new DuplicateTrackingNumberException("Shipment with this tracking number already exists");
    }
}
