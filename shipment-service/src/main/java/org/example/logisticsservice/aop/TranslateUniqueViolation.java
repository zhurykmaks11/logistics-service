package org.example.logisticsservice.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/*ЛР4, аспект 3 (@AfterThrowing): перетворити помилку унікальності з БД на 409 Conflict.*/
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface TranslateUniqueViolation {
}
