package org.example.logisticsservice.annotation;

import org.example.logisticsservice.controller.ShipmentRestController;
import org.example.logistics.common.CargoType;
import org.example.logisticsservice.domain.ShipmentStatus;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.service.ShipmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ЛР3, Тип 2 — @PostCreated (AC4, AC5).
 * Порівнюємо контролер з @PostCreated і контролер з оригінальними @PostMapping + @ResponseStatus(CREATED).
 */
class PostCreatedTest {

    /** Варіант із композитною анотацією. */
    @RestController
    @RequestMapping("/composed")
    static class ComposedController {
        @PostCreated
        public Map<String, String> create(@RequestBody Map<String, String> body) {
            return body;
        }

        @PostCreated("/child")
        public Map<String, String> createChild(@RequestBody Map<String, String> body) {
            return body;
        }
    }

    /** Той самий контролер з оригінальними, нескомбінованими анотаціями. */
    @RestController
    @RequestMapping("/original")
    static class OriginalController {
        @PostMapping
        @ResponseStatus(HttpStatus.CREATED)
        public Map<String, String> create(@RequestBody Map<String, String> body) {
            return body;
        }

        @PostMapping("/child")
        @ResponseStatus(HttpStatus.CREATED)
        public Map<String, String> createChild(@RequestBody Map<String, String> body) {
            return body;
        }
    }

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new ComposedController(), new OriginalController())
            .build();

    // ---------- AC4: анотація сама позначена обома оригінальними анотаціями ----------

    @Test
    @DisplayName("AC4: merged @RequestMapping / @ResponseStatus are identical for composed and original")
    void mergedAnnotations_composedVsOriginal_areEqual() throws Exception {
        // Arrange
        Method composed = ComposedController.class.getMethod("createChild", Map.class);
        Method original = OriginalController.class.getMethod("createChild", Map.class);

        // Act
        RequestMapping composedMapping = AnnotatedElementUtils.findMergedAnnotation(composed, RequestMapping.class);
        RequestMapping originalMapping = AnnotatedElementUtils.findMergedAnnotation(original, RequestMapping.class);
        ResponseStatus composedStatus = AnnotatedElementUtils.findMergedAnnotation(composed, ResponseStatus.class);
        ResponseStatus originalStatus = AnnotatedElementUtils.findMergedAnnotation(original, ResponseStatus.class);

        // Assert
        assertThat(composedMapping).isNotNull();
        assertThat(composedMapping.method()).containsExactly(RequestMethod.POST)
                .isEqualTo(originalMapping.method());
        assertThat(composedMapping.path()).containsExactly("/child")
                .isEqualTo(originalMapping.path());
        assertThat(composedStatus).isNotNull();
        assertThat(composedStatus.code()).isEqualTo(HttpStatus.CREATED)
                .isEqualTo(originalStatus.code());
    }

    @Test
    @DisplayName("AC4: @PostCreated is meta-annotated with @RequestMapping(POST) and @ResponseStatus(CREATED)")
    void postCreated_isMetaAnnotatedWithBothOriginals() {
        // Act
        RequestMapping mapping = PostCreated.class.getAnnotation(RequestMapping.class);
        ResponseStatus responseStatus = PostCreated.class.getAnnotation(ResponseStatus.class);

        // Assert
        assertThat(mapping.method()).containsExactly(RequestMethod.POST);
        // Звичайний reflection не обробляє @AliasFor: у @ResponseStatus(HttpStatus.CREATED) заповнено value(),
        // а code() лишається дефолтним 500. Тому тут читаємо саме value().
        assertThat(responseStatus.value()).isEqualTo(HttpStatus.CREATED);
    }

    // ---------- AC5: однакова поведінка під час виконання ----------

    @ParameterizedTest(name = "POST {0} -> 201 Created")
    @ValueSource(strings = {"/composed", "/original", "/composed/child", "/original/child"})
    @DisplayName("AC5: POST returns 201 and the body for both variants")
    void post_bothVariants_return201(String path) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"box\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("box"));
    }

    @ParameterizedTest(name = "GET {0} -> 405")
    @ValueSource(strings = {"/composed", "/original"})
    @DisplayName("AC5: routing is POST-only for both variants (GET -> 405 Method Not Allowed)")
    void get_bothVariants_return405(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isMethodNotAllowed());
    }

    @ParameterizedTest(name = "POST {0} -> 404")
    @ValueSource(strings = {"/composed/unknown", "/original/unknown"})
    @DisplayName("AC5: unknown sub-path is not routed for both variants (404)")
    void post_unknownPath_bothVariants_return404(String path) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    // ---------- AC5 на реальному ендпоінті проєкту ----------

    @Test
    @DisplayName("AC5: real POST /api/v1/shipments with @PostCreated returns 201 Created")
    void createShipment_realEndpoint_returns201() throws Exception {
        // Arrange
        ShipmentService service = mock(ShipmentService.class);
        when(service.createShipment(any(CreateShipmentDto.class))).thenReturn(ShipmentResponseDto.builder()
                .id(42L).trackingNumber("TRK-201").cargoType(CargoType.STANDARD).status(ShipmentStatus.CREATED)
                .build());
        MockMvc realMvc = MockMvcBuilders.standaloneSetup(new ShipmentRestController(service, null)).build();
        String body = """
                {"trackingNumber":"TRK-201","senderLocation":"Kyiv","destination":"Lviv",
                 "weight":10.0,"cargoType":"STANDARD"}
                """;

        // Act + Assert
        realMvc.perform(post("/api/v1/shipments").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.trackingNumber").value("TRK-201"));
    }

    @Test
    @DisplayName("AC5: GET /api/v1/shipments still routes to the list endpoint, not to create")
    void getShipments_realEndpoint_routesToListNotCreate() throws Exception {
        // Arrange
        ShipmentService service = mock(ShipmentService.class);
        when(service.getAllShipments()).thenReturn(List.of());
        MockMvc realMvc = MockMvcBuilders.standaloneSetup(new ShipmentRestController(service, null)).build();

        // Act + Assert
        realMvc.perform(get("/api/v1/shipments"))
                .andExpect(status().isOk());
        verify(service).getAllShipments();
        verify(service, never()).createShipment(any());
    }
}
