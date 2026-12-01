# Лабораторна робота №5 — Асинхронна обробка

Завдання: [`Lab_5_Async.pdf`](Lab_5_Async.pdf)

> **User Story:** Як розробник, я хочу, щоб повільні операції виконувалися в окремо налаштованому пулі потоків
> з обмеженими ресурсами, а збої та перевантаження оброблялися передбачувано.

## 1. Три повільні побічні ефекти

| # | Що | Де викликається | Тривалість | Як тепер |
|---|---|---|---|---|
| 1 | Лист водію (SMTP) про нове відправлення / зміну статусу | `ShipmentServiceImpl.createShipment`, `updateShipmentStatus` | ~1 с | **fire-and-forget**: `@Async void` |
| 2 | Сервіс маршрутів: відстань | `DeliveryQuoteService.quote` | ~0.8 с | `@Async CompletableFuture<Double>` |
| 3 | Сервіс тарифів: вартість | `DeliveryQuoteService.quote` | ~0.7 с | `@Async CompletableFuture<BigDecimal>` |

№2 і №3 незалежні: вони запускаються одночасно, а результати об'єднуються через `thenCombine` у
`GET /api/v1/shipments/{id}/quote`. Відповідь приходить за ~0.8 с замість 1.5 с.

Справжніх SMTP-сервера і сервісів маршрутів і тарифів у проєкті немає, тому затримка імітується через `Thread.sleep`.
Кожен сервіс отримує «мережевий виклик» як `Runnable`, тож тести можуть підставити замість сну засувку,
бар'єр або виняток.

| Файл | Призначення |
|---|---|
| [`config/AsyncConfig`](../shipment-service/src/main/java/org/example/logisticsservice/config/AsyncConfig.java) | `@EnableAsync`, пул `logisticsTaskExecutor`, обробник збоїв |
| [`async/LoggingAsyncUncaughtExceptionHandler`](../shipment-service/src/main/java/org/example/logisticsservice/async/LoggingAsyncUncaughtExceptionHandler.java) | фіксує збої `@Async void` |
| [`notification/ShipmentNotificationService`](../shipment-service/src/main/java/org/example/logisticsservice/notification/ShipmentNotificationService.java) | ефект №1 |
| [`integration/RouteEstimationClient`](../shipment-service/src/main/java/org/example/logisticsservice/integration/RouteEstimationClient.java), [`TariffClient`](../shipment-service/src/main/java/org/example/logisticsservice/integration/TariffClient.java) | ефекти №2, №3 |
| [`service/DeliveryQuoteService`](../shipment-service/src/main/java/org/example/logisticsservice/service/DeliveryQuoteService.java), [`dto/DeliveryQuoteDto`](../shipment-service/src/main/java/org/example/logisticsservice/dto/DeliveryQuoteDto.java) | об'єднання, тайм-аути, обробка збоїв |
| [`controller/GlobalExceptionHandler`](../shipment-service/src/main/java/org/example/logisticsservice/controller/GlobalExceptionHandler.java) | `TaskRejectedException` → 503 |

---

## 2. Теорія коротко

**Як працює `@Async`.** `@EnableAsync` обгортає бін у проксі. Виклик через проксі кладе задачу в пул і одразу
повертає `void` або `CompletableFuture`. Тому, як і в AOP, **самовиклик `this.method()` не асинхронний**.
Через це асинхронні методи винесено в окремі біни.

**Навіщо власний пул.** `SimpleAsyncTaskExecutor` створює новий потік на кожну задачу без обмежень.
Пул Spring Boot (`task-*`) спільний для всього застосунку. Власний пул дає явні ліміти й упізнавані імена потоків.

**Як `ThreadPoolTaskExecutor` приймає задачу:**

```
потоків < core (4)?        → новий потік
є місце в черзі (50)?      → у чергу
потоків < max (8)?         → ще один потік
інакше                     → AbortPolicy → TaskRejectedException
```

Одночасно в системі не більше 8 + 50 = 58 фонових задач.

| Політика переповнення | Чому так / чому ні |
|---|---|
| **`AbortPolicy`** ✅ | перевантаження видно, викликач відповідає 503 «спробуйте пізніше» |
| `CallerRunsPolicy` | «асинхронний» виклик мовчки стає синхронним у потоці Tomcat |
| `Discard*Policy` | задача зникає непомітно |

**Винятки.** У `CompletableFuture` помилка лишається у Future, і її обробляють через `exceptionally`/`handle`.
У `@Async void` повернути її нікому, тому вона йде в `AsyncUncaughtExceptionHandler`.

**Тайм-аути.** `orTimeout(t)` завершує Future з `TimeoutException`, а `get(t, unit)` обмежує блокуюче очікування.
`orTimeout` лише припиняє очікування: сам потік пулу продовжує роботу, доки виклик не завершиться.

---

## 3. Реалізація

### 3.1. Пул — `AsyncConfig`

```java
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {
    public static final String EXECUTOR = "logisticsTaskExecutor";

    @Bean(name = EXECUTOR)
    public ThreadPoolTaskExecutor logisticsTaskExecutor() {
        return createExecutor(4, 8, 50);   // core, max, queue
    }

    public static ThreadPoolTaskExecutor createExecutor(int core, int max, int queue) {
        // + setThreadNamePrefix("logistics-async-"), AbortPolicy, очікування задач при зупинці (10 с)
    }

    @Override public Executor getAsyncExecutor() { return logisticsTaskExecutor(); }
    @Override public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() { ... }
}
```

Усі методи позначені `@Async(AsyncConfig.EXECUTOR)`, тобто пул вказано явно. `getAsyncExecutor()` віддає той самий бін,
тож навіть `@Async` без кваліфікатора не потрапить у пул Spring Boot.

### 3.2. Fire-and-forget — лист водію

```java
@Async(AsyncConfig.EXECUTOR)
public void sendShipmentNotification(ShipmentResponseDto shipment) {
    smtpCall.run();                     // ~1 с
    log.info("Email sent to {} ...", recipient);
}
```

`ShipmentServiceImpl` викликає цей метод і одразу повертає відповідь клієнту. У методі навмисно немає `try/catch`:
збій має дійти до `LoggingAsyncUncaughtExceptionHandler`. Обробник пише ERROR зі stack trace, рахує збої
(`failureCount()`) і запам'ятовує останній (`lastFailure()`).

### 3.3. Результат потрібен — котирування

```java
// 1. запускаємо обидва виклики, жоден не чекає на інший
CompletableFuture<Double> routeFuture = routeClient.estimateDistanceKm(from, to);
CompletableFuture<BigDecimal> tariffFuture = tariffClient.calculateCost(weight, cargoType);

// 2. кожен обмежений у часі; збій або тайм-аут → null + попередження
CompletableFuture<Double> distance = routeFuture.orTimeout(2000, MILLISECONDS)
        .exceptionally(ex -> fallback("Route service", ex, warnings));
CompletableFuture<BigDecimal> cost = tariffFuture.orTimeout(2000, MILLISECONDS)
        .exceptionally(ex -> fallback("Tariff service", ex, warnings));

// 3. об'єднуємо
CompletableFuture<DeliveryQuoteDto> quote = distance.thenCombine(cost, (km, uah) -> ...);

// 4. єдине блокуюче очікування — з тайм-аутом
return quote.get(2000 + 500, MILLISECONDS);
```

Приклад відповіді:

```json
{ "shipmentId": 1, "trackingNumber": "TRK-KYV-1001", "distanceKm": 735.0, "transitHours": 12.3,
  "cost": 279.83, "complete": true, "warnings": [], "elapsedMs": 805 }
```

Якщо сервіс тарифів упав (наприклад, вантаж HAZARDOUS провайдер автоматично не рахує):

```json
{ "...": "...", "cost": null, "complete": false,
  "warnings": ["Tariff service unavailable: Tariff provider does not price HAZARDOUS cargo automatically"] }
```

### 3.4. Переповнення — явне рішення

Якщо пул повний, виклик `@Async`-методу кидає `TaskRejectedException`. `GlobalExceptionHandler` перетворює його на
**503 Service Unavailable** із заголовком `Retry-After: 5` і повідомленням
`Server is busy with background tasks, please try again later`. Помилки 500 немає.

---

## 4. Відповіді за сценаріями (AC)

Тести використовують **справжній** пул і справжні `@Async`-проксі в мінімальному Spring-контексті, без БД і Keycloak.
Підмінено лише «мережу»: замість `sleep` стоїть керований виклик (засувка, бар'єр або виняток), тому тести детерміновані.

| Сценарій | Як виконано | Тест |
|---|---|---|
| **1. Повільний метод не блокує викликача** | `createShipment` повертає результат, поки «SMTP» ще тримає засувку. Після відпускання лист завершується в потоці `logistics-async-*` | `FireAndForgetNotificationTest.createShipment_returnsBeforeSlowNotificationCompletes` |
| **2. Виконавець явний і обмежений** | core 4 / max 8 / queue 50 / префікс / `AbortPolicy`. `@Async` (і з кваліфікатором, і без) виконується в `logistics-async-*`, а не в `task-*` чи `SimpleAsyncTaskExecutor` | `AsyncExecutorConfigTest` |
| **3. Два виклики справді одночасні** | обидва виклики зустрічаються на `CyclicBarrier(2)`, який пропускає лише тоді, коли обидва виконуються одночасно. Перевіряються об'єднаний результат і два різні потоки пулу. Додатково: 2 × 500 мс займають 500–950 мс, а не ≥ 1000 | `DeliveryQuoteAsyncTest.routeAndTariff_runConcurrently_andAreCombined`, `totalTime_isCloseToSlowestCall_notToSum` |
| **4. Збій не валить викликача** | Future: `exceptionally` → часткове котирування з попередженням (падає один сервіс або обидва). `void`: збій SMTP не ламає `createShipment`, а обробник фіксує `ShipmentNotificationService.sendShipmentNotification in logistics-async-*: ...SMTP server unavailable` | `DeliveryQuoteAsyncTest.failingTariff_doesNotFailCaller`, `bothServicesFail_responseStillReturned`, `FireAndForgetNotificationTest.failingVoidAsync_isRecordedByUncaughtExceptionHandler` |
| **5. Очікування обмежене в часі** | сервіс маршрутів «завис» на 10 с, а викликач повертається приблизно через 1 с із попередженням `Route service did not respond within 1000 ms` | `DeliveryQuoteAsyncTest.hangingRouteService_waitIsBoundedByTimeout` |
| **6. Переповнення обробляється цілеспрямовано** | пул 1 потік + черга 1: третя задача → `TaskRejectedException`. Ендпоінт котирування відповідає **503** + `Retry-After`, а не 500 | `ExecutorSaturationTest` |

Інтеграційний `LogisticsServiceApplicationIT.testDeliveryQuoteRunsCallsInParallel` перевіряє в повному Spring Boot,
що котирування з реальними затримками 800 + 700 мс приходить швидше ніж за 1400 мс.

```bash
./mvnw clean test   # unit-тести
./mvnw verify       # + інтеграційні (потрібен docker compose)
```

> **Windows і кирилиця в імені користувача.** Якщо `verify` падає з `Unable to establish loopback connection`,
> запускайте так: `./mvnw verify "-DargLine=-Djdk.net.unixdomain.tmpdir=C:\Temp"`.

---

## 5. Контрольні питання

**`@Async void` проти `@Async CompletableFuture<T>`?**
`void` — «запустив і забув»: викликач не бачить ні результату, ні помилки, тому помилку ловить
`AsyncUncaughtExceptionHandler`. `CompletableFuture` повертає і результат, і помилку, дозволяє комбінувати виклики
(`thenCombine`, `allOf`) і обмежувати очікування.

**Чому `this.asyncMethod()` виконується синхронно?**
`@Async` працює через проксі. Самовиклик іде повз проксі, як і з аспектами в ЛР4.

**Чому не пул за замовчуванням?**
`SimpleAsyncTaskExecutor` створює потоки без обмежень і під навантаженням вичерпає пам'ять. Пул Boot спільний для
всього застосунку. Власний пул дає явні ліміти, ізоляцію і впізнавані імена потоків.

**Порядок core → черга → max?**
Спершу потоки до `core`, потім черга, і лише коли черга повна, пул росте до `max`. З необмеженою чергою
`max` ніколи не спрацьовує.

**Чому `AbortPolicy`, а не `CallerRunsPolicy`?**
`CallerRunsPolicy` під навантаженням виконує задачу в потоці Tomcat, і перевантаження ніде не видно.
`AbortPolicy` робить його явним: клієнт отримує 503 і знає, коли повторити.

**Чи зупиняє `orTimeout` завислу задачу?**
Ні, лише припиняє очікування. Потік пулу працює далі, тому справжні HTTP-клієнти мають мати ще й мережеві тайм-аути.

**Що з `SecurityContext` і MDC в `@Async`?**
Вони зберігаються в `ThreadLocal` потоку запиту і в потік пулу не переходять. За потреби їх передають через
`TaskDecorator`. Наші асинхронні методи отримують усе потрібне аргументами.
