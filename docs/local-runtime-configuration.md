# Local runtime configuration

What the API process actually reads at startup. Several local entry points set variables the application never binds, and several YAML knobs are replaced by Java beans or by a profile file.

Verified against `application.yml`, `application-dev.yml`, `application-prod.yml`, `application-test.yml`, `logback-spring.xml`, `docker-compose.yml`, `docker-compose.prod.yml`, `docker-compose.prod.full.yml`, `Dockerfile`, `.env.example`, `build.gradle.kts`, `.github/workflows/ci.yml`, `Ecom360Application`, `CacheConfig`, `CachedLookups`, `CachedRolePermissions`, `EmailService`, `SecurityConfig`, `OpenApiConfig`, `JwtProperties`, `CorsProperties`, `AppFilesProperties`, and `SubscriptionExpirationJob`.

`./gradlew bootRun` does not load a `.env` file. Nothing in the build depends on a dotenv library. A `.env` is applied only when Compose is started with `env_file` (`docker-compose.prod.yml` and `docker-compose.prod.full.yml`). Export variables in the shell, or set `environment:` in Compose.

The default profile is `dev` (`SPRING_PROFILES_ACTIVE` defaults to `dev` in `application.yml`).

Environment variables override YAML, including literals in `application-prod.yml`. A `${NAME:default}` placeholder is a second way to read the same variable, and only when that placeholder is still the active value.

## Datasource

The JDBC URL is only `spring.datasource.url`.

| Source | URL it uses |
| --- | --- |
| `application.yml` | `${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/ecom360}` |
| `application-prod.yml` | `${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/neondb}` |
| `application-test.yml` | `${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/ecom360_test}` |
| Username / password | `${DB_USERNAME:postgres}` / `${DB_PASSWORD:postgres}` |

`DB_HOST`, `DB_PORT`, and `DB_NAME` are not placeholders in those URLs. Exporting them does not move the API off `localhost`.

`docker-compose.yml` sets `DB_HOST=postgres` and does not set `SPRING_DATASOURCE_URL`. The API container therefore opens `jdbc:postgresql://localhost:5432/ecom360` inside its own network namespace, not the `postgres` service. Startup fails when Hikari cannot connect, and the image healthcheck (`/actuator/health/liveness` on port 8080) never goes green.

`docker-compose.prod.full.yml` does set `SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/${DB_NAME}`. Its comment that the prod profile forces SSL is not what `application-prod.yml` does: no `sslmode` is added unless the URL contains it.

Point the API at the Compose database:

```yaml
# docker-compose.yml, api.environment
SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/ecom360
```

On the host, with Postgres published on `localhost:5432`, the YAML default URL is already correct. To point elsewhere:

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/ecom360 \
  DB_USERNAME=postgres \
  DB_PASSWORD=postgres \
  ./gradlew bootRun
```

A commented hosted JDBC URL remains above the localhost default in `application.yml`. Leave it commented. Pass `SPRING_DATASOURCE_URL` instead.

### Flyway versus Hibernate

| Runner | When it migrates | Notes |
| --- | --- | --- |
| App Flyway | `dev` and `test` (base `enabled: true`) | `classpath:db/migration`, `baseline-on-migrate: true`, `out-of-order: true`, `validate-on-migrate: true` |
| App Flyway in `prod` | Off (`spring.flyway.enabled: false`) | `clean-disabled: true`. Prod does not migrate on boot. |
| Gradle `flywayMigrate` | When invoked | URL from `-P`, not from the environment |

`spring.jpa.hibernate.ddl-auto` is `update` in the base file and no profile overrides it. In `dev`, Flyway runs and then Hibernate alters tables to match entities. In `prod`, Flyway is off and Hibernate `update` still runs, so a prod boot can change the schema without a migration file.

Gradle Flyway (`build.gradle.kts`) defaults to `localhost:5432/ecom360` with user `postgres`. It reads **project** properties (`-P` or `gradle.properties`), not `DB_HOST` in the environment. `ORG_GRADLE_PROJECT_DB_HOST` would count; a plain `DB_HOST=...` does not. `outOfOrder` and `baselineOnMigrate` are not set on the plugin (Flyway defaults: both false). `cleanDisabled` is false.

`V8.1__seed_business_user.sql` is the only dotted version (latest file is `V61`). The app can apply it after higher versions because `out-of-order` is true. `./gradlew flywayMigrate` will not, on a database that already recorded a later version.

```bash
./gradlew flywayMigrate -PDB_HOST=localhost -PDB_NAME=ecom360 -PDB_USERNAME=postgres -PDB_PASSWORD=postgres
./gradlew flywayReload   # flywayClean + flywayMigrate; wipes the Gradle URL
```

Do not point the Gradle plugin at a shared database. `flywayReload` drops it.

## Profiles

| | `dev` (default) | `test` | `prod` |
| --- | --- | --- | --- |
| Server port | `8080`, or `SERVER_PORT` | `0` (random) | YAML `8090`, unless `SERVER_PORT` is set |
| Actuator | Same port. Exposure `*`. Health details always. | `health` only | Management port `8081`. Exposure `health,info,metrics,prometheus,caches`. Details `when_authorized`. |
| Swagger | Hardcoded on | Hardcoded off | Hardcoded off |
| Access token | `${JWT_EXPIRATION_MS:86400000}` (24h) | 60s | YAML `3600000` (1h), unless `JWT_EXPIRATION_MS` is set |
| Refresh token | `${JWT_REFRESH_EXPIRATION_MS:604800000}` (7d) | 120s | YAML `86400000` (24h), unless `JWT_REFRESH_EXPIRATION_MS` is set |
| JWT secret | `${JWT_SECRET:<dev default>}` | Fixed test secret | `${JWT_SECRET}` with no default. Missing variable fails startup. |
| Mail host | `${MAIL_HOST:maildev}` | Inherited default `maildev` | `${MAIL_HOST:}` (empty when unset) |
| CORS origins | `http://localhost:5173`, `:5174`, `http://127.0.0.1:5173`, unless `CORS_ALLOWED_ORIGINS` is set | Base default `*` (test YAML does not override) | `${CORS_ALLOWED_ORIGINS}` with no default. Missing variable fails startup. |
| Error bodies | Stack traces when `?trace=true` | Base rules | `include-message`, binding errors, and stack traces `never` |
| Logs | Coloured console, MDC `requestId` (`logback-spring.xml`) | WARN console, `com.ecom360` INFO | JSON stdout plus `./logs/ecom360-api.log` (100MB, 30 days, 3GB cap) |

`application-prod.yml` also sets a console pattern under `logging.pattern`. `logback-spring.xml` is what prod uses, so that pattern is not the prod format.

`.env.example` sets `SWAGGER_ENABLED=false`, `JWT_EXPIRATION_MS=3600000`, and `SERVER_PORT=8080`. Those names only work where the YAML still contains the matching placeholder:

- `SWAGGER_ENABLED` is read only from the base file's `${SWAGGER_ENABLED:true}`. `dev` and `prod` replace `springdoc.*.enabled` with literals, so the variable is ignored. The default profile is `dev`, which leaves Swagger on. To force it off, set `SPRINGDOC_API_DOCS_ENABLED=false` and `SPRINGDOC_SWAGGER_UI_ENABLED=false`, or run with the `prod` profile.
- `JWT_EXPIRATION_MS` works in `dev`. In `prod` the YAML literal applies when the variable is unset; when it is set, the environment wins.
- `SERVER_PORT=8080` from a prod `.env` overrides YAML port `8090`. Actuator stays on `8081`. Compose healthchecks and the Dockerfile `HEALTHCHECK` call `http://localhost:8080/actuator/health/liveness`. That path is empty when actuator has moved to `8081`, and it is also empty when the app is actually listening on `8090`.

Prod error `include-message: never` means clients do not see the exception text that `dev` returns.

## Cache settings that YAML does not control

`CacheConfig` defines the `CacheManager` bean: Caffeine, maximum 1,000 entries, expire after write 10 minutes, stats on. `setCacheNames` fixes the names to `plans`, `featureFlags`, `platformConfig`, `categories`, `stores` and turns off dynamic caches.

`spring.cache.caffeine.spec` in `application.yml` (500 entries, 600s) and the prod override (2,000 entries, 300s) are not consulted. `application-test.yml` sets `spring.cache.type: none`; the explicit bean still caches.

`@Cacheable` / `@CacheEvict` on `main` use only `categories`, `plans`, and `stores` (`CachedLookups`). `featureFlags` and `platformConfig` are registered and unused. Role permission codes sit in `CachedRolePermissions`, a `ConcurrentHashMap` with no TTL, evicted by `evict(roleId)`.

## Mail

`EmailService` sends when a `JavaMailSender` bean exists. On any send exception it logs `Failed to send email to …` and then the full body. The `Email (SMTP not configured)` line runs only when the bean is absent.

The bean is created when `spring.mail.host` is present. The non-prod default host is the hostname `maildev`, so the bean exists even if Maildev is down, and the failure path logs the message. That hostname resolves for the Compose `api` service (`MAIL_HOST=maildev`, port `1025`, UI on `http://localhost:1080`). It does not resolve for `./gradlew bootRun` on the host. Use:

```bash
MAIL_HOST=localhost MAIL_PORT=1025 ./gradlew bootRun
```

Prod sets the host to an empty value when `MAIL_HOST` is unset. The property is still present, so the sender bean is still created and a failed send is logged the same way. Links in the body use `APP_URL` (default `http://localhost:5173`) via `app.url`.

## HTTP surface tied to config

Anonymous paths in `SecurityConfig` include `/actuator/health`, `/actuator/health/**`, and `/actuator/info`. Other actuator endpoints (metrics, prometheus, caches, env) require a JWT even when `dev` exposes them. Admin paths require `ROLE_PLATFORM_ADMIN`.

Dev CORS is not `*`. An origin other than the three Vite URLs above is rejected until `CORS_ALLOWED_ORIGINS` is set. Origins are split on comma and not trimmed; a space after a comma will not match the browser origin. `allowCredentials` is true whenever the origins value is not exactly `*`.

Jackson (`application.yml`): unknown JSON properties are ignored, null fields are omitted, dates are ISO-8601 strings, timezone UTC.

Multipart limits: file 8MB, request 10MB. Logo and product-image directories:

| Variable | Default |
| --- | --- |
| `BUSINESS_LOGOS_DIR` | `./data/uploads/business-logos` |
| `PRODUCT_IMAGES_DIR` | `./data/uploads/product-images` |

The image sets both to `/app/data/uploads/...`. Compose files do not mount that directory.

OpenAPI `info.version` is the literal `1.0.0` in `OpenApiConfig`. The Gradle project version is `1.8.1+20262707`. Swagger UI is `/swagger-ui.html`; the document is `/api-docs`. Both are anonymous when Swagger is enabled.

Subscription expiration is scheduled with `${app.subscription.expiration-cron:0 0 2 * * ?}` (`SUBSCRIPTION_EXPIRATION_CRON`, six-field cron, default 02:00).

## Tests and the quality gate

```bash
./gradlew test
./gradlew qualityGate   # spotlessCheck, compileJava, test, JaCoCo report, coverage rule
```

The only test on `main` is `NavigationPermissionRulesTest`. It does not start Spring, Flyway, or Testcontainers. `application-test.yml` and the Testcontainers dependencies are unused by that test.

CI (`.github/workflows/ci.yml`) still starts Postgres 16 and exports `DB_HOST` / `SPRING_PROFILES_ACTIVE=test` for `./gradlew test`. Those variables do not affect this test. The workflow comment that tests use Testcontainers describes the classpath, not the current test.

JaCoCo's HTML report excludes `**/dto/**`, `**/config/**`, and `Ecom360Application`. `jacocoTestCoverageVerification` does not use those excludes and requires 50% coverage of the main classes. `qualityGate` depends on that check. The current test does not cover the application, so the coverage rule fails.

## Troubleshooting

| What you see | Cause |
| --- | --- |
| Compose API exits; connection to `localhost:5432` refused | `DB_HOST=postgres` is ignored. Set `SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/ecom360`. |
| `DB_HOST` exported, bootRun still uses localhost | Same binding. Set `SPRING_DATASOURCE_URL`. |
| `./gradlew flywayMigrate` ignores `DB_HOST` in the shell | Pass `-PDB_HOST=…` (and `-PDB_PORT`, `-PDB_NAME`, `-PDB_USERNAME`, `-PDB_PASSWORD`). |
| Flyway refuses `V8.1` from Gradle, app boot applies it | Plugin `outOfOrder` is false; the app's is true. |
| Password-reset mail never appears in Maildev from bootRun | Host default `maildev` is a Compose DNS name. Set `MAIL_HOST=localhost` and `MAIL_PORT=1025`, or read the logged body. |
| `SWAGGER_ENABLED=false` and Swagger still loads | Active profile is `dev`, which hardcodes Swagger on. |
| Browser on port 3000 gets a CORS error locally | Dev allowlist is Vite's 5173/5174 only. |
| `/actuator/metrics` is 401 while `/actuator/health` is 200 | Only health and info are public. |
| Prod-profile container is unhealthy on port 8080 | App port and management port diverged (8090 vs 8081, or 8080 vs 8081). Probe `/actuator/health/liveness` on the management port. |
| Prod schema gained a column with no new `Vxx` file | `ddl-auto: update` is still on, and prod Flyway is off. |

## Codepaths

- `src/main/resources/application.yml`
- `src/main/resources/application-dev.yml`
- `src/main/resources/application-prod.yml`
- `src/main/resources/application-test.yml`
- `src/main/resources/logback-spring.xml`
- `src/main/java/com/ecom360/Ecom360Application.java`
- `shared/infrastructure/config/CacheConfig.java`
- `shared/infrastructure/cache/CachedLookups.java`
- `identity/application/service/CachedRolePermissions.java`
- `shared/infrastructure/mail/EmailService.java`
- `identity/infrastructure/security/SecurityConfig.java`
- `identity/infrastructure/security/JwtProperties.java`
- `shared/infrastructure/config/CorsProperties.java`
- `shared/infrastructure/config/AppFilesProperties.java`
- `shared/infrastructure/config/OpenApiConfig.java`
- `tenant/application/job/SubscriptionExpirationJob.java`
- `docker-compose.yml`, `docker-compose.prod.yml`, `docker-compose.prod.full.yml`, `Dockerfile`
- `build.gradle.kts` (Flyway plugin and `qualityGate`)
- `.github/workflows/ci.yml`
