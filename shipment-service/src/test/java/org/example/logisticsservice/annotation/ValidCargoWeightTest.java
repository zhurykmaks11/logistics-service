package org.example.logisticsservice.annotation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.metadata.ConstraintDescriptor;
import org.example.logisticsservice.controller.GlobalExceptionHandler;
import org.example.logisticsservice.controller.ShipmentRestController;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.example.logisticsservice.service.ShipmentService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ValidCargoWeightTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static CreateShipmentDto createDto(CargoType cargoType, Double weight) {
        return CreateShipmentDto.builder()
                .trackingNumber("TRK-LAB3")
                .senderLocation("Kyiv")
                .destination("Lviv")
                .cargoType(cargoType)
                .weight(weight)
                .build();
    }

    /** Лише порушення нашого constraint-а (без @NotNull, @Positive тощо). */
    private static <T> List<ConstraintViolation<T>> cargoViolations(T dto) {
        return validator.validate(dto).stream()
                .filter(v -> v.getConstraintDescriptor().getAnnotation() instanceof ValidCargoWeight)
                .toList();
    }

    private static List<Class<?>> validatorClasses(ConstraintDescriptor<?> descriptor) {
        return List.copyOf(descriptor.getConstraintValidatorClasses());
    }

    // ---------- AC1 ----------

    @Test
    @DisplayName("AC1: class-level @Constraint(validatedBy) is discovered by Bean Validation metadata")
    void constraintMetadata_whenDtoAnnotated_pointsToCargoWeightValidator() {
        // Act
        Set<ConstraintDescriptor<?>> classLevel = validator
                .getConstraintsForClass(CreateShipmentDto.class)
                .getConstraintDescriptors();

        // Assert
        List<ConstraintDescriptor<?>> ours = classLevel.stream()
                .filter(d -> d.getAnnotation() instanceof ValidCargoWeight)
                .toList();
        assertThat(ours).hasSize(1);
        assertThat(validatorClasses(ours.getFirst())).containsExactly(CargoWeightValidator.class);
    }

    @Test
    @DisplayName("AC1: validator is created and invoked by Bean Validation itself (no manual new)")
    void validate_whenRuleBroken_validatorInvokedAutomatically() {
        // Arrange — тут немає жодного new CargoWeightValidator()
        CreateShipmentDto dto = createDto(CargoType.FRAGILE, 600.0);

        // Act
        List<ConstraintViolation<CreateShipmentDto>> violations = cargoViolations(dto);

        // Assert — порушення з'явилось, отже Hibernate Validator сам знайшов і викликав валідатор
        assertThat(violations).hasSize(1);
        assertThat(validatorClasses(violations.getFirst().getConstraintDescriptor()))
                .contains(CargoWeightValidator.class);
    }

    // ---------- AC2 ----------

    @ParameterizedTest(name = "{0} {1} kg is valid")
    @CsvSource({
            "STANDARD,   20000",
            "STANDARD,   1",
            "PERISHABLE, 5000",
            "HAZARDOUS,  1000",
            "FRAGILE,    500",
            "FRAGILE,    0.5"
    })
    @DisplayName("AC2: weight within the cargo-type limit -> no violation")
    void validate_whenWeightWithinLimit_noViolation(CargoType cargoType, Double weight) {
        // Arrange
        CreateShipmentDto dto = createDto(cargoType, weight);

        // Act + Assert
        assertThat(cargoViolations(dto)).isEmpty();
        assertThat(validator.validate(dto)).isEmpty();
    }

    @Test
    @DisplayName("AC2: null weight / cargo type are skipped by the constraint (handled by @NotNull)")
    void validate_whenWeightOrTypeNull_constraintSkipped() {
        // Act + Assert
        assertThat(cargoViolations(createDto(CargoType.FRAGILE, null))).isEmpty();
        assertThat(cargoViolations(createDto(null, 999_999.0))).isEmpty();
    }

    // ---------- AC3 ----------

    @ParameterizedTest(name = "{0} {1} kg -> violation")
    @CsvSource(delimiter = '|', value = {
            "FRAGILE    | 500.1   | Cargo type FRAGILE allows at most 500.0 kg, but got 500.1 kg",
            "HAZARDOUS  | 1500    | Cargo type HAZARDOUS allows at most 1000.0 kg, but got 1500.0 kg",
            "PERISHABLE | 5001    | Cargo type PERISHABLE allows at most 5000.0 kg, but got 5001.0 kg",
            "STANDARD   | 25000   | Cargo type STANDARD allows at most 20000.0 kg, but got 25000.0 kg"
    })
    @DisplayName("AC3: weight above the limit -> violation on 'weight' with a clear message")
    void validate_whenWeightExceedsLimit_violationWithClearMessage(CargoType cargoType, Double weight,
                                                                    String expectedMessage) {
        // Arrange
        CreateShipmentDto dto = createDto(cargoType, weight);

        // Act
        List<ConstraintViolation<CreateShipmentDto>> violations = cargoViolations(dto);

        // Assert
        assertThat(violations).hasSize(1);
        ConstraintViolation<CreateShipmentDto> violation = violations.getFirst();
        assertThat(violation.getMessage()).isEqualTo(expectedMessage);
        assertThat(violation.getPropertyPath().toString()).isEqualTo("weight");
    }

    @Test
    @DisplayName("AC3: the same rule works for UpdateShipmentDto")
    void validate_whenUpdateDtoTooHeavy_violation() {
        // Arrange
        UpdateShipmentDto dto = UpdateShipmentDto.builder()
                .senderLocation("Kyiv").destination("Odesa")
                .cargoType(CargoType.HAZARDOUS).weight(1200.0)
                .status(ShipmentStatus.IN_TRANSIT)
                .build();

        // Act
        List<ConstraintViolation<UpdateShipmentDto>> violations = cargoViolations(dto);

        // Assert
        assertThat(violations).singleElement()
                .extracting(ConstraintViolation::getMessage)
                .isEqualTo("Cargo type HAZARDOUS allows at most 1000.0 kg, but got 1200.0 kg");
    }

    @Test
    @DisplayName("AC2+AC3 via real HTTP request: 400 with explained message, service is not called")
    void postShipment_whenTooHeavyForCargoType_returns400WithMessage() throws Exception {
        // Arrange
        ShipmentService service = mock(ShipmentService.class);
        LocalValidatorFactoryBean springValidator = new LocalValidatorFactoryBean();
        springValidator.afterPropertiesSet();
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ShipmentRestController(service, null))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(springValidator)
                .build();
        String body = """
                {
                  "trackingNumber": "TRK-GLASS-1",
                  "senderLocation": "Kyiv",
                  "destination": "Lviv",
                  "weight": 750.0,
                  "cargoType": "FRAGILE"
                }
                """;

        // Act + Assert
        mockMvc.perform(post("/api/v1/shipments").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.weight")
                        .value("Cargo type FRAGILE allows at most 500.0 kg, but got 750.0 kg"));
        verify(service, never()).createShipment(any());
    }
}
