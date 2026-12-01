package org.example.logisticsservice.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class LogoutControllerTest {

    private static final String KEYCLOAK_LOGOUT_URL =
            "http://localhost:8484/realms/logistics-realm/protocol/openid-connect/logout"
                    + "?client_id=logistics-client&post_logout_redirect_uri=http://localhost:8080/";

    private final LogoutController controller = new LogoutController();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("logout: invalidates session, clears security context and redirects to Keycloak")
    void logout_whenSessionExists_invalidatesSessionAndRedirects() throws IOException {
        // Arrange
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user", "pw"));

        // Act
        controller.logout(request, response);

        // Assert
        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getRedirectedUrl()).isEqualTo(KEYCLOAK_LOGOUT_URL);
    }

    @Test
    @DisplayName("logout: without session still clears context and redirects, no session is created")
    void logout_whenNoSession_redirectsWithoutCreatingSession() throws IOException {
        // Arrange
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user", "pw"));

        // Act
        controller.logout(request, response);

        // Assert
        assertThat(request.getSession(false)).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getRedirectedUrl()).isEqualTo(KEYCLOAK_LOGOUT_URL);
    }
}
