package org.example.logisticsservice.annotation;

import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.security.Principal;

public class CurrentUsernameArgumentResolver implements HandlerMethodArgumentResolver {

    static final String PREFERRED_USERNAME = "preferred_username";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUsername.class)
                && String.class.equals(parameter.getParameterType());
    }


    @Override
    public Object resolveArgument(MethodParameter parameter,
                                  ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) {
        // Spring Security обгортає запит, тому getUserPrincipal() повертає поточний Authentication.
        Principal principal = webRequest.getUserPrincipal();
        if (principal == null) {
            throw new IllegalStateException("@CurrentUsername requires an authenticated user");
        }
        return extractUsername(principal);
    }

    public static String extractUsername(Principal principal) {
        // API: Bearer JWT від Keycloak
        if (principal instanceof JwtAuthenticationToken jwtAuth) {
            String preferred = jwtAuth.getToken().getClaimAsString(PREFERRED_USERNAME);
            if (preferred != null && !preferred.isBlank()) {
                return preferred;
            }
        }
        // UI: вхід через OIDC (oauth2Login)
        if (principal instanceof Authentication auth
                && auth.getPrincipal() instanceof OidcUser oidcUser
                && oidcUser.getPreferredUsername() != null) {
            return oidcUser.getPreferredUsername();
        }
        // Будь-яка інша автентифікація
        return principal.getName();
    }
}
