package org.example.logisticsservice.integration;

import org.example.logistics.common.CargoType;
import org.example.logisticsservice.config.AsyncConfig;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.concurrent.CompletableFuture;

/* ЛР5, повільний побічний ефект №3. ЛР7: тариф рахує pricing-service. */
@Service
public class TariffClient {

    private final PricingApi pricing;

    public TariffClient(PricingApi pricing) {
        this.pricing = pricing;
    }

    @Async(AsyncConfig.EXECUTOR)
    public CompletableFuture<BigDecimal> calculateCost(double weightKg, CargoType cargoType) {
        return CompletableFuture.completedFuture(pricing.tariff(weightKg, cargoType));
    }
}
