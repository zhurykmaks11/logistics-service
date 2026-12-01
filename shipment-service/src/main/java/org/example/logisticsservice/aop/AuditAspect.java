package org.example.logisticsservice.aop;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.example.logisticsservice.annotation.CurrentUsernameArgumentResolver;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ЛР4, аспект 2: журнал аудиту «ХТО виконав ЯКУ дію і НАД ЧИМ».
 * <p>
 * Чим це відрізняється від звичайного логування:
 * <ul>
 *   <li>записується автор дії (логін із Spring Security; для JWT це {@code preferred_username});</li>
 *   <li>записуються лише УСПІШНІ бізнес-дії: якщо метод кинув виняток (403, 404, 409...),
 *       {@code @AfterReturning} не спрацьовує і запису немає.</li>
 * </ul>
 * Приклад: {@code AUDIT action=SHIPMENT_DELETED user=admin method=ShipmentServiceImpl.deleteShipment(..) args=[7]}.
 * <p>
 * Лічильник і останній запис потрібні, щоб у тестах було видно, спрацював advice чи ні.
 */
@Slf4j
@Aspect
@Component
public class AuditAspect {

    static final String ANONYMOUS = "anonymous";

    private final AtomicInteger count = new AtomicInteger();
    private volatile String lastEntry;

    @AfterReturning("@annotation(auditable)")
    public void audit(JoinPoint joinPoint, Auditable auditable) {
        String entry = "action=" + auditable.value()
                + " user=" + currentUser()
                + " method=" + joinPoint.getSignature().toShortString()
                + " args=" + Arrays.toString(joinPoint.getArgs());
        lastEntry = entry;
        count.incrementAndGet();
        log.info("AUDIT {}", entry);
    }

    static String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return ANONYMOUS;
        }
        return CurrentUsernameArgumentResolver.extractUsername(auth);
    }

    public int getCount() {
        return count.get();
    }

    public String getLastEntry() {
        return lastEntry;
    }
}
