package org.example.logisticsservice.exception;

public class DuplicateTrackingNumberException extends RuntimeException {
    public DuplicateTrackingNumberException(String message) {
        super(message);
    }
}
