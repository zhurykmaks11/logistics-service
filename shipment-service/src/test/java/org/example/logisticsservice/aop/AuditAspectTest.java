package org.example.logisticsservice.aop;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** ЛР4: unit-тест @AfterReturning-advice. JoinPoint — mock, без Spring-контексту. */
@ExtendWith(MockitoExtension.class)
class AuditAspectTest {

    @Mock
    private JoinPoint joinPoint;

    @Mock
    private Signature signature;

    private final AuditAspect aspect = new AuditAspect();
    private Auditable auditable;

    @Auditable("SHIPMENT_DELETED")
    void annotated() {
    }

    @BeforeEach
    void setUp() throws Exception {
        auditable = getClass().getDeclaredMethod("annotated").getAnnotation(Auditable.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.toShortString()).thenReturn("ShipmentServiceImpl.deleteShipment(..)");
        when(joinPoint.getArgs()).thenReturn(new Object[]{7L});
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("audit: records action, user, method and arguments")
    void audit_whenAuthenticated_recordsWhoDidWhat() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("admin", "n/a", "ROLE_ADMIN"));

        aspect.audit(joinPoint, auditable);

        assertThat(aspect.getCount()).isEqualTo(1);
        assertThat(aspect.getLastEntry()).isEqualTo(
                "action=SHIPMENT_DELETED user=admin method=ShipmentServiceImpl.deleteShipment(..) args=[7]");
    }

    @Test
    @DisplayName("audit: JWT from Keycloak -> user is preferred_username, not UUID sub")
    void audit_whenJwt_usesPreferredUsername() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .subject("9f1c-uuid").claim("preferred_username", "dispatcher").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        aspect.audit(joinPoint, auditable);

        assertThat(aspect.getLastEntry()).contains("user=dispatcher");
    }

    @Test
    @DisplayName("audit: no authenticated user -> user=anonymous")
    void audit_whenNoUser_usesAnonymous() {
        aspect.audit(joinPoint, auditable);

        assertThat(aspect.getLastEntry()).contains("user=" + AuditAspect.ANONYMOUS);
    }
}
