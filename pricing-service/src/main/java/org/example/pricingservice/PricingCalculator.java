package org.example.pricingservice;

import org.example.logistics.common.CargoType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * ЛР7: логіка, яку в ЛР5 імітували TariffClient і RouteEstimationClient, тепер живе в окремому сервісі.
 * {@code pricing.simulated-latency-ms} імітує повільного зовнішнього постачальника, щоб було видно паралельність у ЛР5.
 */
@Service
public class PricingCalculator {

    static final BigDecimal BASE_FEE = new BigDecimal("150.00");
    static final BigDecimal PER_KG = new BigDecimal("4.50");

    private final long simulatedLatencyMs;

    public PricingCalculator(@Value("${pricing.simulated-latency-ms:0}") long simulatedLatencyMs) {
        this.simulatedLatencyMs = simulatedLatencyMs;
    }

    /** 15 км у межах одного міста, інакше стабільне псевдо-значення 100–999 км. */
    public double distanceKm(String origin, String destination) {
        pause();
        String from = origin.trim().toLowerCase(Locale.ROOT);
        String to = destination.trim().toLowerCase(Locale.ROOT);
        return from.equals(to) ? 15.0 : 100 + Math.floorMod((from + "->" + to).hashCode(), 900);
    }

    /** (150 + 4.5 × кг) × коефіцієнт типу вантажу. HAZARDOUS автоматично не тарифікується. */
    public BigDecimal tariff(double weightKg, CargoType cargoType) {
        pause();
        BigDecimal multiplier = switch (cargoType) {
            case STANDARD -> BigDecimal.ONE;
            case FRAGILE -> new BigDecimal("1.30");
            case PERISHABLE -> new BigDecimal("1.50");
            case HAZARDOUS -> throw new UnsupportedCargoException(
                    "Tariff provider does not price HAZARDOUS cargo automatically");
        };
        return BASE_FEE.add(PER_KG.multiply(BigDecimal.valueOf(weightKg)))
                .multiply(multiplier)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private void pause() {
        if (simulatedLatencyMs <= 0) {
            return;
        }
        try {
            Thread.sleep(simulatedLatencyMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while simulating provider latency", e);
        }
    }

    public static class UnsupportedCargoException extends RuntimeException {
        public UnsupportedCargoException(String message) {
            super(message);
        }
    }
}
