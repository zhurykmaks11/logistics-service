package org.example.logisticsservice.integration;

import org.example.logistics.common.CargoType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.GET;

/** ЛР7: shipment-service ходить до pricing-service по HTTP і розбирає DTO з модуля common (без запуску pricing-service). */
class PricingHttpClientTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://pricing");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final PricingHttpClient client = new PricingHttpClient(builder.build());

    @Test
    @DisplayName("Distance: GET /api/v1/pricing/distance → DistanceEstimateDto.distanceKm")
    void distance_parsesCommonDto() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("http://pricing/api/v1/pricing/distance")))
                .andExpect(method(GET))
                .andExpect(queryParam("origin", "Kyiv"))
                .andExpect(queryParam("destination", "Lviv"))
                .andRespond(withSuccess("""
                        {"origin":"Kyiv","destination":"Lviv","distanceKm":540.0}""", MediaType.APPLICATION_JSON));

        assertThat(client.distanceKm("Kyiv", "Lviv")).isEqualTo(540.0);
        server.verify();
    }

    @Test
    @DisplayName("Tariff: GET /api/v1/pricing/tariff → TariffDto.cost")
    void tariff_parsesCommonDto() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("http://pricing/api/v1/pricing/tariff")))
                .andExpect(queryParam("cargoType", "FRAGILE"))
                .andRespond(withSuccess("""
                        {"weightKg":10.0,"cargoType":"FRAGILE","cost":253.50}""", MediaType.APPLICATION_JSON));

        assertThat(client.tariff(10.0, CargoType.FRAGILE)).isEqualByComparingTo(new BigDecimal("253.50"));
    }

    @Test
    @DisplayName("Error from pricing-service → exception with its message (becomes a quote warning)")
    void error_isTranslatedToException() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("http://pricing/api/v1/pricing/tariff")))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"status":422,"message":"Tariff provider does not price HAZARDOUS cargo automatically"}"""));

        assertThatThrownBy(() -> client.tariff(10.0, CargoType.HAZARDOUS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Tariff provider does not price HAZARDOUS cargo automatically");
    }
}
