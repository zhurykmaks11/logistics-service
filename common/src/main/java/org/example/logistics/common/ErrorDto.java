package org.example.logistics.common;

/** ЛР7: тіло помилки pricing-service, яке shipment-service показує в попередженні котирування. */
public record ErrorDto(int status, String message) {
}
