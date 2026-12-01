package org.example.logisticsservice.aop;

import org.example.logisticsservice.exception.DuplicateTrackingNumberException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** ЛР4: unit-тест @AfterThrowing-advice, без Spring-контексту. */
class UniqueViolationTranslationAspectTest {

    @Test
    @DisplayName("translate: DataIntegrityViolationException -> DuplicateTrackingNumberException (409)")
    void translate_throwsDuplicateTrackingNumberException() {
        UniqueViolationTranslationAspect aspect = new UniqueViolationTranslationAspect();
        DataIntegrityViolationException ex = new DataIntegrityViolationException("duplicate key value");

        assertThatThrownBy(() -> aspect.translate(ex))
                .isInstanceOf(DuplicateTrackingNumberException.class)
                .hasMessage("Shipment with this tracking number already exists");
    }
}
