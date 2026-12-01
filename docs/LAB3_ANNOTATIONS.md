# Лабораторна робота №3 — Анотації

Завдання: [`Lab_3_Annotations.pdf`](Lab_3_Annotations.pdf)

> **User Story:** Як розробник, що розширює цю кодову базу, я хочу мати невеликий набір кастомних
> анотацій, щоб зрозуміти весь спектр того, що власні анотації можуть робити у Spring Boot застосунку.

**Що зроблено:** 3 власні анотації, кожна побудована на своєму механізмі. Усі три застосовані
в реальному коді сервісу логістики (`ShipmentRestController`, `CreateShipmentDto`, `UpdateShipmentDto`).

| # | Тип | Анотація | Хто її обробляє | Де застосована |
|---|---|---|---|---|
| 1 | Bean Validation constraint (рівень класу) | `@ValidCargoWeight` | `CargoWeightValidator` (викликає Hibernate Validator) | `CreateShipmentDto`, `UpdateShipmentDto` |
| 2 | Композитна (мета-)анотація | `@PostCreated` | Spring MVC (`RequestMappingHandlerMapping`) через злиття мета-анотацій | `ShipmentRestController.createShipment` |
| 3 | Резолвер аргументів MVC | `@CurrentUsername` | `CurrentUsernameArgumentResolver` (зареєстрований у `WebMvcConfig`) | `ShipmentRestController.getMyShipments` |

Код: [`src/main/java/org/example/logisticsservice/annotation/`](../shipment-service/src/main/java/org/example/logisticsservice/annotation)
Тести: [`src/test/java/org/example/logisticsservice/annotation/`](../shipment-service/src/test/java/org/example/logisticsservice/annotation)

---

## 1. Теорія

### 1.1. Що таке анотація

Анотація в Java — це метадані, прикріплені до класу, методу, поля чи параметра. Сама по собі
анотація **нічого не робить**: це лише позначка. Поведінку їй дає код, який цю позначку читає
(компілятор, Lombok, Hibernate Validator, Spring MVC, AOP-аспект тощо).

Кожна власна анотація описується трьома ключовими мета-анотаціями:

| Мета-анотація | Значення | Що обрано в лабораторній |
|---|---|---|
| `@Target` | до чого можна причепити анотацію | `TYPE` (клас DTO), `METHOD` (метод контролера), `PARAMETER` (параметр методу) |
| `@Retention` | скільки живе анотація: `SOURCE` / `CLASS` / `RUNTIME` | `RUNTIME` для всіх трьох, бо їх читають через reflection під час виконання |
| `@Documented` | чи потрапляє анотація в Javadoc | так |

### 1.2. Три механізми, які демонструє робота

1. **Bean Validation constraint.** Анотація позначена `@Constraint(validatedBy = X.class)`.
   Hibernate Validator, побачивши її на об'єкті, сам створює екземпляр `X` і викликає `isValid(...)`.
   Spring запускає валідацію автоматично для параметрів з `@Valid`.
2. **Композитна анотація.** Анотація позначена іншими анотаціями. Spring читає анотації
   «з урахуванням мета-рівня» (`AnnotatedElementUtils.findMergedAnnotation`), тому для нього
   `@PostCreated` еквівалентна `@RequestMapping(method = POST)` + `@ResponseStatus(CREATED)`.
   Так само влаштовані `@RestController`, `@GetMapping`, `@SpringBootApplication`.
3. **`HandlerMethodArgumentResolver`.** Перед викликом методу контролера Spring MVC для кожного
   параметра шукає резолвер, у якого `supportsParameter(...)` повертає `true`, і підставляє
   результат його `resolveArgument(...)`. Так працюють `@PathVariable`, `@RequestBody`,
   `@AuthenticationPrincipal`; власний резолвер додається через `WebMvcConfigurer.addArgumentResolvers`.

---

## 2. Тип 1 — `@ValidCargoWeight` (Bean Validation constraint)

### 2.1. Бізнес-правило

Допустима вага відправлення залежить від **типу вантажу**. Це правило між двома полями
(`cargoType` + `weight`), тому його не можна виразити стандартними `@Max` / `@Positive` на одному полі.
Звідси constraint **на рівні класу**.

| `CargoType` | Максимальна вага |
|---|---|
| `STANDARD` | 20 000 кг |
| `PERISHABLE` | 5 000 кг |
| `HAZARDOUS` | 1 000 кг |
| `FRAGILE` | 500 кг |

### 2.2. Реалізація

```java
@Documented
@Constraint(validatedBy = CargoWeightValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidCargoWeight {
    String message() default "Weight exceeds the maximum allowed for this cargo type";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
```

`message`, `groups`, `payload` — обов'язкові атрибути будь-якої constraint-анотації за специфікацією
Jakarta Bean Validation.

Валідатор ([`CargoWeightValidator.java`](../shipment-service/src/main/java/org/example/logisticsservice/annotation/CargoWeightValidator.java))
працює не з конкретним DTO, а з інтерфейсом [`CargoDetails`](../shipment-service/src/main/java/org/example/logisticsservice/dto/CargoDetails.java)
(`getCargoType()`, `getWeight()`). Його реалізують обидва DTO, тому один валідатор обслуговує і створення,
і оновлення відправлення:

```java
public class CargoWeightValidator implements ConstraintValidator<ValidCargoWeight, CargoDetails> {
    @Override
    public boolean isValid(CargoDetails cargo, ConstraintValidatorContext context) {
        if (cargo == null || cargo.getCargoType() == null || cargo.getWeight() == null) {
            return true;                       // null ловлять @NotNull на полях
        }
        Double limit = MAX_WEIGHT_KG.get(cargo.getCargoType());
        if (limit == null || cargo.getWeight() <= limit) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(
                "Cargo type " + cargo.getCargoType() + " allows at most " + limit
                        + " kg, but got " + cargo.getWeight() + " kg")
               .addPropertyNode("weight")      // помилка прив'язується до поля weight
               .addConstraintViolation();
        return false;
    }
}
```

Ключові рішення:

- **Конкретне повідомлення замість загального.** `disableDefaultConstraintViolation()` вимикає
  дефолтний `message`, а новий текст містить тип вантажу, ліміт і фактичну вагу.
- **Прив'язка до поля.** `addPropertyNode("weight")` робить так, що у відповіді API помилка
  з'являється як `errors.weight`, а не як помилка всього об'єкта — фронтенду простіше показати її біля поля.
- **`null` — не відповідальність цього constraint-а.** Інакше на порожнє поле прийшло б дві помилки.

Застосування:

```java
@ValidCargoWeight
public class CreateShipmentDto implements CargoDetails { ... }

@ValidCargoWeight
public class UpdateShipmentDto implements CargoDetails { ... }
```

Контролер уже мав `@Valid @RequestBody`, тому нічого більше змінювати не треба: при невалідному
запиті Spring кидає `MethodArgumentNotValidException`, а `GlobalExceptionHandler` перетворює її на 400.

### 2.3. Перевірка критеріїв (тест [`ValidCargoWeightTest`](../shipment-service/src/test/java/org/example/logisticsservice/annotation/ValidCargoWeightTest.java))

| AC | Що перевіряється | Тест |
|---|---|---|
| AC1 | метадані Bean Validation для `CreateShipmentDto` містять рівно один class-level constraint `@ValidCargoWeight`, і його валідатор — `CargoWeightValidator` | `constraintMetadata_whenDtoAnnotated_pointsToCargoWeightValidator` |
| AC1 | у тесті немає жодного `new CargoWeightValidator()`, але порушення з'являється — отже валідатор знайшов і викликав сам Hibernate Validator | `validate_whenRuleBroken_validatorInvokedAutomatically` |
| AC2 | вага в межах ліміту (включно з граничними значеннями 20000 / 5000 / 1000 / 500) — порушень немає | `validate_whenWeightWithinLimit_noViolation` (6 випадків) |
| AC2 | `null` у вазі чи типі не дає порушення цього constraint-а | `validate_whenWeightOrTypeNull_constraintSkipped` |
| AC3 | вага понад ліміт — рівно одне порушення на полі `weight` з текстом на кшталт `Cargo type FRAGILE allows at most 500.0 kg, but got 500.1 kg` | `validate_whenWeightExceedsLimit_violationWithClearMessage` (4 випадки) |
| AC3 | те саме правило працює для `UpdateShipmentDto` | `validate_whenUpdateDtoTooHeavy_violation` |
| AC2 + AC3 | реальний HTTP-запит `POST /api/v1/shipments` з `FRAGILE` 750 кг → `400`, `$.errors.weight` містить пояснення, сервіс **не** викликається | `postShipment_whenTooHeavyForCargoType_returns400WithMessage` |

Приклад відповіді API:

```json
{
  "timestamp": "...",
  "status": 400,
  "error": "Bad Request",
  "errors": {
    "weight": "Cargo type FRAGILE allows at most 500.0 kg, but got 750.0 kg"
  }
}
```

---

## 3. Тип 2 — `@PostCreated` (композитна анотація)

### 3.1. Яку пару анотацій об'єднано

Ендпоінти створення ресурсу в REST завжди мають дві однакові ознаки: метод `POST` і статус
відповіді `201 Created`. Раніше це виглядало так:

```java
@PostMapping
public ResponseEntity<ShipmentResponseDto> createShipment(@Valid @RequestBody CreateShipmentDto dto) {
    ShipmentResponseDto created = shipmentService.createShipment(dto);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
}
```

### 3.2. Реалізація

```java
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@RequestMapping(method = RequestMethod.POST)
@ResponseStatus(HttpStatus.CREATED)
public @interface PostCreated {

    @AliasFor(annotation = RequestMapping.class, attribute = "path")
    String[] value() default {};

    @AliasFor(annotation = RequestMapping.class, attribute = "consumes")
    String[] consumes() default {};
}
```

- Анотація **сама позначена** `@RequestMapping(method = POST)` і `@ResponseStatus(CREATED)`.
- `@AliasFor` прокидає атрибути вниз: `@PostCreated("/child")` — це `@RequestMapping(path = "/child")`.
  Саме так зроблено і `@PostMapping` у самому Spring.

Після заміни метод контролера коротший і повертає DTO напряму — статус 201 ставить Spring:

```java
@PostCreated
public ShipmentResponseDto createShipment(@Valid @RequestBody CreateShipmentDto dto) {
    return shipmentService.createShipment(dto);
}
```

### 3.3. Перевірка критеріїв (тест [`PostCreatedTest`](../shipment-service/src/test/java/org/example/logisticsservice/annotation/PostCreatedTest.java))

Для чесного порівняння в тесті є два однакові контролери: `ComposedController` (з `@PostCreated`)
і `OriginalController` (з `@PostMapping` + `@ResponseStatus(CREATED)`). Кожна перевірка поведінки
проганяється для обох.

| AC | Що перевіряється | Тест |
|---|---|---|
| AC4 | `@PostCreated` справді позначена `@RequestMapping(POST)` і `@ResponseStatus(CREATED)` | `postCreated_isMetaAnnotatedWithBothOriginals` |
| AC4 | «злиті» анотації, які бачить Spring (`findMergedAnnotation`), однакові для обох варіантів: метод `POST`, шлях `/child`, статус `CREATED` | `mergedAnnotations_composedVsOriginal_areEqual` |
| AC5 | `POST` на `/composed`, `/original`, `/composed/child`, `/original/child` → `201` і тіло відповіді | `post_bothVariants_return201` (4 випадки) |
| AC5 | routing тільки для POST: `GET` → `405 Method Not Allowed` для обох | `get_bothVariants_return405` (2 випадки) |
| AC5 | невідомий підшлях → `404` для обох | `post_unknownPath_bothVariants_return404` (2 випадки) |
| AC5 | реальний ендпоінт проєкту `POST /api/v1/shipments` → `201` з даними створеного відправлення | `createShipment_realEndpoint_returns201` |
| AC5 | `GET /api/v1/shipments` як і раніше йде на список, а не на створення | `getShipments_realEndpoint_routesToListNotCreate` |

Цікавий нюанс, помічений у тесті: звичайний `Class.getAnnotation(...)` **не обробляє `@AliasFor`**.
У `@ResponseStatus(HttpStatus.CREATED)` заповнено атрибут `value()`, а `code()` при прямому reflection
повертає дефолтний `500`. Spring же читає анотації через `MergedAnnotations`, де `value` і `code` — аліаси,
тому для нього обидва дорівнюють `CREATED`.

---

## 4. Тип 3 — `@CurrentUsername` (резолвер аргументів MVC)

### 4.1. Навіщо

Автентифікація в проєкті через Keycloak, двома шляхами:

- **REST API** — Bearer JWT (`JwtAuthenticationToken`);
- **UI** — вхід через OIDC (`OAuth2AuthenticationToken` з `OidcUser`).

Людський логін користувача лежить у claim `preferred_username`. Звичайний `principal.getName()`
для JWT повертає `sub`, тобто UUID (`8f14e45f-...`). Без анотації кожен метод, якому потрібен логін,
мусив би сам перебирати ці варіанти. Анотація ховає цю логіку в одне місце.

### 4.2. Реалізація

Анотація — просто маркер параметра:

```java
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CurrentUsername { }
```

Резолвер ([`CurrentUsernameArgumentResolver.java`](../shipment-service/src/main/java/org/example/logisticsservice/annotation/CurrentUsernameArgumentResolver.java)):

```java
@Override
public boolean supportsParameter(MethodParameter parameter) {
    return parameter.hasParameterAnnotation(CurrentUsername.class)
            && String.class.equals(parameter.getParameterType());
}

@Override
public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav,
                              NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
    Principal principal = webRequest.getUserPrincipal();
    if (principal == null) {
        throw new IllegalStateException("@CurrentUsername requires an authenticated user");
    }
    return extractUsername(principal);
}

public static String extractUsername(Principal principal) {
    if (principal instanceof JwtAuthenticationToken jwtAuth) {          // API
        String preferred = jwtAuth.getToken().getClaimAsString("preferred_username");
        if (preferred != null && !preferred.isBlank()) return preferred;
    }
    if (principal instanceof Authentication auth                          // UI
            && auth.getPrincipal() instanceof OidcUser oidcUser
            && oidcUser.getPreferredUsername() != null) {
        return oidcUser.getPreferredUsername();
    }
    return principal.getName();                                           // будь-що інше
}
```

Реєстрація ([`WebMvcConfig.java`](../shipment-service/src/main/java/org/example/logisticsservice/config/WebMvcConfig.java)):

```java
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {
    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUsernameArgumentResolver());
    }
}
```

Кастомні резолвери Spring перевіряє після вбудованих, але **до** запасного резолвера простих типів.
Тому `String` з `@CurrentUsername` не сприймається як `@RequestParam username`.

Метод `extractUsername` публічний і статичний, тому логіку видобування логіна можна перевикористати поза резолвером.

### 4.3. Використання

Новий ендпоінт «мої відправлення» для водія:

```java
@GetMapping("/my")
public ResponseEntity<List<ShipmentResponseDto>> getMyShipments(@CurrentUsername String username) {
    List<ShipmentResponseDto> mine = shipmentService.getAllShipments().stream()
            .filter(shipment -> username.equalsIgnoreCase(shipment.getAssignedDriver()))
            .toList();
    return ResponseEntity.ok(mine);
}
```

Резолвлене значення не просто отримується, а **визначає результат**: різні користувачі на той самий
`GET /api/v1/shipments/my` отримують різні списки.

### 4.4. Перевірка критеріїв (тест [`CurrentUsernameArgumentResolverTest`](../shipment-service/src/test/java/org/example/logisticsservice/annotation/CurrentUsernameArgumentResolverTest.java))

| AC | Що перевіряється | Тест |
|---|---|---|
| AC6 | `String` з `@CurrentUsername` → `true` | `supportsParameter_whenAnnotatedString_returnsTrue` |
| AC6 | параметр **без** анотації → `false` | `supportsParameter_whenNotAnnotated_returnsFalse` |
| AC6 | анотований параметр не того типу (`Integer`) → `false` | `supportsParameter_whenAnnotatedButNotString_returnsFalse` |
| AC7 | JWT Keycloak → `preferred_username` (`driver.ivan`), а не UUID із `sub`; тип — `String` | `resolveArgument_whenJwtWithPreferredUsername_returnsUsername` |
| AC7 | JWT без `preferred_username` → запасний варіант `sub` | `resolveArgument_whenJwtWithoutPreferredUsername_returnsSubject` |
| AC7 | OIDC-вхід через UI → `preferred_username` з `OidcUser` | `resolveArgument_whenOidcLogin_returnsPreferredUsername` |
| AC7 | будь-яка інша автентифікація → `getName()` | `resolveArgument_whenPlainAuthentication_returnsName` |
| AC7 | немає користувача → зрозумілий `IllegalStateException` | `resolveArgument_whenNoPrincipal_throws` |
| AC8 | реальний `GET /api/v1/shipments/my` від `driver.ivan` → лише його 2 відправлення з 4 (порівняння без урахування регістру) | `getMyShipments_realRequest_filtersByResolvedUsername` |
| AC8 | той самий ендпоінт від `driver.petro` → інший результат | `getMyShipments_otherUser_getsOwnShipments` |

---

## 5. Порівняння трьох механізмів

| | `@ValidCargoWeight` | `@PostCreated` | `@CurrentUsername` |
|---|---|---|---|
| Ціль (`@Target`) | клас | метод | параметр |
| Хто читає анотацію | Hibernate Validator | Spring MVC handler mapping | Spring MVC argument resolution |
| Коли спрацьовує | при валідації `@Valid`-параметра | під час старту (реєстрація маршрутів) і при обробці відповіді | перед кожним викликом методу контролера |
| Чи потрібен окремий клас-обробник | так, `ConstraintValidator` | ні, тільки мета-анотації | так, `HandlerMethodArgumentResolver` |
| Чи потрібна реєстрація | ні, через `@Constraint(validatedBy)` | ні | так, `WebMvcConfigurer.addArgumentResolvers` |
| Що прибирає з коду | ручну перевірку ваги в сервісі | повторення `POST` + `201` / `ResponseEntity.status(...)` | розбір `Jwt` / `OidcUser` у кожному методі |

---

## 6. Результати тестів

```bash
./mvnw -Dtest=ValidCargoWeightTest,PostCreatedTest,CurrentUsernameArgumentResolverTest test
```

```
Tests run: 15, Failures: 0, Errors: 0, Skipped: 0 -- in ...annotation.ValidCargoWeightTest
Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in ...annotation.PostCreatedTest
Tests run: 10, Failures: 0, Errors: 0, Skipped: 0 -- in ...annotation.CurrentUsernameArgumentResolverTest
```

Разом **37 тестів, усі пройшли**. Кожен з 8 критеріїв приймання (AC1–AC8) покритий щонайменше одним тестом.

---

## 7. Висновки

1. Анотація — це лише метадані; поведінку їй дає фреймворк, що її читає. У роботі показано три різні
   «читачі»: Bean Validation, механізм мета-анотацій Spring і ланцюжок резолверів аргументів Spring MVC.
2. **Constraint-анотація** дозволила описати міжпольове бізнес-правило декларативно, одним рядком над DTO.
   Валідатор створює і викликає сам Hibernate Validator, а повідомлення про помилку конкретне і прив'язане до поля.
3. **Композитна анотація** поводиться точно так само, як пара оригінальних анотацій: це підтверджено і на
   рівні злитих метаданих, і на рівні HTTP (201 / 405 / 404). `@AliasFor` дозволяє передавати шлях так само,
   як у `@PostMapping`.
4. **Резолвер аргументів** виніс логіку «хто зараз працює із системою» в одне місце. Контролер отримує
   готовий логін як звичайний `String`, а та сама логіка повторно використовується в аудиті з ЛР4.
