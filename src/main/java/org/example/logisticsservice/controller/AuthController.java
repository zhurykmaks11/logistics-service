package org.example.logisticsservice.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final OAuth2AuthorizedClientService authorizedClientService;

    public AuthController(@Autowired(required = false) OAuth2AuthorizedClientService authorizedClientService) {
        this.authorizedClientService = authorizedClientService;
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getCurrentUser(Authentication authentication) {
        Map<String, Object> response = new HashMap<>();

        if (authentication == null) {
            response.put("authenticated", false);
            return ResponseEntity.ok(response);
        }

        response.put("authenticated", true);
        response.put("username", authentication.getName());

        List<String> appRoles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(role -> role.startsWith("ROLE_"))
                .collect(Collectors.toList());

        List<String> roles = appRoles.isEmpty()
                ? authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toList())
                : appRoles;

        response.put("roles", roles);

        if (authentication instanceof OAuth2AuthenticationToken oauth2Token) {
            response.put("authType", "OIDC");
            if (authentication.getPrincipal() instanceof OidcUser oidcUser) {
                response.put("email", oidcUser.getEmail());
                response.put("fullName", oidcUser.getFullName());
            }
            if (authorizedClientService != null) {
                try {
                    OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                            oauth2Token.getAuthorizedClientRegistrationId(),
                            oauth2Token.getName()
                    );
                    if (client != null && client.getAccessToken() != null) {
                        response.put("token", client.getAccessToken().getTokenValue());
                    }
                } catch (Exception ignored) {
                }
            }
        } else if (authentication.getPrincipal() instanceof Jwt jwt) {
            response.put("authType", "JWT");
            response.put("subject", jwt.getSubject());
            String preferredUsername = jwt.getClaimAsString("preferred_username");
            response.put("username", preferredUsername != null ? preferredUsername : jwt.getSubject());
            response.put("token", jwt.getTokenValue());
        } else {
            response.put("authType", "UNKNOWN");
        }

        return ResponseEntity.ok(response);
    }
}
