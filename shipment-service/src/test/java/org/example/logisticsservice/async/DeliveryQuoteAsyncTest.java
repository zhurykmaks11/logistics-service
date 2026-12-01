package org.example.logisticsservice.async;

import org.example.logisticsservice.async.AsyncTestSupport.ControllableCall;
import org.example.logisticsservice.config.AsyncConfig;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.DeliveryQuoteDto;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(DeliveryQuoteAsyncTest.Config.class)
class DeliveryQuoteAsyncTest {

    static final long CALL_TIMEOUT_MS = 1000;

    @Configuration
    @Import(AsyncConfig.class)
    static class Config {

        @Bean
        ControllableCall routeCall() {
            return new ControllableCall();
        }

        @Bean
        ControllableCall tariffCall() {
            return new ControllableCall();
        }

        @Bean
        RouteEstimationClient routeEstimationClient(@Qualifier("routeCall") ControllableCall call) {
            return new RouteEstimationClient(AsyncTestSupport.fakePricing(call));
        }

        @Bean
        TariffClient tariffClient(@Qualifier("tariffCall") ControllableCall call) {
            return new TariffClient(AsyncTestSupport.fakePricing(call));
        }

        @Bean
        ShipmentService shipmentService() {
            return mock(ShipmentService.class);
        }

        @Bean
        DeliveryQuoteService deliveryQuoteService(ShipmentService shipmentService, RouteEstimationClient route,
                                                  TariffClient tariff) {
            return new DeliveryQuoteService(shipmentService, route, tariff, CALL_TIMEOUT_MS);
        }
    }

    @Autowired
    private DeliveryQuoteService quoteService;

    @Autowired
    private ShipmentService shipmentService;

    @Autowired
    @Qualifier("routeCall")
    private ControllableCall routeCall;

    @Autowired
    @Qualifier("tariffCall")
    private ControllableCall tariffCall;

    @Autowired
    @Qualifier(AsyncConfig.EXECUTOR)
    private ThreadPoolTaskExecutor executor;

    private final CountDownLatch gate = new CountDownLatch(1);

    private static ShipmentResponseDto shipment(CargoType cargoType) {
        return ShipmentResponseDto.builder().id(1L).trackingNumber("TRK-Q-1")
                .senderLocation("Київ").destination("Львів").weight(10.0)
                .cargoType(cargoType).status(ShipmentStatus.CREATED).build();
    }

    @BeforeEach
    void setUp() {
        routeCall.reset();
        tariffCall.reset();
        reset(shipmentService);
        when(shipmentService.getShipmentById(1L)).thenReturn(shipment(CargoType.STANDARD));
    }

    @AfterEach
    void tearDown() {
        gate.countDown();
        AsyncTestSupport.awaitIdle(executor);
    }

    @Test
    @DisplayName("Scenario 3: route and tariff run at the same time (barrier of 2 passes only if both are in flight)")
    void routeAndTariff_runConcurrently_andAreCombined() {
        // Arrange: кожен виклик чекає на бар'єрі, доки до нього не дійде ДРУГИЙ.
        // При послідовному виконанні перший чекав би вічно → тайм-аут → неповне котирування.
        CyclicBarrier bothInFlight = new CyclicBarrier(2);
        Runnable meetAtBarrier = () -> {
            try {
                bothInFlight.await(2, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException("Calls did not overlap", e);
            }
        };
        routeCall.set(meetAtBarrier);
        tariffCall.set(meetAtBarrier);

        // Act
        DeliveryQuoteDto quote = quoteService.quote(1L);

        // Assert: об'єднаний результат з обох сервісів...
        assertThat(quote.isComplete()).isTrue();
        assertThat(quote.getWarnings()).isEmpty();
        assertThat(quote.getDistanceKm()).isNotNull();
        assertThat(quote.getCost()).isEqualByComparingTo(new BigDecimal("195.00")); // (150 + 4.5 × 10) × 1.0
        // ...і обидва виклики працювали в РІЗНИХ потоках нашого пулу
        String routeThread = routeCall.threads().getFirst();
        String tariffThread = tariffCall.threads().getFirst();
        assertThat(routeThread).startsWith(AsyncConfig.THREAD_PREFIX);
        assertThat(tariffThread).startsWith(AsyncConfig.THREAD_PREFIX);
        assertThat(routeThread).isNotEqualTo(tariffThread);
    }

    @Test
    @DisplayName("Scenario 3 (timing): two 500 ms calls take ~500 ms in total, not ~1000 ms")
    void totalTime_isCloseToSlowestCall_notToSum() {
        Runnable sleep500 = () -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        routeCall.set(sleep500);
        tariffCall.set(sleep500);

        long started = System.nanoTime();
        DeliveryQuoteDto quote = quoteService.quote(1L);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertThat(quote.isComplete()).isTrue();
        assertThat(elapsedMs).isBetween(500L, 950L);
    }

    @Test
    @DisplayName("Scenario 4: tariff service fails (HAZARDOUS cargo) → caller continues via exceptionally, partial quote")
    void failingTariff_doesNotFailCaller() {
        when(shipmentService.getShipmentById(1L)).thenReturn(shipment(CargoType.HAZARDOUS));

        DeliveryQuoteDto quote = quoteService.quote(1L);

        // Запит не впав: маршрут є, вартості немає, і це явно сказано
        assertThat(quote.isComplete()).isFalse();
        assertThat(quote.getDistanceKm()).isNotNull();
        assertThat(quote.getCost()).isNull();
        assertThat(quote.getWarnings()).containsExactly(
                "Tariff service unavailable: Tariff provider does not price HAZARDOUS cargo automatically");
    }

    @Test
    @DisplayName("Scenario 4: both services fail → still a response with two warnings")
    void bothServicesFail_responseStillReturned() {
        routeCall.set(() -> {
            throw new IllegalStateException("route down");
        });
        tariffCall.set(() -> {
            throw new IllegalStateException("tariff down");
        });

        DeliveryQuoteDto quote = quoteService.quote(1L);

        assertThat(quote.isComplete()).isFalse();
        assertThat(quote.getDistanceKm()).isNull();
        assertThat(quote.getCost()).isNull();
        assertThat(quote.getWarnings()).containsExactlyInAnyOrder(
                "Route service unavailable: route down", "Tariff service unavailable: tariff down");
    }

    @Test
    @DisplayName("Scenario 5: hanging route service → caller stops waiting after the timeout")
    void hangingRouteService_waitIsBoundedByTimeout() {
        // Arrange: сервіс маршрутів «завис» (тримає потік до 10 с)
        routeCall.set(ControllableCall.blockUntil(gate));

        // Act
        long started = System.nanoTime();
        DeliveryQuoteDto quote = quoteService.quote(1L);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        // Assert: чекали ~1 с (тайм-аут), а не 10 с; отримали вартість і попередження про маршрут
        assertThat(elapsedMs).isBetween(CALL_TIMEOUT_MS, CALL_TIMEOUT_MS + 700);
        assertThat(quote.getCost()).isNotNull();
        assertThat(quote.getDistanceKm()).isNull();
        assertThat(quote.getWarnings()).containsExactly("Route service did not respond within 1000 ms");
    }
}
