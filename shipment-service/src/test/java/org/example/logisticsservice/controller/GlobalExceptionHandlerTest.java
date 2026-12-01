package org.example.logisticsservice.controller;

import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.exception.DuplicateTrackingNumberException;
import org.example.logisticsservice.exception.ShipmentNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("AccessDeniedException -> 403 with prefixed message")
    void handleAccessDeniedException_returnsForbidden() {
        // Arrange
        AccessDeniedException ex = new AccessDeniedException("no role");

        // Act
        ResponseEntity<Map<String, Object>> response = handler.handleAccessDeniedException(ex);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody())
                .containsEntry("status", 403)
                .containsEntry("error", "Forbidden")
                .containsEntry("message", "Access Denied: no role")
                .containsKey("timestamp");
    }

    @Test
    @DisplayName("ShipmentNotFoundException -> 404 with original message")
    void handleShipmentNotFoundException_returnsNotFound() {
        // Arrange
        ShipmentNotFoundException ex = new ShipmentNotFoundException("Shipment with id 1 not found");

        // Act
        ResponseEntity<Map<String, Object>> response = handler.handleShipmentNotFoundException(ex);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody())
                .containsEntry("status", 404)
                .containsEntry("error", "Not Found")
                .containsEntry("message", "Shipment with id 1 not found");
    }

    @Test
    @DisplayName("DuplicateTrackingNumberException -> 409 with original message")
    void handleDuplicateTrackingNumberException_returnsConflict() {
        // Arrange
        DuplicateTrackingNumberException ex = new DuplicateTrackingNumberException("duplicate TRK-1");

        // Act
        ResponseEntity<Map<String, Object>> response = handler.handleDuplicateTrackingNumberException(ex);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody())
                .containsEntry("status", 409)
                .containsEntry("error", "Conflict")
                .containsEntry("message", "duplicate TRK-1");
    }

    @Test
    @DisplayName("MethodArgumentNotValidException -> 400 with field -> message map")
    void handleValidationExceptions_returnsBadRequestWithFieldErrors() throws NoSuchMethodException {
        // Arrange
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new CreateShipmentDto(), "createShipmentDto");
        bindingResult.addError(new FieldError("createShipmentDto", "weight", "Weight must be greater than zero"));
        bindingResult.addError(new FieldError("createShipmentDto", "destination", "Destination is required"));
        MethodParameter parameter = new MethodParameter(
                ShipmentRestController.class.getMethod("createShipment", CreateShipmentDto.class), 0);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        // Act
        ResponseEntity<Map<String, Object>> response = handler.handleValidationExceptions(ex);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody())
                .containsEntry("status", 400)
                .containsEntry("error", "Bad Request");
        assertThat(response.getBody().get("errors")).isEqualTo(Map.of(
                "weight", "Weight must be greater than zero",
                "destination", "Destination is required"));
    }

    @Test
    @DisplayName("MethodArgumentNotValidException without field errors -> 400 with empty errors map")
    void handleValidationExceptions_whenNoFieldErrors_returnsEmptyErrors() throws NoSuchMethodException {
        // Arrange
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new CreateShipmentDto(), "createShipmentDto");
        MethodParameter parameter = new MethodParameter(
                ShipmentRestController.class.getMethod("createShipment", CreateShipmentDto.class), 0);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        // Act
        ResponseEntity<Map<String, Object>> response = handler.handleValidationExceptions(ex);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat((Map<?, ?>) response.getBody().get("errors")).isEmpty();
    }

    @Test
    @DisplayName("Any other exception -> 500 with exception message")
    void handleGeneralException_returnsInternalServerError() {
        // Arrange
        RuntimeException ex = new IllegalStateException("boom");

        // Act
        ResponseEntity<Map<String, Object>> response = handler.handleGeneralException(ex);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody())
                .containsEntry("status", 500)
                .containsEntry("error", "Internal Server Error")
                .containsEntry("message", "boom");
    }

    @Test
    @DisplayName("ЛР5: TaskRejectedException -> 503 with Retry-After and 'try later' message (not 500)")
    void handleTaskRejectedException_returnsServiceUnavailable() {
        // Act
        ResponseEntity<Map<String, Object>> response =
                handler.handleTaskRejectedException(new TaskRejectedException("Executor did not accept task"));

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
        assertThat(response.getBody())
                .containsEntry("status", 503)
                .containsEntry("error", "Service Unavailable")
                .containsEntry("message", "Server is busy with background tasks, please try again later")
                .containsEntry("retryAfterSeconds", 5);
    }

}
