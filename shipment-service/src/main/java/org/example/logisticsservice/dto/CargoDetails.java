package org.example.logisticsservice.dto;

import org.example.logistics.common.CargoType;


public interface CargoDetails {

    CargoType getCargoType();

    Double getWeight();
}
