package org.example.logistics.common;

/** ЛР7: відповідь pricing-service на {@code GET /api/v1/pricing/distance}. */
public record DistanceEstimateDto(String origin, String destination, double distanceKm) {
}
