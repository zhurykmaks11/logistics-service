# Logistics Service

REST-сервіс складського обліку вантажів (відправлень) з автентифікацією через Keycloak.
Навчальний проєкт з дисципліни «Паралельне програмування»:

- **ЛР1** — Spring Security: вхід через OIDC для веб-інтерфейсу, JWT для REST API, рольовий доступ;
- **ЛР2** — Unit-тестування бізнес-логіки ([звіт нижче](#лабораторна-робота-2--unit-тестування));
- **ЛР3** — Власні анотації ([звіт нижче](#лабораторна-робота-3--анотації));
- **ЛР4** — AOP: власні анотації + аспекти ([теорія і звіт](docs/LAB4_AOP.md));
- **ЛР5** — Асинхронна обробка: власний пул потоків, `@Async`, `CompletableFuture` ([теорія і звіт](docs/LAB5_ASYNC.md));
- **ЛР6** — Quartz Scheduler: задачі за розкладом у JDBC job store, схема через Liquibase ([звіт](docs/LAB6_QUARTZ.md));
- **ЛР7** — Multi-module Maven: `common` + `shipment-service` (:8080) + `pricing-service` (:8081) ([звіт](docs/LAB7_MICROSERVICES.md)).

## Зміст

- [Стек](#стек)
- [Структура проєкту](#структура-проєкту)
- [Доменна модель](#доменна-модель)
- [REST API та ролі](#rest-api-та-ролі)
- [Запуск](#запуск)
- [Тести](#тести)
- [Лабораторна робота №2 — Unit-тестування](#лабораторна-робота-2--unit-тестування)

## Стек

| Шар | Технології |
|---|---|
| Мова / збірка | Java 25, Maven (wrapper `mvnw`) |
| Фреймворк | Spring Boot 4.1.1 (Web MVC, Data JPA, Validation, Security) |
| Безпека | Spring Security OAuth2 Client (OIDC login), OAuth2 Resource Server (JWT), Keycloak 24 |
| БД | PostgreSQL 16, міграції Liquibase |
| Маппінг / boilerplate | MapStruct 1.6.3, Lombok |
| Тести | JUnit 5, Mockito, AssertJ, Spring Security Test, JaCoCo 0.8.14 |
| Інфраструктура | Docker Compose (PostgreSQL + Keycloak з імпортом realm) |

## Структура проєкту

З ЛР7 проєкт багатомодульний:

```
pom.xml               logistics-parent (packaging=pom): <modules>, спільні залежності і плагіни
common/               спільні DTO: CargoType, DistanceEstimateDto, TariffDto, ErrorDto
pricing-service/      :8081 — PricingServiceApplication, PricingController, PricingCalculator, Dockerfile
shipment-service/     :8080 — код ЛР1–ЛР6 (нижче), Dockerfile
```

Структура `shipment-service/`:

```
src/main/java/org/example/logisticsservice/
├── aop/           ЛР4: @RetryOnTransientFailure, @Auditable, @TranslateUniqueViolation + аспекти,
│                  demo/SelfInvocationDemoService
├── async/         ЛР5: LoggingAsyncUncaughtExceptionHandler (збої @Async void)
├── config/        SecurityConfig (два SecurityFilterChain: /api/** — JWT, /** — OIDC login),
│                  KeycloakRoleConverter (realm_access.roles → ROLE_*),
│                  ЛР5: AsyncConfig (пул logisticsTaskExecutor)
├── controller/    ShipmentRestController, AdminRestController, AuthController,
│                  LogoutController, GlobalExceptionHandler
├── integration/   ЛР5: RouteEstimationClient, TariffClient — @Async-клієнти зовнішніх сервісів;
│                  ЛР7: PricingApi + PricingHttpClient (HTTP до pricing-service)
├── notification/  ЛР5: ShipmentNotificationService (@Async void — лист водію)
├── scheduling/    ЛР6: QuartzJobsConfig (усі JobDetail + Trigger), StaleShipmentCleanupJob,
│                  DailyShipmentReportJob, JobParameters
├── domain/        Shipment (JPA-сутність), ShipmentStatus, ShipmentDailyReport (ЛР6); CargoType — у common
├── dto/           CreateShipmentDto, UpdateShipmentDto, UpdateStatusDto, ShipmentResponseDto
├── exception/     ShipmentNotFoundException, DuplicateTrackingNumberException
├── mapper/        ShipmentMapper (MapStruct)
├── repository/    ShipmentRepository, ShipmentDailyReportRepository (Spring Data JPA)
└── service/       ShipmentService (+ @PreAuthorize), impl/ShipmentServiceImpl — бізнес-логіка,
                   DeliveryQuoteService (ЛР5: маршрут + тариф паралельно, thenCombine),
                   ShipmentMaintenanceService, ShipmentReportService (ЛР6: логіка jobs)
src/main/resources/
├── application.yml
├── db/changelog/  Liquibase: таблиця shipments + початкові дані, QRTZ_* (ЛР6), shipment_daily_reports (ЛР6)
└── static/        index.html — веб-інтерфейс
keycloak/realm-export.json            realm logistics-realm (ролі, клієнт, тестові користувачі)
docker-compose.yml                    PostgreSQL + Keycloak
requests.http, *.postman_collection   готові запити до API
docs/                                 завдання лабораторних і докази AC4
```

## Доменна модель

**Shipment** (таблиця `shipments`):

| Поле | Тип | Обмеження |
|---|---|---|
| `id` | Long | PK, автоінкремент |
| `trackingNumber` | String | обов'язкове, унікальне, 3–64 символи |
| `senderLocation`, `destination` | String | обов'язкові |
| `weight` | Double | обов'язкове, > 0 |
| `cargoType` | `STANDARD` / `FRAGILE` / `PERISHABLE` / `HAZARDOUS` | обов'язкове |
| `status` | `CREATED` / `IN_TRANSIT` / `DELIVERED` / `CANCELLED` | при створенні завжди `CREATED` |
| `assignedDriver` | String | необов'язкове |
| `createdAt`, `updatedAt` | Instant | заповнюються автоматично (`@PrePersist` / `@PreUpdate`) |

## REST API та ролі

Ролі беруться з Keycloak (`realm_access.roles`) і перетворюються на `ROLE_ADMIN`, `ROLE_DISPATCHER`, `ROLE_VIEWER`.

| Метод | Шлях | Опис | VIEWER | DISPATCHER | ADMIN |
|---|---|---|:-:|:-:|:-:|
| GET | `/api/v1/shipments` | усі відправлення | ✅ | ✅ | ✅ |
| GET | `/api/v1/shipments/{id}` | за id | ✅ | ✅ | ✅ |
| GET | `/api/v1/shipments/tracking/{trackingNumber}` | за трек-номером | ✅ | ✅ | ✅ |
| GET | `/api/v1/shipments/{id}/quote` | котирування доставки: маршрут + тариф паралельно (ЛР5) | ✅ | ✅ | ✅ |
| POST | `/api/v1/shipments` | створити → `201 Created` | ❌ | ✅ | ✅ |
| PUT | `/api/v1/shipments/{id}` | оновити | ❌ | ✅ | ✅ |
| PATCH | `/api/v1/shipments/{id}/status` | змінити статус | ❌ | ✅ | ✅ |
| DELETE | `/api/v1/shipments/{id}` | видалити → `204 No Content` | ❌ | ❌ | ✅ |
| GET | `/api/v1/admin/stats` | статистика за статусами | ❌ | ❌ | ✅ |
| GET | `/api/v1/auth/me` | поточний користувач і ролі | ✅ | ✅ | ✅ |

- Доступ до `/api/v1/shipments/**` обмежується на рівні методів сервісу (`@PreAuthorize` у `ShipmentService`).
- `/api/v1/admin/**` закрито на рівні `SecurityFilterChain`: запит без ролі ADMIN отримує 403 ще до контролера.

**Відповіді з помилками** (`GlobalExceptionHandler`) мають тіло `{timestamp, status, error, message}`:

| Ситуація | Статус |
|---|---|
| Невалідне тіло запиту (додається мапа `errors: {поле: повідомлення}`) | 400 |
| Недостатньо прав | 403 |
| Відправлення не знайдено | 404 |
| Трек-номер уже існує | 409 |
| Пул фонових задач переповнений, «спробуйте пізніше» (+ заголовок `Retry-After`, ЛР5) | 503 |
| Інша помилка | 500 |

## Запуск

Потрібні JDK 25 і Docker.

**1. Інфраструктура**

```bash
docker compose up -d
```

| Сервіс | Адреса | Доступ |
|---|---|---|
| PostgreSQL | `localhost:5432`, БД `logistics_db` | `postgres` / `postgres` |
| Keycloak | http://localhost:8484 (адмінка) | `admin` / `admin` |

Realm `logistics-realm` імпортується автоматично. Тестові користувачі:

| Користувач | Пароль | Роль |
|---|---|---|
| `admin` | `admin123` | ADMIN |
| `dispatcher` | `dispatcher123` | DISPATCHER |
| `viewer` | `viewer123` | VIEWER |

**2. Застосунок**

```bash
./mvnw install -DskipTests                    # один раз: зібрати common
./mvnw -pl pricing-service spring-boot:run    # :8081, котирування (ЛР5/ЛР7)
./mvnw -pl shipment-service spring-boot:run   # :8080
```

Liquibase при старті створить таблицю і додасть початкові дані.

**3. Використання**

- **Веб-інтерфейс:** відкрити http://localhost:8080. Буде редірект на сторінку входу Keycloak, після неї відкриється таблиця вантажів. Вийти можна через `/logout`.
- **REST API з JWT:** отримати токен і передати його в заголовку `Authorization: Bearer ...`:

```bash
TOKEN=$(curl -s -X POST http://localhost:8484/realms/logistics-realm/protocol/openid-connect/token \
  -d grant_type=password -d client_id=logistics-client -d client_secret=logistics-secret-123 \
  -d username=dispatcher -d password=dispatcher123 | jq -r .access_token)

curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/shipments
```

Готові сценарії для всіх ролей є в `requests.http` (IntelliJ HTTP Client) і `logistics-service.postman_collection.json`.

## Тести

```bash
# unit-тести + звіт покриття JaCoCo (Docker не потрібен)
./mvnw clean test

# + інтеграційний тест LogisticsServiceApplicationIT (потрібен запущений docker compose)
./mvnw verify

# звіт покриття (окремо для кожного модуля)
shipment-service/target/site/jacoco/index.html
```

| Вид | Де | Що потрібно |
|---|---|---|
| Unit (65 тестів, ЛР2) | `*Test.java`, запускає `maven-surefire-plugin` | нічого, все на моках |
| Інтеграційний (ЛР1) | `LogisticsServiceApplicationIT`, запускає `maven-failsafe-plugin` | PostgreSQL + Keycloak |

> JaCoCo дописує дані в `target/jacoco.exec`. Щоб отримати чисті цифри, запускайте з `clean`.

---

## Лабораторна робота №2 — Unit-тестування

Завдання: [`docs/Lab_2_Unit_Testing.pdf`](docs/Lab_2_Unit_Testing.pdf)

> **User Story:** Як розробник, я хочу бути впевненим, що бізнес-логіка, яка вже є в цій кодовій базі,
> дійсно поводиться так, як я задумував її реалізацію.
>
> **Мета:** покрити існуючий код Unit-тестами на 60%.

### 1. Об'єкт тестування

Основний клас бізнес-логіки — `ShipmentServiceImpl`. Його залежності — `ShipmentRepository` і `ShipmentMapper`;
у тестах вони підміняються через `@Mock`, а сам сервіс створюється через `@InjectMocks`.

Щоб досягти 60% покриття всього проєкту, додатково покрито маппер, контролери, обробник винятків,
конвертер ролей Keycloak і JPA-колбеки сутності.

Інструменти: JUnit 5, Mockito (`MockitoExtension`, `@Mock`, `@InjectMocks`, `ArgumentCaptor`), AssertJ,
mock-об'єкти сервлетів зі `spring-test` (`MockHttpServletRequest` / `Response` / `Session`), JaCoCo.

### 2. Результати

```
[INFO] Tests run: 65, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| Тестовий клас | Клас, що тестується | Тестів |
|---|---|---|
| `service/impl/ShipmentServiceImplTest` | `ShipmentServiceImpl` | 20 (14 + 2 параметризовані ×3) |
| `controller/ShipmentRestControllerTest` | `ShipmentRestController` | 10 |
| `mapper/ShipmentMapperImplTest` | `ShipmentMapperImpl` (згенерований MapStruct) | 8 |
| `controller/AuthControllerTest` | `AuthController` | 8 |
| `controller/GlobalExceptionHandlerTest` | `GlobalExceptionHandler` | 6 |
| `config/KeycloakRoleConverterTest` | `KeycloakRoleConverter` | 6 |
| `domain/ShipmentTest` | `Shipment` (`@PrePersist` / `@PreUpdate`) | 3 |
| `controller/AdminRestControllerTest` | `AdminRestController` | 2 |
| `controller/LogoutControllerTest` | `LogoutController` | 2 |
| **Разом** | | **65** |

#### Тести бізнес-логіки `ShipmentServiceImpl`

| Публічний метод | Позитивний сценарій (AC1) | Негативний / граничний сценарій (AC2) |
|---|---|---|
| `getAllShipments` | `getAllShipments_whenShipmentsExist_returnsDtoList` | `getAllShipments_whenNoShipments_returnsEmptyList` |
| `getShipmentById` | `getShipmentById_whenShipmentExists_returnsDto` | `getShipmentById_whenNotFound_throwsShipmentNotFoundException` |
| `getShipmentByTrackingNumber` | `getShipmentByTrackingNumber_whenExists_returnsDto`, `..._parameterized_findsShipment` (×3) | `getShipmentByTrackingNumber_whenNotFound_throwsShipmentNotFoundException` |
| `createShipment` | `createShipment_whenValidDto_savesEntityAndReturnsDto` | `createShipment_whenDuplicateTrackingNumber_throwsAndDoesNotSave` |
| `updateShipment` | `updateShipment_whenExists_updatesAndReturnsDto` | `updateShipment_whenNotFound_throwsAndDoesNotSave` |
| `updateShipmentStatus` | `updateShipmentStatus_whenExists_changesStatusAndSaves`, `..._parameterized_updatesToVariousStatuses` (×3) | `updateShipmentStatus_whenNotFound_throwsAndDoesNotSave` |
| `deleteShipment` | `deleteShipment_whenExists_deletesById` | `deleteShipment_whenNotFound_throwsAndDoesNotDelete` |

#### Що перевіряють решта тестів

- **`ShipmentMapperImplTest`**: `toDto` копіює всі поля; `toDtoList` зберігає порядок; `toEntity` ставить статус `CREATED` і не заповнює `id` та дати; `updateEntityFromDto` не змінює `id`, `trackingNumber` і `createdAt`; кожен метод отримує `null` на вході.
- **`GlobalExceptionHandlerTest`**: статус і тіло відповіді для 403 / 404 / 409 / 400 (мапа помилок, у тому числі порожня) / 500.
- **`KeycloakRoleConverterTest`**: ролі стають `ROLE_<UPPER>`, `default-roles-*` відфільтровуються; якщо немає `realm_access` чи `roles` або вони порожні, результат порожній.
- **`ShipmentRestControllerTest`**: статуси 200 / 201 / 204; сервіс викликається з правильними аргументами (`verify`); винятки сервісу передаються далі.
- **`AuthControllerTest`**: анонімний користувач; JWT з `preferred_username` і без нього; OIDC з email, повним ім'ям і access token; клієнта не знайдено; сервіс кидає виняток; бін сервісу відсутній; невідомий тип автентифікації.
- **`AdminRestControllerTest`**: підрахунок за статусами; порожня база дає нулі.
- **`LogoutControllerTest`**: сесія інвалідується, `SecurityContext` очищується, редірект на вихід із Keycloak; без сесії нова не створюється.
- **`ShipmentTest`**: `prePersist` заповнює дати і статус за замовчуванням, не перезаписуючи задані значення; `preUpdate` оновлює лише `updatedAt`.

#### Покриття (JaCoCo, `./mvnw clean test`)

| Метрика | До | Після |
|---|---|---|
| Instructions | 19.3% (258/1334) | **74.7%** (997/1334) |
| Lines | 17.5% (50/285) | **75.8%** (216/285) |
| Branches | 4.9% (4/82) | **61.0%** (50/82) |
| Methods | — | **70.8%** (46/65) |

| Клас | Instructions | Branches |
|---|---|---|
| `ShipmentServiceImpl` | 100% | 100% |
| `ShipmentMapperImpl`, `Shipment`, `GlobalExceptionHandler`, `KeycloakRoleConverter`, `ShipmentRestController`, `AdminRestController`, `LogoutController`, винятки, enum-и | 100% | 100% |
| `AuthController` | 100% | 89% (16/18) |
| `SecurityConfig`, `LogisticsServiceApplication` | 0% | 0% |

`SecurityConfig` і `main` без Spring-контексту не тестуються, їх перевіряє інтеграційний тест з ЛР1.

### 3. Відповідність критеріям прийняття

| AC | Вимога | Статус | Як виконано |
|---|---|---|---|
| **AC1** | Тест на звичайні вхідні дані з реальним assertion | ✅ | Кожен позитивний тест перевіряє повернутий результат або стан (`isEqualTo`, `containsEntry`, `containsExactly`...). |
| **AC2** | Окремий тест на невалідні дані / відмову | ✅ | У сервісі перевіряються тип винятку **і** точний текст (`hasMessage`); в інших класах — `null`, порожні дані, відсутні claims, виняток від залежності. |
| **AC3** | Залежності через `@Mock` / `@InjectMocks`, без Spring-контексту | ✅ | `@ExtendWith(MockitoExtension.class)`; жодного `@SpringBootTest` / `@WebMvcTest` / `@MockBean`. |
| **AC4** | Зламати логіку → тест падає → доказ → повернути | ✅ | 4 мутації, кожну впіймали тести; після відновлення 20/20. Див. [розділ 4](#4-ac4--мутаційна-перевірка). |
| **AC5** | Без БД, мережі, ФС, `Thread.sleep`, недетермінованого часу; незалежність від порядку | ✅ | In-memory фікстури з фіксованим `Instant.EPOCH`; mock-и сервлетів; `SecurityContextHolder` очищається в `@AfterEach`. |
| **AC6** | Ім'я `method_scenario_result` + Arrange-Act-Assert | ✅ | Усі імена в цьому форматі; тіло розмічене `// Arrange / // Act / // Assert` (або `// Act + Assert`). |
| **AC7** | Побічні ефекти через `verify()` / `ArgumentCaptor` | ✅ | `ArgumentCaptor` для `save()`; `verify` для `updateEntityFromDto`, `save`, `deleteById`; `verify(..., never())` у негативних сценаріях. |
| **AC8** | AC1 і AC2 для **кожного** публічного методу класу | ✅ | 7/7 методів `ShipmentServiceImpl` мають і позитивний, і негативний тест. |
| **Опис** | Покриття ≥ 60% | ✅ | **74.7%** інструкцій / **75.8%** рядків. |

### 4. AC4 — мутаційна перевірка

У `ShipmentServiceImpl` по черзі вносилась одна навмисна помилка, запускався `ShipmentServiceImplTest`,
вивід зберігався, після чого код повертався до оригіналу (перевірено через `git status`: файл чистий).

| # | Мутація | Тести, що впали | Причина |
|---|---|---|---|
| 1 | `createShipment`: `if (existsByTrackingNumber(...))` → `if (!existsByTrackingNumber(...))` | `createShipment_whenValidDto_...`, `createShipment_whenDuplicateTrackingNumber_...` | валідне відправлення відхиляється як дублікат, а дублікат не дає винятку |
| 2 | `updateShipmentStatus`: закоментовано `shipment.setStatus(dto.getStatus())` | `updateShipmentStatus_whenExists_...` + 3 параметризовані | `expected: DELIVERED but was: CREATED` |
| 3 | `deleteShipment`: `if (!existsById(id))` → `if (existsById(id))` | обидва `deleteShipment_*` | наявне «не знайдено», для відсутнього немає винятку |
| 4 | `updateShipment`: закоментовано `shipmentMapper.updateEntityFromDto(dto, shipment)` | `updateShipment_whenExists_updatesAndReturnsDto` | `Wanted but not invoked` |

Докази лежать у [`docs/ac4/`](docs/ac4): повний звіт surefire з `git diff` для кожної мутації (`.txt`) і його зображення (`.png`).
Зображення згенеровані з цих реальних логів прогону.

**Мутація 1 — інвертована перевірка дубліката**

![mutation 1](docs/ac4/mutation-1-createShipment-inverted-duplicate-check.png)

**Мутація 2 — статус не змінюється**

![mutation 2](docs/ac4/mutation-2-updateShipmentStatus-status-not-set.png)

**Мутація 3 — інвертована перевірка існування при видаленні**

![mutation 3](docs/ac4/mutation-3-deleteShipment-inverted-exists-check.png)

**Мутація 4 — DTO не застосовується при оновленні**

![mutation 4](docs/ac4/mutation-4-updateShipment-dto-not-applied.png)

**Після відновлення коду — усі тести проходять**

![restored](docs/ac4/restored-all-green.png)

### 5. Примітки

- Інтеграційний тест з ЛР1 перейменовано в `LogisticsServiceApplicationIT` і винесено під `maven-failsafe-plugin`, щоб `./mvnw test` не вимагав Docker.
- `src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker` = `mock-maker-subclass` обходить проблему з кириличним шляхом до `.m2` (byte-buddy-agent не відкривається при self-attach). Тести працюють, попередження в лозі можна ігнорувати.

---

## Лабораторна робота №3 — Анотації

> **User Story:** Як розробник, що розширює цю кодову базу, я хочу мати невеликий набір кастомних анотацій,
> щоб зрозуміти весь спектр того, що власні анотації можуть робити у Spring Boot застосунку.

Усі анотації лежать у пакеті `org.example.logisticsservice.annotation`. Кожна — свій механізм:

| Тип | Анотація | Механізм | Де застосована |
|---|---|---|---|
| 1. Bean Validation constraint | `@ValidCargoWeight` + `CargoWeightValidator` | `@Constraint(validatedBy = ...)`, Hibernate Validator сам створює валідатор | `CreateShipmentDto`, `UpdateShipmentDto` (рівень класу) |
| 2. Композитна (мета-)анотація | `@PostCreated` | `@RequestMapping(method = POST)` + `@ResponseStatus(CREATED)` + `@AliasFor` | `ShipmentRestController#createShipment` |
| 3. Резолвер аргументів MVC | `@CurrentUsername` + `CurrentUsernameArgumentResolver` | `HandlerMethodArgumentResolver`, зареєстрований у `config/WebMvcConfig` | `GET /api/v1/shipments/my` |

### Тип 1 — `@ValidCargoWeight`

Бізнес-правило: вага не може перевищувати ліміт для типу вантажу.

| `CargoType` | Макс. вага |
|---|---|
| `STANDARD` | 20 000 кг |
| `PERISHABLE` | 5 000 кг |
| `HAZARDOUS` | 1 000 кг |
| `FRAGILE` | 500 кг |

Правило залежить від двох полів одразу, тому це **class-level** constraint. Обидва DTO реалізують інтерфейс
`CargoDetails` (`getCargoType()`, `getWeight()`), тож один валідатор обслуговує обидва.
Повідомлення формується динамічно і прив'язується до поля `weight`:

```
POST /api/v1/shipments  {"cargoType":"FRAGILE","weight":750.0, ...}
→ 400 {"errors":{"weight":"Cargo type FRAGILE allows at most 500.0 kg, but got 750.0 kg"}, ...}
```

### Тип 2 — `@PostCreated`

```java
@PostCreated                       // == @PostMapping + @ResponseStatus(HttpStatus.CREATED)
public ShipmentResponseDto createShipment(@Valid @RequestBody CreateShipmentDto dto) { ... }
```

`@PostMapping` не можна поставити на анотацію (`@Target(METHOD)`), тому `@PostCreated` позначена
`@RequestMapping(method = POST)` — так само, як зроблено сам `@PostMapping`. `@AliasFor` передає `value` → `RequestMapping.path`.

### Тип 3 — `@CurrentUsername`

```java
@GetMapping("/my")
public ResponseEntity<List<ShipmentResponseDto>> getMyShipments(@CurrentUsername String username) {
    // username використовується для фільтрації відправлень поточного водія
}
```

Резолвер бере `Principal` із запиту: для JWT — claim `preferred_username` (бо `getName()` повертає UUID `sub`),
для OIDC-входу — `OidcUser#getPreferredUsername()`, інакше — `getName()`.

### Тести

| Тестовий клас | AC | Що перевіряє |
|---|---|---|
| `annotation/ValidCargoWeightTest` | AC1 | метадані Bean Validation вказують на `CargoWeightValidator`; порушення виникає без `new` валідатора |
| | AC2 | вага в межах ліміту (6 випадків, у т.ч. граничні) → жодного порушення; `null` пропускається |
| | AC3 | вага понад ліміт (4 типи) → порушення на `weight` з точним текстом; `UpdateShipmentDto`; реальний POST → 400 з повідомленням, сервіс не викликано |
| `annotation/PostCreatedTest` | AC4 | `@PostCreated` позначена `@RequestMapping(POST)` і `@ResponseStatus(CREATED)`; злиті (merged) атрибути ідентичні оригінальним |
| | AC5 | контролер з `@PostCreated` і з `@PostMapping + @ResponseStatus` поводяться однаково: POST → 201, GET → 405, невідомий шлях → 404; реальний `POST /api/v1/shipments` → 201 |
| `annotation/CurrentUsernameArgumentResolverTest` | AC6 | `supportsParameter` → `true` з анотацією, `false` без неї або для не-`String` |
| | AC7 | `resolveArgument` повертає `String`: JWT → `preferred_username`, без нього → `sub`; OIDC; звичайний `Authentication`; без користувача → виняток |
| | AC8 | реальний `GET /api/v1/shipments/my` повертає лише відправлення поточного користувача; інший користувач — інший результат |

Запуск: `./mvnw clean test`

---

## Лабораторна робота №4 — AOP

Теорія і відповіді на кожен сценарій (AC): **[`docs/LAB4_AOP.md`](docs/LAB4_AOP.md)**.

| Анотація | Advice | Що робить | Де застосована |
|---|---|---|---|
| `@RetryOnTransientFailure` | `@Around` | повторює метод при deadlock / таймауті блокування | `updateShipment`, `updateShipmentStatus` |
| `@Auditable("...")` | `@AfterReturning` | аудит «хто / що / над чим» для успішних дій | create / update / updateStatus / delete |
| `@TranslateUniqueViolation` | `@AfterThrowing` | дубль трек-номера з БД → 409 замість 500 | `createShipment` |

Self-invocation показано в `aop/demo/SelfInvocationDemoService`: `ping()` ззовні аудитується, `this.ping()` — ні.

---

## Лабораторна робота №5 — Асинхронна обробка

Повна теорія, опис реалізації і відповіді на кожен сценарій (AC): **[`docs/LAB5_ASYNC.md`](docs/LAB5_ASYNC.md)**.

Пул `logisticsTaskExecutor` (`AsyncConfig`): core 4, max 8, черга 50, потоки `logistics-async-*`, `AbortPolicy`.

| # | Повільний побічний ефект | Модель | Збій / переповнення |
|---|---|---|---|
| 1 | лист водію при створенні / зміні статусу (~1 с) | fire-and-forget, `@Async void` | збій → `AsyncUncaughtExceptionHandler` (ERROR у лог + лічильник) |
| 2 | сервіс маршрутів (~0.8 с) | `@Async CompletableFuture`, разом з №3 через `thenCombine` | `orTimeout` + `exceptionally` → часткове котирування з попередженням |
| 3 | сервіс тарифів (~0.7 с) | `@Async CompletableFuture` | те саме |

Пул переповнений → `TaskRejectedException` → **503** + `Retry-After: 5` «спробуйте пізніше» (не 500).
`GET /api/v1/shipments/{id}/quote` відповідає приблизно за 0.8 с замість 1.5 с.
Тести: `async/*Test` — справжній пул і проксі, керовані засувки/бар'єри замість `sleep`.

---

## Лабораторна робота №6 — Quartz Scheduler

Звіт і відповіді на сценарії: **[`docs/LAB6_QUARTZ.md`](docs/LAB6_QUARTZ.md)**.

| Job | Що робить | Тригери (Europe/Kyiv) |
|---|---|---|
| `StaleShipmentCleanupJob` | скасовує відправлення, що «зависли» в CREATED довше N днів | щоночі 02:00 (7 днів) і щонеділі 03:30 (перекриває: 3 дні) |
| `DailyShipmentReportJob` | щоденний звіт у `shipment_daily_reports` | щодня 00:05 |

- JDBC job store у PostgreSQL. Таблиці `QRTZ_*` створює Liquibase, у Spring Boot `initialize-schema=never`.
- Jobs «легкі»: читають параметри з `JobDataMap` і роблять один виклик сервісу з `@Transactional`.
- Обидва jobs позначені `@DisallowConcurrentExecution`.
- Збій пишеться в лог, і job чекає наступного запуску без негайного повтору.
- Повторний запуск ідемпотентний, це перевіряє `QuartzSchedulingIT`.

---

## Лабораторна робота №7 — Multi-module Maven

Звіт і відповіді на сценарії: **[`docs/LAB7_MICROSERVICES.md`](docs/LAB7_MICROSERVICES.md)**.

| Модуль | Що це | Порт | main / Dockerfile |
|---|---|---|---|
| `common` | спільні DTO (бібліотека, без Spring Boot плагіна) | — | — |
| `shipment-service` | код ЛР1–ЛР6 | 8080 | `LogisticsServiceApplication` / ✅ |
| `pricing-service` | тариф і відстань (раніше імітувались у клієнтах ЛР5) | 8081 | `PricingServiceApplication` / ✅ |

- Корінь має `packaging=pom` і `<modules>`, а `<parent>` кожного модуля вказує на корінь.
- `spring-boot-starter-test` і `lombok` оголошені лише в корені.
- Сервіси спілкуються по HTTP і залежать тільки від `common`. Правило `maven-enforcer-plugin` валить збірку,
  якщо сервіс залежить від іншого сервісу.
- `mvn verify` з кореня: 153 unit + 17 IT, BUILD SUCCESS.
