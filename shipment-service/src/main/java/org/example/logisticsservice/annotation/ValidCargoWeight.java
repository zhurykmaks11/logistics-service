package org.example.logisticsservice.annotation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = CargoWeightValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidCargoWeight {

    String message() default "Weight exceeds the maximum allowed for this cargo type";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
