package org.example.logistics.common;

import java.math.BigDecimal;

/** ЛР7: відповідь pricing-service на {@code GET /api/v1/pricing/tariff}. */
public record TariffDto(double weightKg, CargoType cargoType, BigDecimal cost) {
}
