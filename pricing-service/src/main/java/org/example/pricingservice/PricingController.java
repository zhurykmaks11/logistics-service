package org.example.pricingservice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.example.logistics.common.CargoType;
import org.example.logistics.common.DistanceEstimateDto;
import org.example.logistics.common.ErrorDto;
import org.example.logistics.common.TariffDto;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** ЛР7: REST API pricing-service. Відповіді — DTO з модуля common, які розбирає shipment-service. */
@RestController
@RequestMapping("/api/v1/pricing")
public class PricingController {

    private final PricingCalculator calculator;

    public PricingController(PricingCalculator calculator) {
        this.calculator = calculator;
    }

    @GetMapping("/distance")
    public DistanceEstimateDto distance(@RequestParam @NotBlank String origin, @RequestParam @NotBlank String destination) {
        return new DistanceEstimateDto(origin, destination, calculator.distanceKm(origin, destination));
    }

    @GetMapping("/tariff")
    public TariffDto tariff(@RequestParam @Positive double weightKg, @RequestParam CargoType cargoType) {
        return new TariffDto(weightKg, cargoType, calculator.tariff(weightKg, cargoType));
    }

    @ExceptionHandler(PricingCalculator.UnsupportedCargoException.class)
    ResponseEntity<ErrorDto> unsupportedCargo(PricingCalculator.UnsupportedCargoException e) {
        return error(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class,
            HandlerMethodValidationException.class})
    ResponseEntity<ErrorDto> badRequest(Exception e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    private static ResponseEntity<ErrorDto> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ErrorDto(status.value(), message));
    }
}
