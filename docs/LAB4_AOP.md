# Лабораторна робота №4 — AOP (Aspect Oriented Programming)

Завдання: [`Lab_4_AOP.pdf`](Lab_4_AOP.pdf) · Код: [`aop/`](../shipment-service/src/main/java/org/example/logisticsservice/aop)

## 1. Що зроблено

3 власні анотації та 3 аспекти з різними типами advice, застосовані до `ShipmentServiceImpl`:

| Анотація | Advice | Що робить | Де застосована |
|---|---|---|---|
| `@RetryOnTransientFailure` | `@Around` | якщо БД відхилила запит через паралельний доступ (deadlock, таймаут блокування), повторює метод до 3 разів | `updateShipment`, `updateShipmentStatus` |
| `@Auditable("...")` | `@AfterReturning` | журнал аудиту: **хто** (логін користувача), **що** (дія) і **над чим** (метод, аргументи); пише лише успішні дії | create / update / updateStatus / delete |
| `@TranslateUniqueViolation` | `@AfterThrowing` | замінює `DataIntegrityViolationException` (дубль трек-номера) на `DuplicateTrackingNumberException`, тобто 409 замість 500 | `createShipment` |

Для self-invocation є окремий клас `aop/demo/SelfInvocationDemoService`.

## 2. Теорія

### Навіщо AOP
Деякий код потрібен у багатьох методах, але не є їхньою бізнес-логікою: транзакції, безпека, аудит,
повтори, логування. Це **наскрізна функціональність** (cross-cutting concerns). Без AOP її копіюють у кожен
метод. AOP виносить її в окремий клас (**аспект**), а місце застосування позначається анотацією:

```java
@Auditable("SHIPMENT_STATUS_CHANGED")
@RetryOnTransientFailure
public ShipmentResponseDto updateShipmentStatus(Long id, UpdateStatusDto dto) { ... лише бізнес-логіка ... }
```

### Основні терміни
- **Aspect** — клас з `@Aspect`, який містить наскрізну логіку.
- **Join point** — місце, куди можна вбудувати аспект. У Spring AOP це завжди виклик методу біна.
- **Pointcut** — вираз, що вибирає join point-и. Тут скрізь `@annotation(...)`: методи з нашою анотацією.
- **Advice** — код аспекту і момент, коли він виконується.
- **Proxy** — обгортка, яку Spring створює навколо біна. Саме проксі запускає advice.

### Типи advice
| Advice | Коли виконується | Що може |
|---|---|---|
| `@Before` | до методу | кинути виняток і не пустити в метод |
| `@AfterReturning` | після успішного завершення | прочитати результат |
| `@AfterThrowing` | якщо метод кинув виняток | замінити виняток іншим |
| `@After` | завжди (як `finally`) | прибрати ресурси |
| `@Around` | замість методу | сам вирішує, чи викликати `proceed()` і скільки разів; може змінити результат |

### Чим аудит відрізняється від логування
Звичайне логування описує, що робить програма: технічні подробиці для розробника, на будь-якому кроці.
Аудит — це бізнес-журнал **«хто, що і над чим зробив»**. Тому `AuditAspect`:
- записує **автора** дії: логін із Spring Security, для JWT від Keycloak це `preferred_username`;
- записує **лише успішні** дії: `@AfterReturning` не спрацьовує, якщо метод кинув виняток (403, 404, 409), тож
  спроба, яка не вдалася, не виглядає в журналі як виконана дія.

### Навіщо `@Retention(RUNTIME)` і `@Target(METHOD)`
Spring шукає анотацію через reflection **під час роботи програми**. Без `RUNTIME` анотація зникає після
компіляції, і аспект мовчки не спрацює. `@Target(METHOD)` дозволяє ставити анотацію лише на метод,
бо `@annotation(...)` перевіряє саме анотації методу.

### Як працює Spring AOP
Spring реєструє в контексті не сам об'єкт, а **проксі** (для класів без інтерфейсу це CGLIB-підклас).
Інші біни отримують проксі. Виклик іде так: `controller → проксі (advice) → справжній метод`.

`@Order(0)` на retry-аспекті ставить його **зовні** `@Transactional`, тому кожна повторна спроба
виконується в новій транзакції.

### Проблема self-invocation
```
ззовні:      test ──► ПРОКСІ (advice ✅) ──► target.ping()
this.ping(): test ──► ПРОКСІ ──► target.pingViaThis() ──► this.ping()   (advice ❌, this — не проксі)
```
Advice живе в проксі. Якщо метод викликає інший метод свого класу через `this`, виклик іде повз проксі,
і аспект не спрацьовує. Помилки при цьому немає. З тієї ж причини не працюють `@Transactional`, `@Async`
і `@Cacheable` при виклику з того самого класу.
Як обійти: винести метод в інший бін, інжектити самого себе (`@Lazy`) або використати `AopContext.currentProxy()`.

## 3. Відповіді за сценаріями (AC)

**Обов'язкова частина 1: аспект з pointcut, дію якого можна відстежити.** ✅
Retry пише в лог `RETRY ... retrying` і реально повторює метод. Audit пише `AUDIT action=... user=... method=... args=...`: хто що зробив. Translate
кидає інший виняток (500 → 409).

**Обов'язкова частина 2: демонстрація self-invocation.** ✅ `SelfInvocationDemoService`: `ping()` ззовні
аудитується, а `pingViaThis()` → `this.ping()` — ні.

**Сценарій 1: анотація пов'язана з аспектом.** ✅ Усі 3 анотації мають `@Retention(RUNTIME)` і
`@Target(METHOD)`, а pointcut-и — `@annotation(retry)`, `@annotation(auditable)`,
`@annotation(org.example...TranslateUniqueViolation)`.
Тест: `AspectProxyTest.annotation_isRuntimeAndMethodLevel`.

**Сценарій 2: поведінка аспекту помітна.** ✅ Лог з прогону тестів:
```
INFO  AuditAspect -- AUDIT action=SHIPMENT_DELETED user=admin method=ShipmentServiceImpl.deleteShipment(..) args=[7]
INFO  AuditAspect -- AUDIT action=DEMO_PING user=anonymous method=SelfInvocationDemoService.ping(..) args=[test]
WARN  RetryOnTransientFailureAspect -- RETRY ...: attempt 1 failed (CannotAcquireLockException), retrying
ERROR RetryOnTransientFailureAspect -- RETRY ...: giving up after 3 attempts
WARN  UniqueViolationTranslationAspect -- UNIQUE VIOLATION translated to 409: duplicate key value
```

**Сценарій 3: зовнішній виклик активує аспект.** ✅ Тест `AspectProxyTest.externalCall_triggersAdvice`
отримує бін через `@Autowired` (тобто проксі) і викликає `ping()`: лічильник аудиту +1. У застосунку
`ShipmentRestController` так само викликає `ShipmentServiceImpl` через проксі.

**Сценарій 4: self-invocation НЕ активує аспект.** ✅ Тест `AspectProxyTest.selfInvocation_doesNotTriggerAdvice`:
`pingViaThis()` повертає `"pong to self"` без помилок, але лічильник аудиту не змінився.
Так задумано: `this` вказує на сам об'єкт, а не на проксі.

**Сценарій 5: unit-тест advice з mock `ProceedingJoinPoint`, без Spring.** ✅
`RetryOnTransientFailureAspectTest` (`@ExtendWith(MockitoExtension.class)`, `@Mock ProceedingJoinPoint`)
перевіряє логіку рішень:

| Тест | Ситуація | Скільки разів `proceed()` |
|---|---|---|
| `retry_whenSuccess_proceedsOnce` | успіх | 1 |
| `retry_whenTransientThenSuccess_retries` | deadlock, потім успіх | 2 |
| `retry_whenAlwaysTransient_givesUpAfterMaxAttempts` | deadlock щоразу | 3, потім виняток |
| `retry_whenNotTransient_doesNotRetry` | 404 | 1, без повторів |

Також є `AuditAspectTest` (mock `JoinPoint`: автор дії з логіна, з JWT `preferred_username`, `anonymous` без входу) і `UniqueViolationTranslationAspectTest`, обидва без Spring.

## 4. Запуск

```bash
./mvnw clean test
```
Усі тести проходять (`BUILD SUCCESS`). Тести ЛР4 лежать у `src/test/java/.../aop/`.

## 5. Перевірка в Postman

Колекція: [`lab4-aop.postman_collection.json`](../lab4-aop.postman_collection.json) (Import → файл).
Потрібні запущені `docker compose up -d` і застосунок. Результат видно у вкладці Test Results у Postman
і в консолі застосунку (рядки `AUDIT` / `UNIQUE VIOLATION`).

| Папка | Що перевіряє |
|---|---|
| 1. Токени | отримує токени ADMIN / DISPATCHER / VIEWER у змінні колекції |
| 2. `@Auditable` | create / patch / put / delete дають `AUDIT action=... user=...`; 404 і 403 аудиту **не** дають |
| 3. `@TranslateUniqueViolation` | 10 одночасних POST з однаковим трек-номером: один 201, решта 409, жодного 500 |

`@RetryOnTransientFailure` і self-invocation через Postman не відтворити, їх перевіряють тести
`RetryOnTransientFailureAspectTest` і `AspectProxyTest`.
