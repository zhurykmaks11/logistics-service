package org.example.logisticsservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jwt.SignedJWT;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.util.*;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.NEVER))
                .authorizeHttpRequests(auth -> auth
                        // AC 6: Endpoint access restriction at SecurityFilterChain level
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                );

        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain uiSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/**")
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error", "/favicon.ico", "/css/**", "/js/**", "/logout", "/app-logout", "/api/v1/auth/logout").permitAll()
                        .anyRequest().authenticated()
                )
                .oauth2Login(oauth2 -> oauth2
                        .userInfoEndpoint(userInfo -> userInfo
                                .oidcUserService(oidcUserService())
                                .userAuthoritiesMapper(userAuthoritiesMapper()))
                )
                .logout(AbstractHttpConfigurer::disable);

        return http.build();
    }


    @Bean
    public OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService() {
        OidcUserService delegate = new OidcUserService();
        return userRequest -> {
            OidcUser oidcUser = delegate.loadUser(userRequest);
            Set<GrantedAuthority> authorities = new HashSet<>(oidcUser.getAuthorities());

            if (oidcUser.getIdToken() != null) {
                extractKeycloakRoles(oidcUser.getIdToken().getClaims(), authorities);
            }
            if (oidcUser.getUserInfo() != null) {
                extractKeycloakRoles(oidcUser.getUserInfo().getClaims(), authorities);
            }
            if (userRequest.getAccessToken() != null) {
                extractRolesFromTokenString(userRequest.getAccessToken().getTokenValue(), authorities);
            }

            return new DefaultOidcUser(authorities, oidcUser.getIdToken(), oidcUser.getUserInfo(), "preferred_username");
        };
    }

    private void extractRolesFromTokenString(String tokenValue, Set<GrantedAuthority> target) {
        try {
            SignedJWT jwt = SignedJWT.parse(tokenValue);
            extractKeycloakRoles(jwt.getJWTClaimsSet().getClaims(), target);
        } catch (Exception ignored) {
        }
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRoleConverter());
        return converter;
    }

    /**
     * Authorities Mapper to extract Keycloak realm roles for UI OIDC session
     */
    @Bean
    public GrantedAuthoritiesMapper userAuthoritiesMapper() {
        return (authorities) -> {
            Set<GrantedAuthority> mappedAuthorities = new HashSet<>();
            for (GrantedAuthority authority : authorities) {
                mappedAuthorities.add(authority);
                if (authority instanceof OidcUserAuthority oidcUserAuthority) {
                    if (oidcUserAuthority.getIdToken() != null) {
                        extractKeycloakRoles(oidcUserAuthority.getIdToken().getClaims(), mappedAuthorities);
                    }
                    if (oidcUserAuthority.getUserInfo() != null) {
                        extractKeycloakRoles(oidcUserAuthority.getUserInfo().getClaims(), mappedAuthorities);
                    }
                } else if (authority instanceof OAuth2UserAuthority oauth2UserAuthority) {
                    extractKeycloakRoles(oauth2UserAuthority.getAttributes(), mappedAuthorities);
                }
            }
            return mappedAuthorities;
        };
    }

    @SuppressWarnings("unchecked")
    private void extractKeycloakRoles(Map<String, Object> claims, Set<GrantedAuthority> target) {
        if (claims == null || !claims.containsKey("realm_access")) {
            return;
        }
        Object realmAccessObj = claims.get("realm_access");
        if (realmAccessObj instanceof Map<?, ?> realmAccess) {
            Object rolesObj = realmAccess.get("roles");
            if (rolesObj instanceof Collection<?> roles) {
                for (Object role : roles) {
                    if (role instanceof String roleName && !roleName.startsWith("default-roles-")) {
                        target.add(new SimpleGrantedAuthority("ROLE_" + roleName.toUpperCase()));
                    }
                }
            }
        }
    }
}
