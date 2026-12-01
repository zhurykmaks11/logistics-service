package org.example.logisticsservice.integration;

import org.example.logisticsservice.config.AsyncConfig;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/* ЛР5, повільний побічний ефект №2. ЛР7: відстань рахує pricing-service. */
@Service
public class RouteEstimationClient {

    private final PricingApi pricing;

    public RouteEstimationClient(PricingApi pricing) {
        this.pricing = pricing;
    }

    @Async(AsyncConfig.EXECUTOR)
    public CompletableFuture<Double> estimateDistanceKm(String origin, String destination) {
        return CompletableFuture.completedFuture(pricing.distanceKm(origin, destination));
    }
}
