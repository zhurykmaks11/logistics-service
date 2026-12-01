package org.example.logisticsservice.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private static final Instant ISSUED = Instant.EPOCH;
    private static final Instant EXPIRES = Instant.EPOCH.plusSeconds(300);

    @Mock
    private OAuth2AuthorizedClientService authorizedClientService;

    private Jwt jwt(String preferredUsername) {
        Jwt.Builder builder = Jwt.withTokenValue("jwt-token-value")
                .header("alg", "none")
                .subject("subject-123")
                .issuedAt(ISSUED)
                .expiresAt(EXPIRES);
        if (preferredUsername != null) {
            builder.claim("preferred_username", preferredUsername);
        }
        return builder.build();
    }

    private OAuth2AuthenticationToken oidcToken() {
        OidcIdToken idToken = new OidcIdToken("id-token", ISSUED, EXPIRES, Map.of(
                "sub", "oidc-user",
                "email", "ivan@example.com",
                "name", "Ivan Petrenko"));
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_DISPATCHER"));
        DefaultOidcUser oidcUser = new DefaultOidcUser(authorities, idToken);
        return new OAuth2AuthenticationToken(oidcUser, authorities, "keycloak");
    }

    private OAuth2AuthorizedClient authorizedClient() {
        ClientRegistration registration = ClientRegistration.withRegistrationId("keycloak")
                .clientId("logistics-client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/callback")
                .authorizationUri("http://localhost/auth")
                .tokenUri("http://localhost/token")
                .build();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "oidc-access-token", ISSUED, EXPIRES);
        return new OAuth2AuthorizedClient(registration, "oidc-user", accessToken);
    }

    @Test
    @DisplayName("getCurrentUser: returns authenticated=false for anonymous request")
    void getCurrentUser_whenAuthenticationNull_returnsNotAuthenticated() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);

        // Act
        ResponseEntity<Map<String, Object>> response = controller.getCurrentUser(null);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsExactly(Map.entry("authenticated", false));
    }

    @Test
    @DisplayName("getCurrentUser: JWT auth returns subject, preferred_username, ROLE_ roles and token")
    void getCurrentUser_whenJwtAuthentication_returnsJwtDetails() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt("ivan"), List.of(
                new SimpleGrantedAuthority("ROLE_VIEWER"),
                new SimpleGrantedAuthority("SCOPE_profile")));

        // Act
        Map<String, Object> body = controller.getCurrentUser(authentication).getBody();

        // Assert
        assertThat(body)
                .containsEntry("authenticated", true)
                .containsEntry("authType", "JWT")
                .containsEntry("subject", "subject-123")
                .containsEntry("username", "ivan")
                .containsEntry("token", "jwt-token-value")
                .containsEntry("roles", List.of("ROLE_VIEWER"));
    }

    @Test
    @DisplayName("getCurrentUser: JWT without preferred_username falls back to subject")
    void getCurrentUser_whenJwtWithoutPreferredUsername_usesSubjectAsUsername() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt(null),
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        // Act
        Map<String, Object> body = controller.getCurrentUser(authentication).getBody();

        // Assert
        assertThat(body).containsEntry("username", "subject-123");
    }

    @Test
    @DisplayName("getCurrentUser: without ROLE_ authorities returns all authorities as roles")
    void getCurrentUser_whenNoRolePrefixedAuthorities_returnsAllAuthorities() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);
        TestingAuthenticationToken authentication =
                new TestingAuthenticationToken("plain-user", "pw", "SCOPE_read", "SCOPE_write");

        // Act
        Map<String, Object> body = controller.getCurrentUser(authentication).getBody();

        // Assert
        assertThat(body)
                .containsEntry("username", "plain-user")
                .containsEntry("roles", List.of("SCOPE_read", "SCOPE_write"))
                .containsEntry("authType", "UNKNOWN");
    }

    @Test
    @DisplayName("getCurrentUser: OIDC auth returns email, full name and access token from client service")
    void getCurrentUser_whenOidcAuthentication_returnsOidcDetailsAndToken() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);
        OAuth2AuthenticationToken authentication = oidcToken();
        when(authorizedClientService.loadAuthorizedClient("keycloak", "oidc-user")).thenReturn(authorizedClient());

        // Act
        Map<String, Object> body = controller.getCurrentUser(authentication).getBody();

        // Assert
        assertThat(body)
                .containsEntry("authType", "OIDC")
                .containsEntry("username", "oidc-user")
                .containsEntry("email", "ivan@example.com")
                .containsEntry("fullName", "Ivan Petrenko")
                .containsEntry("token", "oidc-access-token")
                .containsEntry("roles", List.of("ROLE_DISPATCHER"));
        verify(authorizedClientService).loadAuthorizedClient("keycloak", "oidc-user");
    }

    @Test
    @DisplayName("getCurrentUser: OIDC auth without stored client omits token")
    void getCurrentUser_whenOidcClientNotFound_omitsToken() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);
        when(authorizedClientService.loadAuthorizedClient("keycloak", "oidc-user")).thenReturn(null);

        // Act
        Map<String, Object> body = controller.getCurrentUser(oidcToken()).getBody();

        // Assert
        assertThat(body).containsEntry("authType", "OIDC").doesNotContainKey("token");
    }

    @Test
    @DisplayName("getCurrentUser: exception from client service is swallowed and token omitted")
    void getCurrentUser_whenClientServiceThrows_omitsTokenAndReturnsOk() {
        // Arrange
        AuthController controller = new AuthController(authorizedClientService);
        when(authorizedClientService.loadAuthorizedClient("keycloak", "oidc-user"))
                .thenThrow(new IllegalStateException("store unavailable"));

        // Act
        ResponseEntity<Map<String, Object>> response = controller.getCurrentUser(oidcToken());

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("email", "ivan@example.com").doesNotContainKey("token");
    }

    @Test
    @DisplayName("getCurrentUser: OIDC auth without client service bean omits token")
    void getCurrentUser_whenClientServiceAbsent_omitsToken() {
        // Arrange
        AuthController controller = new AuthController(null);

        // Act
        Map<String, Object> body = controller.getCurrentUser(oidcToken()).getBody();

        // Assert
        assertThat(body).containsEntry("authType", "OIDC").doesNotContainKey("token");
        verify(authorizedClientService, never()).loadAuthorizedClient("keycloak", "oidc-user");
    }
}
