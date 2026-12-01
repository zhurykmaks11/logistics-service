package org.example.logisticsservice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.example.logisticsservice.async.AsyncTestSupport;
import org.example.logisticsservice.integration.PricingApi;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class LogisticsServiceApplicationIT {

    /**
     * ЛР7: pricing-service — окремий сервіс, і shipment-service тестується без нього.
     * Замість HTTP-клієнта — фейк із затримкою 750 мс на кожен виклик (послідовно було б ≥ 1500 мс).
     */
    @TestConfiguration
    static class PricingServiceStub {
        @Bean
        @Primary
        PricingApi slowPricing() {
            return AsyncTestSupport.fakePricing(() -> {
                try {
                    Thread.sleep(750);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private org.example.logisticsservice.repository.ShipmentRepository shipmentRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void contextLoads() {
    }

    @Test
    @DisplayName("AC 1 & AC 5: Viewer can read all shipments via JWT Bearer")
    void testGetAllShipmentsAsViewer() throws Exception {
        mockMvc.perform(get("/api/v1/shipments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VIEWER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("AC 1 & AC 5: Viewer can read shipment by tracking number")
    void testGetShipmentByTrackingNumber() throws Exception {
        org.example.logisticsservice.domain.Shipment s = shipmentRepository.findAll().stream().findFirst().orElseGet(() ->
                shipmentRepository.save(org.example.logisticsservice.domain.Shipment.builder()
                        .trackingNumber("TRK-KYV-1001")
                        .senderLocation("Київ")
                        .destination("Львів")
                        .weight(20.0)
                        .cargoType(org.example.logistics.common.CargoType.STANDARD)
                        .status(org.example.logisticsservice.domain.ShipmentStatus.CREATED)
                        .build())
        );

        mockMvc.perform(get("/api/v1/shipments/tracking/" + s.getTrackingNumber())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VIEWER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingNumber").value(s.getTrackingNumber()));
    }

    @Test
    @DisplayName("AC 1: Dispatcher can create a new shipment")
    void testCreateShipmentAsDispatcher() throws Exception {
        String json = """
            {
                "trackingNumber": "TRK-DISP-%d",
                "senderLocation": "Київ, Хаб 1",
                "destination": "Львів, Хаб 2",
                "weight": 25.5,
                "cargoType": "STANDARD",
                "assignedDriver": "Іван Тестовий"
            }
            """.formatted(System.currentTimeMillis());

        mockMvc.perform(post("/api/v1/shipments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    @DisplayName("AC 7: Viewer cannot create shipment (@PreAuthorize blocks with 403)")
    void testCreateShipmentAsViewerForbidden() throws Exception {
        String json = """
            {
                "trackingNumber": "TRK-ILLEGAL-%d",
                "senderLocation": "Київ, Хаб 1",
                "destination": "Львів, Хаб 2",
                "weight": 10.0,
                "cargoType": "STANDARD"
            }
            """.formatted(System.currentTimeMillis());

        mockMvc.perform(post("/api/v1/shipments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VIEWER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AC 1: Dispatcher can update shipment status")
    void testUpdateShipmentStatusAsDispatcher() throws Exception {
        org.example.logisticsservice.domain.Shipment s = shipmentRepository.findAll().stream().findFirst().orElseGet(() ->
                shipmentRepository.save(org.example.logisticsservice.domain.Shipment.builder()
                        .trackingNumber("TRK-UPDATE-" + System.currentTimeMillis())
                        .senderLocation("Київ")
                        .destination("Львів")
                        .weight(20.0)
                        .cargoType(org.example.logistics.common.CargoType.STANDARD)
                        .status(org.example.logisticsservice.domain.ShipmentStatus.CREATED)
                        .build())
        );

        String json = """
            {
                "status": "DELIVERED"
            }
            """;

        mockMvc.perform(patch("/api/v1/shipments/" + s.getId() + "/status")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    @DisplayName("AC 7: Dispatcher cannot delete shipment (@PreAuthorize blocks with 403)")
    void testDeleteShipmentAsDispatcherForbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/shipments/1")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AC 6: Admin can access /api/v1/admin/stats via SecurityFilterChain")
    void testAdminStatsAsAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/admin/stats")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalShipments").exists())
                .andExpect(jsonPath("$.accessLevel").value("ADMIN_ONLY_VIA_SECURITY_FILTER_CHAIN"));
    }

    @Test
    @DisplayName("AC 6: Viewer cannot access /api/v1/admin/stats (SecurityFilterChain blocks with 403)")
    void testAdminStatsAsViewerForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/stats")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VIEWER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AC 6: Dispatcher cannot access /api/v1/admin/stats (SecurityFilterChain blocks with 403)")
    void testAdminStatsAsDispatcherForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/stats")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AC 7: Admin can delete shipment (@PreAuthorize allows)")
    void testDeleteShipmentAsAdmin() throws Exception {
        org.example.logisticsservice.domain.Shipment temp = shipmentRepository.save(
                org.example.logisticsservice.domain.Shipment.builder()
                        .trackingNumber("TRK-TEST-DEL-" + System.currentTimeMillis())
                        .senderLocation("Київ")
                        .destination("Львів")
                        .weight(12.0)
                        .cargoType(org.example.logistics.common.CargoType.STANDARD)
                        .status(org.example.logisticsservice.domain.ShipmentStatus.CREATED)
                        .build()
        );

        mockMvc.perform(delete("/api/v1/shipments/" + temp.getId())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("ЛР5: delivery quote combines route + tariff called in parallel (~max, not sum of latencies)")
    void testDeliveryQuoteRunsCallsInParallel() throws Exception {
        org.example.logisticsservice.domain.Shipment s = shipmentRepository.save(
                org.example.logisticsservice.domain.Shipment.builder()
                        .trackingNumber("TRK-QUOTE-" + System.currentTimeMillis())
                        .senderLocation("Київ")
                        .destination("Львів")
                        .weight(10.0)
                        .cargoType(org.example.logistics.common.CargoType.STANDARD)
                        .status(org.example.logisticsservice.domain.ShipmentStatus.CREATED)
                        .build());

        // два виклики по 750 ms: послідовно було б ≥ 1500 ms
        mockMvc.perform(get("/api/v1/shipments/" + s.getId() + "/quote")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VIEWER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.cost").value(195.0))
                .andExpect(jsonPath("$.elapsedMs").value(org.hamcrest.Matchers.lessThan(1400)));
    }


    @Test
    @DisplayName("AC 1: Validation returns 400 Bad Request on invalid fields")
    void testValidationFailure() throws Exception {
        String invalidJson = """
            {
                "trackingNumber": "",
                "senderLocation": "",
                "destination": "",
                "weight": -10.0,
                "cargoType": null
            }
            """;

        mockMvc.perform(post("/api/v1/shipments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").exists());
    }
}
