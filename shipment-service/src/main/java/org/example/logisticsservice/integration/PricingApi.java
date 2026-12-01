package org.example.logisticsservice.integration;

import org.example.logistics.common.CargoType;

import java.math.BigDecimal;

/**
 * ЛР7: що shipment-service потрібно від pricing-service. Синхронний контракт, а асинхронність додають
 * {@link RouteEstimationClient} і {@link TariffClient} (ЛР5). Тести підставляють сюди фейк.
 */
public interface PricingApi {

    double distanceKm(String origin, String destination);

    BigDecimal tariff(double weightKg, CargoType cargoType);
}
