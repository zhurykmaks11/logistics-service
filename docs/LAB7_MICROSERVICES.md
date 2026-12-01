# Лабораторна робота №7 — Multi-module Maven

Завдання: [`Lab_7_Microservices_intro.pdf`](Lab_7_Microservices_intro.pdf)

> **User Story:** один репозиторій і одна збірка охоплюють кілька незалежних сервісів.
> Кожен сервіс можна окремо запустити, протестувати й розгорнути.

## 1. Що зроблено

Застосунок розділено на 3 модулі під одним батьківським POM:

```
logistics-service/                  (корінь репозиторію)
├── pom.xml                         logistics-parent, packaging=pom: <modules>, спільні залежності і плагіни
├── common/                         бібліотека: CargoType, DistanceEstimateDto, TariffDto, ErrorDto
├── shipment-service/   :8080       код ЛР1–ЛР6: відправлення, Keycloak, async-котирування, Quartz, PostgreSQL
│   ├── pom.xml, Dockerfile, src/main/resources/application.yml
│   └── LogisticsServiceApplication (main)
└── pricing-service/    :8081       НОВИЙ: розрахунок відстані й тарифу (без БД і без Keycloak)
    ├── pom.xml, Dockerfile, src/main/resources/application.yml
    └── PricingServiceApplication (main)
```

**Що розділено.** У ЛР5 `RouteEstimationClient` і `TariffClient` лише *імітували* зовнішні сервіси (`Thread.sleep` +
формула всередині shipment-service). Тепер ця логіка живе в окремому **pricing-service**:

| | Було (ЛР5) | Стало (ЛР7) |
|---|---|---|
| Формула тарифу й відстані | у клієнтах shipment-service | `PricingCalculator` у pricing-service |
| «Мережевий виклик» | `Thread.sleep(700)` | справжній HTTP: `GET /api/v1/pricing/tariff`, `/distance` |
| Асинхронність, тайм-аути, fallback | `@Async` + `CompletableFuture` | **без змін**: клієнти викликають `PricingApi`, реалізація — `PricingHttpClient` (RestClient) |
| HAZARDOUS | `IllegalStateException` | pricing-service повертає **422** + `ErrorDto`, і клієнт перетворює його на те саме попередження |

Якщо pricing-service не запущено, котирування не падає. Воно повертає `complete=false` і попередження
«Tariff service unavailable…» завдяки `exceptionally` з ЛР5.

## 2. Сценарії → як перевірити

| # | Вимога | Де / як |
|---|---|---|
| 1 | Корінь `packaging=pom`, `<modules>` перелічує всі модулі | [`pom.xml`](../pom.xml): `common`, `shipment-service`, `pricing-service` |
| 1 | `<parent>` кожного модуля вказує на корінь | `common/pom.xml`, `shipment-service/pom.xml`, `pricing-service/pom.xml` → `org.example:logistics-parent` |
| 1 | `mvn verify` з кореня — зелений | **BUILD SUCCESS**: 153 unit (142 + 9 + 2) + 17 IT |
| 2 | Спільна залежність — лише в корені | `spring-boot-starter-test` і `lombok` оголошені в `<dependencies>` кореня, у модулях їх немає |
| 3 | Власний main, `application.yml`, порт | `LogisticsServiceApplication` :8080, `PricingServiceApplication` :8081. Тест `PricingServiceApplicationTest.ownConfiguration` |
| 3 | Spring Boot плагін у POM модуля | `spring-boot-maven-plugin` є лише в `shipment-service/pom.xml` і `pricing-service/pom.xml`. У корені та `common` його немає: `common` — звичайна бібліотека |
| 3 | Тести і Dockerfile у кожного сервісу | `*/src/test`, `*/Dockerfile` (образи збираються, контейнер pricing-service відповідає на :8081) |
| 4 | Жоден сервіс не залежить від іншого | `mvn dependency:tree -Dincludes=org.example` показує лише `common` (вивід нижче) |
| 4 | Спільний лише `common`, і в ньому тільки DTO | у `common` немає Spring і логіки: enum + 3 records |

```
$ mvn dependency:tree -Dincludes=org.example
org.example:shipment-service:jar:0.0.1-SNAPSHOT
\- org.example:common:jar:0.0.1-SNAPSHOT:compile
org.example:pricing-service:jar:0.0.1-SNAPSHOT
\- org.example:common:jar:0.0.1-SNAPSHOT:compile
```

**Сценарій 4 перевіряється автоматично.** У корені є правило `maven-enforcer-plugin` `bannedDependencies`.
Якщо додати `pricing-service` у залежності `shipment-service`, `mvn validate` падає:

```
Rule 0: BannedDependencies failed with message:
A service must not depend on another service; share code only through the 'common' module.
org.example:shipment-service:jar:0.0.1-SNAPSHOT
   org.example:pricing-service:jar:0.0.1-SNAPSHOT <--- banned via the exclude/include list
```

## 3. Ключові рішення

- **Корінь лише об'єднує.** У ньому немає коду. Там є `<modules>`, `java.version`, `dependencyManagement` для `common`,
  спільні залежності, Lombok як annotation processor, failsafe (`*IT`), JaCoCo та enforcer.
- **Модулі доповнюють, а не копіюють.** `shipment-service` додає до Lombok з кореня MapStruct-процесор через
  `<annotationProcessorPaths combine.children="append">`.
- **Сервіси спілкуються по HTTP, а не через jar.** shipment-service знає лише контракт: DTO з `common` і
  `pricing.base-url` в `application.yml`. У Docker адресу задає змінна `PRICING_URL`.
- **Кожен сервіс тестується сам.** Тести shipment-service не запускають pricing-service:
  - `PricingHttpClientTest` перевіряє HTTP-контракт через `MockRestServiceServer`;
  - IT підставляє фейковий `PricingApi`.

  pricing-service має власні `PricingCalculatorTest` і `PricingServiceApplicationTest`.
- **`CargoType` перенесено в `common`.** Його назви передаються по HTTP і зберігаються в БД, тому це спільний контракт.
  `SharedContractTest` фіксує назви констант.

## 4. Запуск

```bash
# усе: збірка + тести всіх модулів (IT shipment-service потребують docker compose)
mvn verify "-DargLine=-Djdk.net.unixdomain.tmpdir=C:\Temp"

# окремий сервіс (-am збере і common)
mvn -pl pricing-service -am verify
mvn -pl pricing-service spring-boot:run          # :8081
mvn -pl shipment-service spring-boot:run         # :8080

# Docker-образи (спершу mvn package)
docker build -t logistics/pricing-service pricing-service
docker run -p 8081:8081 logistics/pricing-service
docker build -t logistics/shipment-service shipment-service
```

## 5. Питання на захисті

**Чим `<modules>` відрізняється від `<parent>`?** `<modules>` (агрегація) каже Maven, які проєкти збирати разом і в
якому порядку (reactor). `<parent>` (успадкування) каже модулю, звідки брати спільну конфігурацію. Тут корінь робить обидві речі.

**`<dependencies>` чи `<dependencyManagement>` у корені?** `<dependencies>` додає залежність **усім** модулям.
`<dependencyManagement>` лише фіксує версію, а модуль сам вирішує, чи підключати залежність. Тому `common` описаний
у `dependencyManagement`: він потрібен сервісам, але не самому `common`.

**Чому Spring Boot плагін не в корені?** `repackage` робить виконуваний fat-jar з main-класом. Для `common` це зламало б
бібліотеку: інші модулі не змогли б її використати як звичайний jar.

**Чому сервіс не може залежати від сервісу?** Тоді їх не можна розгортати окремо: зміна в одному вимагає перезбірки
й перевипуску іншого, і з'являється спільний код на рівні класів. Спільним може бути лише контракт (DTO).

**Що буде, якщо pricing-service впав?** shipment-service працює далі. Котирування повертає `complete=false` з
попередженням. Тайм-аут HTTP — 2 с (`pricing.timeout-ms`).
