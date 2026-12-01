package org.example.logisticsservice.aop;

import org.example.logisticsservice.aop.demo.SelfInvocationDemoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ЛР4: перевірка через справжній Spring-проксі (мінімальний контекст, без БД і @SpringBootTest).
 * Той самий анотований метод ping() викликається двома способами:
 * ззовні (аспект спрацьовує) і через this.ping() (аспект НЕ спрацьовує, і це задумано).
 */
@SpringJUnitConfig(AspectProxyTest.Config.class)
class AspectProxyTest {

    @Configuration
    @EnableAspectJAutoProxy
    static class Config {
        @Bean
        AuditAspect auditAspect() {
            return new AuditAspect();
        }

        @Bean
        SelfInvocationDemoService demoService() {
            return new SelfInvocationDemoService();
        }
    }

    @Autowired
    private AuditAspect auditAspect;

    @Autowired
    private SelfInvocationDemoService demoService;

    @ParameterizedTest
    @ValueSource(classes = {RetryOnTransientFailure.class, Auditable.class, TranslateUniqueViolation.class})
    @DisplayName("Scenario 1: each annotation has @Retention(RUNTIME) and @Target(METHOD)")
    void annotation_isRuntimeAndMethodLevel(Class<?> annotation) {
        assertThat(annotation.getAnnotation(Retention.class).value()).isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(annotation.getAnnotation(Target.class).value()).containsExactly(ElementType.METHOD);
    }

    @Test
    @DisplayName("Scenarios 2-3: call from outside goes through the proxy -> advice fires")
    void externalCall_triggersAdvice() {
        int before = auditAspect.getCount();

        String result = demoService.ping("test");

        assertThat(result).isEqualTo("pong to test");
        assertThat(auditAspect.getCount()).isEqualTo(before + 1);
        assertThat(auditAspect.getLastEntry()).startsWith("action=DEMO_PING");
    }

    @Test
    @DisplayName("Scenario 4: this.ping() inside the class bypasses the proxy -> advice silently does NOT fire")
    void selfInvocation_doesNotTriggerAdvice() {
        int before = auditAspect.getCount();

        String result = demoService.pingViaThis("self");

        assertThat(result).isEqualTo("pong to self"); // метод відпрацював, помилки немає
        assertThat(auditAspect.getCount()).isEqualTo(before); // але аудиту не було
    }
}
