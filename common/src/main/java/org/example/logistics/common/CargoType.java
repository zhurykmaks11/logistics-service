package org.example.logistics.common;

/** ЛР7: спільний тип вантажу — ним користуються і shipment-service, і pricing-service. */
public enum CargoType {
    STANDARD,
    FRAGILE,
    PERISHABLE,
    HAZARDOUS
}
