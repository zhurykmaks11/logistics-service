package org.example.pricingservice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ЛР7: pricing-service піднімається сам по собі (власний main і application.yml) і віддає DTO з common. */
@SpringBootTest(properties = "pricing.simulated-latency-ms=0")
class PricingServiceApplicationTest {

    @Autowired
    private WebApplicationContext context;

    @Value("${server.port}")
    private int port;

    @Value("${spring.application.name}")
    private String applicationName;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    @DisplayName("Own application.yml: name pricing-service, port 8081 (shipment-service uses 8080)")
    void ownConfiguration() {
        assertThat(applicationName).isEqualTo("pricing-service");
        assertThat(port).isEqualTo(8081);
    }

    @Test
    @DisplayName("GET /tariff → TariffDto")
    void tariff_returnsDto() throws Exception {
        mockMvc.perform(get("/api/v1/pricing/tariff").param("weightKg", "10").param("cargoType", "STANDARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cargoType").value("STANDARD"))
                .andExpect(jsonPath("$.cost").value(195.0));
    }

    @Test
    @DisplayName("GET /distance → DistanceEstimateDto")
    void distance_returnsDto() throws Exception {
        mockMvc.perform(get("/api/v1/pricing/distance").param("origin", "Kyiv").param("destination", "kyiv"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.distanceKm").value(15.0));
    }

    @Test
    @DisplayName("HAZARDOUS → 422 with ErrorDto message; bad parameters → 400")
    void errors_returnErrorDto() throws Exception {
        mockMvc.perform(get("/api/v1/pricing/tariff").param("weightKg", "10").param("cargoType", "HAZARDOUS"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("Tariff provider does not price HAZARDOUS cargo automatically"));

        mockMvc.perform(get("/api/v1/pricing/tariff").param("weightKg", "-1").param("cargoType", "STANDARD"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/pricing/tariff").param("weightKg", "10").param("cargoType", "GOLD"))
                .andExpect(status().isBadRequest());
    }
}
