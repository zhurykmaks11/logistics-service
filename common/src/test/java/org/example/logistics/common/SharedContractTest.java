package org.example.logistics.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ЛР7: common — контракт між сервісами. Назви констант CargoType передаються по HTTP і зберігаються в БД
 * shipment-service, тому їх зміна ламає обидва сервіси.
 */
class SharedContractTest {

    @Test
    @DisplayName("CargoType names are part of the wire/database contract")
    void cargoTypeNames_areStable() {
        assertThat(CargoType.values()).extracting(Enum::name)
                .containsExactly("STANDARD", "FRAGILE", "PERISHABLE", "HAZARDOUS");
    }

    @Test
    @DisplayName("DTOs are value objects (records)")
    void dtos_areValueObjects() {
        assertThat(new TariffDto(10.0, CargoType.STANDARD, new BigDecimal("195.00")))
                .isEqualTo(new TariffDto(10.0, CargoType.STANDARD, new BigDecimal("195.00")));
        assertThat(DistanceEstimateDto.class.isRecord()).isTrue();
        assertThat(ErrorDto.class.isRecord()).isTrue();
    }
}
