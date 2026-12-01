package org.example.logisticsservice.notification;

import lombok.extern.slf4j.Slf4j;
import org.example.logisticsservice.config.AsyncConfig;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class ShipmentNotificationService {

    static final long SMTP_LATENCY_MS = 1000;
    static final String DISPATCH_MAILBOX = "dispatch@logistics.local";

    /** «Розмова з SMTP-сервером». Тести підставляють сюди засувку або виняток. */
    private final Runnable smtpCall;

    public ShipmentNotificationService() {
        this(() -> pause(SMTP_LATENCY_MS));
    }

    public ShipmentNotificationService(Runnable smtpCall) {
        this.smtpCall = smtpCall;
    }

    @Async(AsyncConfig.EXECUTOR)
    public void sendShipmentNotification(ShipmentResponseDto shipment) {
        String driver = shipment.getAssignedDriver();
        String recipient = (driver == null || driver.isBlank()) ? DISPATCH_MAILBOX : driver;
        smtpCall.run();
        log.info("Email sent to {}: shipment {} is {}", recipient, shipment.getTrackingNumber(), shipment.getStatus());
    }

    static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while simulating remote call", e);
        }
    }
}
