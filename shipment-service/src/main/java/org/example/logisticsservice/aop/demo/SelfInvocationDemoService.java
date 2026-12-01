package org.example.logisticsservice.aop.demo;

import org.example.logisticsservice.aop.Auditable;
import org.springframework.stereotype.Service;

/**
 * ЛР4: НАВМИСНА демонстрація проблеми self-invocation (це не баг для виправлення).
 * <ul>
 *   <li>{@code demoService.ping()} з іншого біна або тесту → виклик іде через проксі → аудит спрацьовує;</li>
 *   <li>{@code pingViaThis()} → {@code this.ping()} іде напряму по об'єкту, повз проксі → аудит НЕ спрацьовує,
 *       і жодної помилки при цьому немає.</li>
 * </ul>
 */
@Service
public class SelfInvocationDemoService {

    @Auditable("DEMO_PING")
    public String ping(String caller) {
        return "pong to " + caller;
    }

    public String pingViaThis(String caller) {
        return this.ping(caller); // повз проксі: @Auditable тут ігнорується
    }
}
