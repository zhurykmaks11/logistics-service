package org.example.logisticsservice.service;

import lombok.extern.slf4j.Slf4j;
import org.example.logisticsservice.dto.DeliveryQuoteDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.integration.RouteEstimationClient;
import org.example.logisticsservice.integration.TariffClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
public class DeliveryQuoteService {

    static final long CALL_TIMEOUT_MS = 2000;
    /** Запас понад тайм-аут окремих викликів на об'єднання результатів. */
    static final long COMBINE_GRACE_MS = 500;
    static final double AVERAGE_SPEED_KMH = 60.0;

    private final ShipmentService shipmentService;
    private final RouteEstimationClient routeClient;
    private final TariffClient tariffClient;
    private final long callTimeoutMs;

    @Autowired
    public DeliveryQuoteService(ShipmentService shipmentService, RouteEstimationClient routeClient, TariffClient tariffClient) {
        this(shipmentService, routeClient, tariffClient, CALL_TIMEOUT_MS);
    }

    public DeliveryQuoteService(ShipmentService shipmentService, RouteEstimationClient routeClient,
                                TariffClient tariffClient, long callTimeoutMs) {
        this.shipmentService = shipmentService;
        this.routeClient = routeClient;
        this.tariffClient = tariffClient;
        this.callTimeoutMs = callTimeoutMs;
    }

    public DeliveryQuoteDto quote(Long shipmentId) {
        ShipmentResponseDto shipment = shipmentService.getShipmentById(shipmentId);
        long started = System.nanoTime();
        List<String> warnings = new CopyOnWriteArrayList<>(); // заповнюють потоки пулу

        // 1. Запускаємо обидва виклики. Кожен одразу повертає Future, нічого не блокується.
        CompletableFuture<Double> routeFuture =
                routeClient.estimateDistanceKm(shipment.getSenderLocation(), shipment.getDestination());
        CompletableFuture<BigDecimal> tariffFuture;
        try {
            tariffFuture = tariffClient.calculateCost(shipment.getWeight(), shipment.getCargoType());
        } catch (TaskRejectedException e) {
            routeFuture.cancel(false); // без тарифу котирування не потрібне
            throw e;
        }

        // 2. Кожен виклик обмежений у часі; збій → null + попередження.
        CompletableFuture<Double> distance = routeFuture
                .orTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
                .exceptionally(ex -> fallback("Route service", ex, warnings));
        CompletableFuture<BigDecimal> cost = tariffFuture
                .orTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
                .exceptionally(ex -> fallback("Tariff service", ex, warnings));

        // 3. Об'єднуємо два незалежні результати.
        CompletableFuture<DeliveryQuoteDto> quote = distance.thenCombine(cost, (km, uah) -> DeliveryQuoteDto.builder()
                .shipmentId(shipment.getId())
                .trackingNumber(shipment.getTrackingNumber())
                .distanceKm(km)
                .transitHours(km == null ? null : Math.round(km / AVERAGE_SPEED_KMH * 10) / 10.0)
                .cost(uah)
                .complete(warnings.isEmpty())
                .warnings(List.copyOf(warnings))
                .elapsedMs(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                .build());

        // 4. Чекаємо в потоці запиту, але не довше, ніж потрібно.
        try {
            return quote.get(callTimeoutMs + COMBINE_GRACE_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            quote.cancel(true);
            return DeliveryQuoteDto.builder().shipmentId(shipmentId).trackingNumber(shipment.getTrackingNumber())
                    .complete(false).warnings(List.of("Quote was not ready in time")).build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for delivery quote", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Delivery quote failed", e.getCause());
        }
    }

    private <T> T fallback(String service, Throwable error, List<String> warnings) {
        Throwable cause = (error instanceof CompletionException && error.getCause() != null) ? error.getCause() : error;
        String warning = (cause instanceof TimeoutException)
                ? service + " did not respond within " + callTimeoutMs + " ms"
                : service + " unavailable: " + cause.getMessage();
        log.warn("{} (continuing with partial quote)", warning);
        warnings.add(warning);
        return null;
    }
}
