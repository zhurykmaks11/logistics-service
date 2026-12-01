package org.example.logisticsservice.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakRoleConverterTest {

    private final KeycloakRoleConverter converter = new KeycloakRoleConverter();

    private Jwt jwt(Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "none")
                .issuedAt(Instant.EPOCH)
                .expiresAt(Instant.EPOCH.plusSeconds(300))
                .subject("user-1");
        claims.forEach(builder::claim);
        return builder.build();
    }

    @Test
    @DisplayName("convert: maps realm roles to upper-case ROLE_ authorities")
    void convert_whenRealmRolesPresent_returnsPrefixedUpperCaseAuthorities() {
        // Arrange
        Jwt token = jwt(Map.of("realm_access", Map.of("roles", List.of("viewer", "dispatcher"))));

        // Act
        Collection<GrantedAuthority> authorities = converter.convert(token);

        // Assert
        assertThat(authorities).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_VIEWER", "ROLE_DISPATCHER");
    }

    @Test
    @DisplayName("convert: filters out Keycloak default-roles-* entries")
    void convert_whenDefaultRolesPresent_filtersThemOut() {
        // Arrange
        Jwt token = jwt(Map.of("realm_access",
                Map.of("roles", List.of("default-roles-logistics-realm", "admin"))));

        // Act
        Collection<GrantedAuthority> authorities = converter.convert(token);

        // Assert
        assertThat(authorities).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("convert: returns empty list when realm_access claim is missing")
    void convert_whenRealmAccessMissing_returnsEmpty() {
        // Arrange
        Jwt token = jwt(Map.of());

        // Act
        Collection<GrantedAuthority> authorities = converter.convert(token);

        // Assert
        assertThat(authorities).isEmpty();
    }

    @Test
    @DisplayName("convert: returns empty list when realm_access is empty")
    void convert_whenRealmAccessEmpty_returnsEmpty() {
        // Arrange
        Jwt token = jwt(Map.of("realm_access", Map.of()));

        // Act
        Collection<GrantedAuthority> authorities = converter.convert(token);

        // Assert
        assertThat(authorities).isEmpty();
    }

    @Test
    @DisplayName("convert: returns empty list when roles key is missing")
    void convert_whenRolesMissing_returnsEmpty() {
        // Arrange
        Jwt token = jwt(Map.of("realm_access", Map.of("other", "value")));

        // Act
        Collection<GrantedAuthority> authorities = converter.convert(token);

        // Assert
        assertThat(authorities).isEmpty();
    }

    @Test
    @DisplayName("convert: returns empty list when roles list is empty")
    void convert_whenRolesEmpty_returnsEmpty() {
        // Arrange
        Jwt token = jwt(Map.of("realm_access", Map.of("roles", List.of())));

        // Act
        Collection<GrantedAuthority> authorities = converter.convert(token);

        // Assert
        assertThat(authorities).isEmpty();
    }
}
