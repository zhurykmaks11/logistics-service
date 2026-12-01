package org.example.logisticsservice.annotation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.dto.CargoDetails;

import java.util.EnumMap;
import java.util.Map;

public class CargoWeightValidator implements ConstraintValidator<ValidCargoWeight, CargoDetails> {

    static final Map<CargoType, Double> MAX_WEIGHT_KG = new EnumMap<>(Map.of(
            CargoType.STANDARD, 20_000.0,
            CargoType.PERISHABLE, 5_000.0,
            CargoType.HAZARDOUS, 1_000.0,
            CargoType.FRAGILE, 500.0
    ));

    @Override
    public boolean isValid(CargoDetails cargo, ConstraintValidatorContext context) {
        // null-значення не наша відповідальність: їх ловлять @NotNull на полях.
        if (cargo == null || cargo.getCargoType() == null || cargo.getWeight() == null) {
            return true;
        }

        Double limit = MAX_WEIGHT_KG.get(cargo.getCargoType());
        if (limit == null || cargo.getWeight() <= limit) {
            return true;
        }

        // Замість загального повідомлення будуємо конкретне і прив'язуємо його до поля "weight".
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(
                        "Cargo type " + cargo.getCargoType() + " allows at most " + limit
                                + " kg, but got " + cargo.getWeight() + " kg")
                .addPropertyNode("weight")
                .addConstraintViolation();
        return false;
    }
}
