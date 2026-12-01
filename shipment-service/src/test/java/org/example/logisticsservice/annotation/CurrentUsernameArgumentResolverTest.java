package org.example.logisticsservice.annotation;

import org.example.logisticsservice.controller.ShipmentRestController;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.service.ShipmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.ServletWebRequest;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ЛР3, Тип 3 — @CurrentUsername + CurrentUsernameArgumentResolver (AC6, AC7, AC8).
 */
class CurrentUsernameArgumentResolverTest {

    /** Фіктивний метод контролера: різні варіанти параметрів для supportsParameter. */
    @SuppressWarnings("unused")
    static class SampleHandler {
        void handle(@CurrentUsername String username, String plain, @CurrentUsername Integer wrongType) {
        }
    }

    private final CurrentUsernameArgumentResolver resolver = new CurrentUsernameArgumentResolver();

    private MethodParameter annotatedParam;
    private MethodParameter plainParam;
    private MethodParameter wrongTypeParam;

    @BeforeEach
    void setUp() throws NoSuchMethodException {
        Method handle = SampleHandler.class.getDeclaredMethod("handle", String.class, String.class, Integer.class);
        annotatedParam = new MethodParameter(handle, 0);
        plainParam = new MethodParameter(handle, 1);
        wrongTypeParam = new MethodParameter(handle, 2);
    }

    private static JwtAuthenticationToken keycloakJwt(String preferredUsername) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("8f14e45f-ceea-467a-9575-000000000001"); // sub у Keycloak — це UUID
        if (preferredUsername != null) {
            builder.claim("preferred_username", preferredUsername);
        }
        return new JwtAuthenticationToken(builder.build());
    }

    private static ServletWebRequest requestWith(java.security.Principal principal) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setUserPrincipal(principal);
        return new ServletWebRequest(request);
    }

    // ---------- AC6: supportsParameter ----------

    @Test
    @DisplayName("AC6: supportsParameter -> true for String parameter with @CurrentUsername")
    void supportsParameter_whenAnnotatedString_returnsTrue() {
        assertThat(resolver.supportsParameter(annotatedParam)).isTrue();
    }

    @Test
    @DisplayName("AC6: supportsParameter -> false for parameter WITHOUT @CurrentUsername")
    void supportsParameter_whenNotAnnotated_returnsFalse() {
        assertThat(resolver.supportsParameter(plainParam)).isFalse();
    }

    @Test
    @DisplayName("AC6: supportsParameter -> false for annotated parameter of a wrong type")
    void supportsParameter_whenAnnotatedButNotString_returnsFalse() {
        assertThat(resolver.supportsParameter(wrongTypeParam)).isFalse();
    }

    // ---------- AC7: resolveArgument ----------

    @Test
    @DisplayName("AC7: JWT -> preferred_username (not the UUID subject), type String")
    void resolveArgument_whenJwtWithPreferredUsername_returnsUsername() {
        // Arrange
        JwtAuthenticationToken auth = keycloakJwt("driver.ivan");

        // Act
        Object result = resolver.resolveArgument(annotatedParam, null, requestWith(auth), null);

        // Assert
        assertThat(result).isInstanceOf(String.class).isEqualTo("driver.ivan");
        assertThat(auth.getName()).isEqualTo("8f14e45f-ceea-467a-9575-000000000001");
    }

    @Test
    @DisplayName("AC7: JWT without preferred_username -> falls back to subject")
    void resolveArgument_whenJwtWithoutPreferredUsername_returnsSubject() {
        Object result = resolver.resolveArgument(annotatedParam, null, requestWith(keycloakJwt(null)), null);

        assertThat(result).isEqualTo("8f14e45f-ceea-467a-9575-000000000001");
    }

    @Test
    @DisplayName("AC7: OIDC login (UI) -> preferred_username from OidcUser")
    void resolveArgument_whenOidcLogin_returnsPreferredUsername() {
        // Arrange
        OidcIdToken idToken = OidcIdToken.withTokenValue("id-token")
                .claim("sub", "uuid-oidc")
                .claim("preferred_username", "dispatcher")
                .build();
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_DISPATCHER"));
        OAuth2AuthenticationToken auth = new OAuth2AuthenticationToken(
                new DefaultOidcUser(authorities, idToken), authorities, "keycloak");

        // Act
        Object result = resolver.resolveArgument(annotatedParam, null, requestWith(auth), null);

        // Assert
        assertThat(result).isEqualTo("dispatcher");
    }

    @Test
    @DisplayName("AC7: any other Authentication -> principal name")
    void resolveArgument_whenPlainAuthentication_returnsName() {
        Object result = resolver.resolveArgument(annotatedParam, null,
                requestWith(new UsernamePasswordAuthenticationToken("petro", "n/a")), null);

        assertThat(result).isEqualTo("petro");
    }

    @Test
    @DisplayName("AC7: no authenticated user -> clear exception")
    void resolveArgument_whenNoPrincipal_throws() {
        assertThatThrownBy(() -> resolver.resolveArgument(annotatedParam, null, requestWith(null), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("@CurrentUsername requires an authenticated user");
    }

    // ---------- AC8: реальний запит, значення використовується в тілі методу ----------

    @Test
    @DisplayName("AC8: GET /api/v1/shipments/my returns only shipments assigned to the current user")
    void getMyShipments_realRequest_filtersByResolvedUsername() throws Exception {
        // Arrange
        ShipmentService service = mock(ShipmentService.class);
        when(service.getAllShipments()).thenReturn(List.of(
                ShipmentResponseDto.builder().id(1L).trackingNumber("TRK-1").assignedDriver("driver.ivan").build(),
                ShipmentResponseDto.builder().id(2L).trackingNumber("TRK-2").assignedDriver("driver.petro").build(),
                ShipmentResponseDto.builder().id(3L).trackingNumber("TRK-3").assignedDriver(null).build(),
                ShipmentResponseDto.builder().id(4L).trackingNumber("TRK-4").assignedDriver("DRIVER.IVAN").build()
        ));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ShipmentRestController(service, null))
                .setCustomArgumentResolvers(new CurrentUsernameArgumentResolver())
                .build();

        // Act + Assert
        mockMvc.perform(get("/api/v1/shipments/my").principal(keycloakJwt("driver.ivan")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].trackingNumber").value("TRK-1"))
                .andExpect(jsonPath("$[1].trackingNumber").value("TRK-4"));
        verify(service).getAllShipments();
    }

    @Test
    @DisplayName("AC8: a different user gets a different result from the same endpoint")
    void getMyShipments_otherUser_getsOwnShipments() throws Exception {
        // Arrange
        ShipmentService service = mock(ShipmentService.class);
        when(service.getAllShipments()).thenReturn(List.of(
                ShipmentResponseDto.builder().id(1L).trackingNumber("TRK-1").assignedDriver("driver.ivan").build(),
                ShipmentResponseDto.builder().id(2L).trackingNumber("TRK-2").assignedDriver("driver.petro").build()
        ));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ShipmentRestController(service, null))
                .setCustomArgumentResolvers(new CurrentUsernameArgumentResolver())
                .build();

        // Act + Assert
        mockMvc.perform(get("/api/v1/shipments/my").principal(keycloakJwt("driver.petro")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].trackingNumber").value("TRK-2"));
    }
}
