package org.example.logisticsservice.integration;

import org.example.logistics.common.CargoType;
import org.example.logistics.common.DistanceEstimateDto;
import org.example.logistics.common.ErrorDto;
import org.example.logistics.common.TariffDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * ЛР7: HTTP-клієнт pricing-service. Сервіси не залежать один від одного в Maven: спільні лише DTO з модуля common,
 * а виклик іде по мережі на {@code pricing.base-url}.
 */
@Component
public class PricingHttpClient implements PricingApi {

    private final RestClient restClient;

    @Autowired
    public PricingHttpClient(@Value("${pricing.base-url}") String baseUrl,
                             @Value("${pricing.timeout-ms:2000}") long timeoutMs) {
        this(RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory(timeoutMs)).build());
    }

    PricingHttpClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public double distanceKm(String origin, String destination) {
        return get(restClient.get().uri(uri -> uri.path("/api/v1/pricing/distance")
                .queryParam("origin", origin).queryParam("destination", destination).build()),
                DistanceEstimateDto.class).distanceKm();
    }

    @Override
    public BigDecimal tariff(double weightKg, CargoType cargoType) {
        return get(restClient.get().uri(uri -> uri.path("/api/v1/pricing/tariff")
                .queryParam("weightKg", weightKg).queryParam("cargoType", cargoType).build()),
                TariffDto.class).cost();
    }

    /** Помилка pricing-service (наприклад, 422 для HAZARDOUS) → виняток з її повідомленням. */
    private static <T> T get(RestClient.RequestHeadersSpec<?> request, Class<T> type) {
        return request.exchange((req, res) -> {
            if (res.getStatusCode().isError()) {
                ErrorDto error = res.bodyTo(ErrorDto.class);
                throw new IllegalStateException(error != null && error.message() != null
                        ? error.message() : "pricing-service responded " + res.getStatusCode().value());
            }
            return res.bodyTo(type);
        });
    }

    private static SimpleClientHttpRequestFactory requestFactory(long timeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        return factory;
    }
}
