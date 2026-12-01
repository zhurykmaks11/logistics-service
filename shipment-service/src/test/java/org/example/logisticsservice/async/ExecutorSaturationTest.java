package org.example.logisticsservice.async;

import org.example.logisticsservice.async.AsyncTestSupport.ControllableCall;
import org.example.logisticsservice.config.AsyncConfig;
import org.example.logisticsservice.controller.GlobalExceptionHandler;
import org.example.logisticsservice.controller.ShipmentRestController;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.integration.RouteEstimationClient;
import org.example.logisticsservice.integration.TariffClient;
import org.example.logisticsservice.service.DeliveryQuoteService;
import org.example.logisticsservice.service.ShipmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.example.logisticsservice.async.AsyncTestSupport.awaitCondition;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ЛР5, сценарій 6 «Переповнення виконавця обробляється цілеспрямовано».
 * <p>
 * Пул навмисно крихітний: 1 потік і черга на 1 задачу (той самий {@code AsyncConfig.createExecutor},
 * лише з іншими лімітами). Третя одночасна задача відхиляється ({@link TaskRejectedException}),
 * і ендпоінт котирування відповідає 503 + Retry-After «спробуйте пізніше», а не 500.
 */
@SpringJUnitConfig(ExecutorSaturationTest.Config.class)
@DirtiesContext
class ExecutorSaturationTest {

    @Configuration
    @EnableAsync
    static class Config {

        @Bean(name = AsyncConfig.EXECUTOR)
        ThreadPoolTaskExecutor tinyExecutor() {
            return AsyncConfig.createExecutor(1, 1, 1);
        }

        @Bean
        ControllableCall routeCall() {
            return new ControllableCall();
        }

        @Bean
        RouteEstimationClient routeEstimationClient(ControllableCall routeCall) {
            return new RouteEstimationClient(AsyncTestSupport.fakePricing(routeCall));
        }

        @Bean
        TariffClient tariffClient() {
            return new TariffClient(AsyncTestSupport.fakePricing(() -> { }));
        }

        @Bean
        ShipmentService shipmentService() {
            return mock(ShipmentService.class);
        }

        @Bean
        DeliveryQuoteService deliveryQuoteService(ShipmentService shipmentService, RouteEstimationClient route,
                                                  TariffClient tariff) {
            return new DeliveryQuoteService(shipmentService, route, tariff);
        }
    }

    @Autowired
    private RouteEstimationClient routeClient;

    @Autowired
    private ControllableCall routeCall;

    @Autowired
    private DeliveryQuoteService quoteService;

    @Autowired
    private ShipmentService shipmentService;

    @Autowired
    private ThreadPoolTaskExecutor executor;

    private final CountDownLatch gate = new CountDownLatch(1);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        routeCall.reset();
        routeCall.set(ControllableCall.blockUntil(gate));
        when(shipmentService.getShipmentById(1L)).thenReturn(ShipmentResponseDto.builder()
                .id(1L).trackingNumber("TRK-BUSY-1").senderLocation("Київ").destination("Одеса")
                .weight(5.0).cargoType(CargoType.STANDARD).status(ShipmentStatus.CREATED).build());
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ShipmentRestController(shipmentService, quoteService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        gate.countDown();
        AsyncTestSupport.awaitIdle(executor);
    }

    /** Займає єдиний потік і єдине місце в черзі задачами, що висять на засувці. */
    private void saturatePool() {
        // Чекаємо, поки потік ЗАБЕРЕ першу задачу з черги, інакше друга застала б чергу зайнятою.
        routeClient.estimateDistanceKm("A", "B"); // виконується в єдиному потоці
        awaitCondition(() -> executor.getActiveCount() == 1 && executor.getQueueSize() == 0,
                Duration.ofSeconds(2), "first task running");
        routeClient.estimateDistanceKm("A", "C"); // чекає в черзі (місткість 1)
        awaitCondition(() -> executor.getQueueSize() == 1, Duration.ofSeconds(2), "second task queued");
    }

    @Test
    @DisplayName("Third task on a 1-thread / 1-slot-queue executor is rejected with TaskRejectedException")
    void thirdTask_isRejected() {
        saturatePool();

        assertThatThrownBy(() -> routeClient.estimateDistanceKm("A", "D"))
                .isInstanceOf(TaskRejectedException.class);
    }

    @Test
    @DisplayName("Quote endpoint on saturated pool → 503 + Retry-After 'try later', NOT a random 500")
    void quoteEndpoint_whenPoolSaturated_returns503() throws Exception {
        saturatePool();

        mockMvc.perform(get("/api/v1/shipments/1/quote"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "5"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value("Server is busy with background tasks, please try again later"));
    }
}
