# Лабораторна робота №6 — Quartz Scheduler

Завдання: [`Lab_6_Quartz.pdf`](Lab_6_Quartz.pdf)

> **User Story:** регулярні задачі (очищення, звіти) виконуються за розкладом, який **зберігається після перезапуску**,
> тому деплой нової версії не скасовує і не дублює їх непомітно.

## 1. Що зроблено

| Job | Що робить | Тригери | Сервіс (логіка + транзакція) |
|---|---|---|---|
| `StaleShipmentCleanupJob` | скасовує відправлення, що «зависли» в CREATED довше N днів | **2**: щоночі 02:00 і щонеділі 03:30 | `ShipmentMaintenanceService.cancelStaleShipments` |
| `DailyShipmentReportJob` | формує щоденний звіт (створено за день, у дорозі, доставлено, скасовано) | 1: щодня 00:05 | `ShipmentReportService.generateDailyReport` |

```
staleShipmentCleanupJob   (group maintenance)   staleAfterDays=7, maxShipments=100
  ├─ nightlyCleanupTrigger     0 0 2 * * ?     Europe/Kyiv   misfire: FIRE_ONCE_NOW   (параметри job-а)
  └─ weeklyDeepCleanupTrigger  0 30 3 ? * SUN  Europe/Kyiv   misfire: DO_NOTHING      staleAfterDays=3 (перекриває)
dailyShipmentReportJob    (group reports)       daysBack=1
  └─ dailyReportTrigger        0 5 0 * * ?     Europe/Kyiv   misfire: FIRE_ONCE_NOW
```

| Файл | Роль |
|---|---|
| [`db/changelog/sql/quartz_tables_postgres.sql`](../shipment-service/src/main/resources/db/changelog/sql/quartz_tables_postgres.sql) | офіційна схема Quartz для PostgreSQL, взята з `quartz-2.5.2.jar!/org/quartz/impl/jdbcjobstore/tables_postgres.sql` (без `DROP` і `COMMIT`) |
| [`changesets/03-create-quartz-tables.yaml`](../shipment-service/src/main/resources/db/changelog/changesets/03-create-quartz-tables.yaml) | Liquibase створює 11 таблиць `QRTZ_*` |
| [`changesets/04-create-shipment-daily-reports.yaml`](../shipment-service/src/main/resources/db/changelog/changesets/04-create-shipment-daily-reports.yaml) | таблиця звітів (PK = дата) |
| `application.yml` (ЛР7: було `application.properties`) | JDBC job store: `job-store-type=jdbc`, `initialize-schema=never`, `PostgreSQLDelegate`, кластер, `useProperties=true` |
| [`scheduling/QuartzJobsConfig`](../shipment-service/src/main/java/org/example/logisticsservice/scheduling/QuartzJobsConfig.java) | **усі** `JobDetail` і `Trigger` біни в одному `@Configuration` |
| [`scheduling/StaleShipmentCleanupJob`](../shipment-service/src/main/java/org/example/logisticsservice/scheduling/StaleShipmentCleanupJob.java), [`DailyShipmentReportJob`](../shipment-service/src/main/java/org/example/logisticsservice/scheduling/DailyShipmentReportJob.java) | «легкі» jobs: параметри → один виклик сервісу |
| [`scheduling/JobParameters`](../shipment-service/src/main/java/org/example/logisticsservice/scheduling/JobParameters.java) | перевірка параметрів і стратегія обробки збою |

## 2. Ключові рішення

**Схема — лише через Liquibase.** `spring.quartz.jdbc.initialize-schema=never`, тож Spring Boot таблиць не створює.
Changeset має precondition `not tableExists qrtz_locks → MARK_RAN` і rollback.

**Розклад переживає рестарт, без дублів.** Jobs і тригери лежать у `QRTZ_JOB_DETAILS` / `QRTZ_TRIGGERS` за ключем
name + group. `overwrite-existing-jobs=true` при деплої оновлює визначення за тими самими ключами, а не додає нові.
`isClustered=true`: якщо запущено кілька екземплярів, кожне спрацювання виконує лише один вузол (блокування в `QRTZ_LOCKS`).

**JobDataMap.** Значення за замовчуванням задані в `JobDetail`, тригер перекриває лише потрібне.
Quartz об'єднує їх у `getMergedJobDataMap()`: спершу дані job-а, потім тригера, тому тригер має пріоритет.
`useProperties=true` дозволяє зберігати лише рядки, без Java-серіалізації в BLOB.

**Невідповідність параметрів — явна помилка.** `JobParameters` кидає `JobExecutionException`, якщо:
- ключ невідомий (одруківка в тригері, наприклад `staleAferDays`);
- ключ відсутній;
- значення не число.

Тихого fallback-у немає.

**Стратегія збою: «зафіксувати і чекати наступного запуску».** Виняток сервісу пишеться в лог ERROR, а Quartz отримує
`JobExecutionException(cause, refireImmediately = false)`. Повтору одразу немає, тож нескінченного циклу теж немає.
Розклад не змінюється. `requestRecovery`: якщо вузол упав посеред виконання, job повториться після рестарту.
Це безпечно, бо jobs ідемпотентні.

**Ідемпотентність.**
- Очищення вибирає лише `CREATED`, тому повторний запуск нічого не знаходить.
- Звіт має первинний ключ «дата»: якщо звіт за цю дату вже є, повторний запуск повертає його і нічого не пише.

**Misfire.** Щоденні задачі (`FIRE_ONCE_NOW`), пропущені через простій, виконуються один раз після старту.
Тижневе «глибоке» очищення (`DO_NOTHING`) пропускається, бо щоденне його наздожене.

**Часовий пояс.** Усі cron-тригери мають `Europe/Kyiv`. `TimeZone.getTimeZone("Europe/Kyvi")` з одруківкою мовчки дає
GMT, тому пояс створюється через `ZoneId.of`: невідомий ідентифікатор зупиняє старт, а не зсуває розклад.

**`@DisallowConcurrentExecution`** на обох jobs. Два тригери очищення не запустять його паралельно над тими самими даними,
тому наступний запуск чекає завершення попереднього.

## 3. Сценарії → тести

| Сценарій | Тест |
|---|---|
| Jobs і тригери в одному місці; JobKey, name + group | `QuartzJobsConfigTest.jobsAndTriggers_haveExplicitKeys_andTriggersPointToJobs` |
| Параметри тригера мають пріоритет (злиття через справжній `JobExecutionContextImpl` Quartz) | `QuartzJobsConfigTest.triggerData_overridesJobDefaults`, `QuartzJobsTest.jobs_makeOneServiceCall` |
| Jobs «легкі»: параметри → один виклик сервісу | `QuartzJobsTest.jobs_makeOneServiceCall` |
| Невідповідність параметрів → явна помилка | `QuartzJobsTest.misspelledKey_failsExplicitly`, `missingOrInvalidValue_failsExplicitly` |
| Паралельне виконання заборонено (справжній планувальник: спрацювання кожні 50 мс, запуск 200 мс → максимум 1 одночасно) | `DisallowConcurrentExecutionTest` |
| Misfire-інструкція кожного тригера | `QuartzJobsConfigTest.eachTrigger_hasExplicitMisfireInstruction` |
| Часовий пояс cron; невідомий → GMT | `QuartzJobsConfigTest.cronTriggers_haveExplicitTimeZone`, `unknownZoneId_fallsBackToGmt_butConfigRejectsIt` |
| Повторний запуск безпечний (**IT**, PostgreSQL) | `QuartzSchedulingIT.cleanup_isIdempotent`, `dailyReport_isIdempotent` |
| Невдале виконання: фіксується, без циклу, один виклик | `QuartzJobsTest.serviceFailure_isRecorded_andWaitsForNextFire` |
| Розклад у БД через Liquibase, `initialize-schema: never` (**IT**) | `QuartzSchedulingIT.quartzTables_createdByLiquibase`, `schedule_isPersistedInDatabase` |

Тести ЛР6: `QuartzJobsConfigTest` (5), `QuartzJobsTest` (4), `DisallowConcurrentExecutionTest` (1), `QuartzSchedulingIT` (4).
Увесь shipment-service: **142 unit + 17 інтеграційних тестів**, 0 падінь.

```bash
./mvnw clean test
./mvnw verify "-DargLine=-Djdk.net.unixdomain.tmpdir=C:\Temp"   # потрібен docker compose
```

## 4. Питання на захисті

**Навіщо JDBC job store, а не RAM?** RAMJobStore зберігає розклад у пам'яті, і рестарт його стирає. Пропущені запуски
теж губляться. JDBC зберігає розклад, стан тригерів і історію в БД, і з ним працює кластер.

**Job, JobDetail, Trigger?** `Job` — клас із кодом. `JobDetail` — його екземпляр-визначення з ключем і параметрами.
`Trigger` — розклад, що запускає `JobDetail`. Один job може мати кілька тригерів.

**Чому job «легкий»?** Quartz створює новий екземпляр job-а на кожне спрацювання, і транзакції Spring на ньому немає.
Логіка в сервісі тестується окремо, і межа транзакції — метод сервісу.

**Що таке misfire?** Спрацювання, яке не відбулось вчасно: застосунок лежав або всі потоки були зайняті довше
`misfireThreshold` (60 с). Misfire-інструкція визначає, що робити: виконати один раз зараз чи пропустити.

**Що дає `@DisallowConcurrentExecution`?** Quartz не запускає той самий `JobDetail` удруге, поки попередній запуск триває.
Це стосується всіх його тригерів.

**`refireImmediately = true`?** Quartz одразу перезапустить job. Якщо збій постійний (лежить БД), це нескінченний цикл.
Тому в проєкті `false`: наступна спроба буде за розкладом.
