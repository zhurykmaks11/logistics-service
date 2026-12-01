package org.example.pricingservice;

import org.example.logistics.common.CargoType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingCalculatorTest {

    private final PricingCalculator calculator = new PricingCalculator(0);

    @ParameterizedTest(name = "{0}, 10 kg → {1}")
    @CsvSource({"STANDARD, 195.00", "FRAGILE, 253.50", "PERISHABLE, 292.50"})
    @DisplayName("Tariff = (150 + 4.5 × kg) × cargo multiplier")
    void tariff_appliesCargoMultiplier(CargoType type, String expected) {
        assertThat(calculator.tariff(10.0, type)).isEqualByComparingTo(new BigDecimal(expected));
    }

    @Test
    @DisplayName("HAZARDOUS cargo is not priced automatically")
    void tariff_hazardous_isRejected() {
        assertThatThrownBy(() -> calculator.tariff(10.0, CargoType.HAZARDOUS))
                .isInstanceOf(PricingCalculator.UnsupportedCargoException.class)
                .hasMessage("Tariff provider does not price HAZARDOUS cargo automatically");
    }

    @Test
    @DisplayName("Distance: 15 km within one city (case/space-insensitive), stable 100–999 km otherwise")
    void distance_isDeterministic() {
        assertThat(calculator.distanceKm(" Київ", "київ ")).isEqualTo(15.0);
        double kyivLviv = calculator.distanceKm("Київ", "Львів");
        assertThat(kyivLviv).isBetween(100.0, 999.0).isEqualTo(calculator.distanceKm("Київ", "Львів"));
    }
}
