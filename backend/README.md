# CUN Backend

Spring Boot application. At this stage it connects to PostgreSQL, runs the migrations, answers a health check, registers customers, logs them in and out, sends links for a new password, and denies everything else.

## Commands

From the repository root, in PowerShell. Activate the tools once per window ([setup](../docs/DEVELOPMENT_ENVIRONMENT.md)):

```powershell
. .\scripts\activate-dev.ps1
cd backend
```

| Task | Command |
|---|---|
| Everything: build, all tests, formatting. Needs Docker | `.\mvnw.cmd verify` |
| Fast tests, without Docker | `.\mvnw.cmd test` |
| One fast test class | `.\mvnw.cmd test "-Dtest=SecurityBaselineTests"` |
| Only the tests with PostgreSQL | `.\mvnw.cmd verify "-Dtest=NoTest" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Also test the Compose setup | `pwsh -File ..\scripts\test-database.ps1` |
| Fix formatting | `.\mvnw.cmd spotless:apply` |
| Run; [start the database](../infrastructure/README.md) first | `.\mvnw.cmd spring-boot:run` |
| Check health, in a second window | `curl.exe -i http://localhost:8080/api/actuator/health` |
| Stop | `Ctrl+C` in the window where it runs |

On Linux and macOS use `./mvnw`. Health answers `200` with `{"status":"UP"}`, or `503` with
`{"status":"DOWN"}` while the database is unreachable; it never says why. Details are in the log. Any other `GET` answers `401`.
`POST`, `PUT`, `PATCH` and `DELETE` answer `403` without a CSRF token. Both use the [error format](../docs/API_CONTRACT.md#errors).

## Registration

`POST /api/v1/auth/register` is open to everybody, but needs a CSRF token, which any `GET` puts into a cookie. Try it in PowerShell with made-up data, while the backend runs:

```powershell
$page = Invoke-WebRequest http://localhost:8080/api/v1/auth/me -SessionVariable guest -SkipHttpErrorCheck
```

```powershell
$token = $guest.Cookies.GetCookies('http://localhost:8080')['XSRF-TOKEN'].Value
```

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/auth/register -Method Post -WebSession $guest -Headers @{ 'X-XSRF-TOKEN' = $token } -ContentType application/json -Body '{"email":"an@example.com","password":"violet-kettle-on-a-boat","displayName":"An"}'
```

The first request gives 401, which is normal for a guest. After 10 valid registrations in one hour from one address the answer is 429, also in development; the counts are in the table `auth_throttle`.

| Setting | Default | Meaning |
|---|---|---|
| `cun.identity.registrations-per-address.attempts`, `.window` | `10`, `1h` | Valid registrations per address |
| `cun.identity.password-hashing.parallel` | Number of processors | bcrypt calculations at once |
| `cun.identity.password-hashing.max-wait` | `2s` | Then 429 with `Retry-After: 5` |
| `server.forward-headers-strategy` | `none` | `native` only behind nginx ([why](../docs/SECURITY.md#6-implemented-baseline)) |

Rules, order and reasons: [M2_PLAN.md](../docs/M2_PLAN.md#registration).

## Login

Continue in the same window after the registration above:

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/auth/login -Method Post -WebSession $guest -Headers @{ 'X-XSRF-TOKEN' = $token } -ContentType application/json -Body '{"email":"an@example.com","password":"violet-kettle-on-a-boat"}'
```

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/auth/me -WebSession $guest
```

Login removes the CSRF token, and the second request brings a new one. Read `$token` again before the logout:

```powershell
$token = $guest.Cookies.GetCookies('http://localhost:8080')['XSRF-TOKEN'].Value
```

```powershell
Invoke-WebRequest http://localhost:8080/api/v1/auth/logout -Method Post -WebSession $guest -Headers @{ 'X-XSRF-TOKEN' = $token }
```

| Setting | Default | Meaning |
|---|---|---|
| `cun.identity.failed-logins.per-account-and-address` | `5` in `15m` | Wrong passwords for one account from one address |
| `cun.identity.failed-logins.per-account` | `20` in `1h` | Wrong passwords for one account |
| `cun.identity.failed-logins.per-address` | `100` in `1h` | Wrong passwords from one address |
| `spring.session.timeout` | `30m` | End without a request |
| `cun.identity.session-max-age` | `12h` | End after the login, however active |
| `server.servlet.session.cookie.secure`, `.name` | `true`, `__Host-CUN_SESSION` | Plain HTTP needs the profile `local-http`, which `dev` includes |

Rules and reasons: [M2_PLAN.md](../docs/M2_PLAN.md#4-sessions-and-authorization).

## Password reset

Start Mailpit together with the database ([infrastructure](../infrastructure/README.md#emails)); it shows the email at <http://localhost:8025>. Continue in the same window, with a new `$token` as above:

```powershell
Invoke-WebRequest http://localhost:8080/api/v1/auth/password-reset-requests -Method Post -WebSession $guest -Headers @{ 'X-XSRF-TOKEN' = $token } -ContentType application/json -Body '{"email":"an@example.com"}'
```

The answer is 202 for every address. If no email comes, the log says why. The link opens the page of the frontend. To try the API alone, copy the part after `#token=`:

```powershell
$link = Read-Host 'Token'
```

```powershell
Invoke-WebRequest http://localhost:8080/api/v1/auth/password-resets -Method Post -WebSession $guest -Headers @{ 'X-XSRF-TOKEN' = $token } -ContentType application/json -Body (@{ token = $link; newPassword = 'seven-green-umbrellas' } | ConvertTo-Json)
```

| Setting | Default | Meaning |
|---|---|---|
| `CUN_SMTP_HOST`, `CUN_SMTP_PORT` | empty, `587`; `dev`: Mailpit | Mail server. Each step may take 5 seconds |
| `CUN_MAIL_FROM` | empty | Sender |
| `CUN_SITE_URL` | empty; `dev`: the Vite address | Start of every link: HTTPS, or HTTP on this computer |
| `cun.identity.password-reset.requests-per-address` | `10` in `1h` | Over it: 429 |
| `cun.identity.password-reset.requests-per-account` | `3` in `1h` | Over it: no email, and nobody is told |

Without these settings the application starts with a warning and sends nothing. Login at a mail server and TLS are not set up; that comes with a real provider (OQ-13).
Rules and reasons: [M2_PLAN.md](../docs/M2_PLAN.md#password-reset). The first admin: [infrastructure](../infrastructure/README.md#first-admin).

## API document

[docs/openapi.json](../docs/openapi.json) is generated by a test and compared with the committed file. After a change of an endpoint, run it, review the difference and copy the file:

```powershell
.\mvnw.cmd test "-Dtest=OpenApiDocumentTests"
```

```powershell
Copy-Item target/openapi.json ../docs/openapi.json
```

## Container image

[Dockerfile](Dockerfile) builds the JAR with the Maven Wrapper and packs it with a Java runtime, without tests: PostgreSQL tests need Docker, and the module test reads
`docs/`. **Run `.\mvnw.cmd clean verify` on the same commit first**; CI does both in this order. `clean` matters: `target/` keeps files that you have deleted.

The [complete system](../infrastructure/README.md) uses the image. The container has the same settings as below, but reads the passwords from files. It runs without
root, logs JSON, and on `docker stop` finishes running requests for up to 30 seconds. Exit code 143 is then normal.

A new file in `src/main/resources` must be named in [.dockerignore](.dockerignore), because everything there ends up in the JAR.
A JAR that you build **without** Docker contains every file of that folder, also a forgotten `.env`.

## Tests with PostgreSQL

`verify` starts one PostgreSQL container for all tests tagged `database` and removes it at the end. Image, settings and role script come from
[infrastructure](../infrastructure/README.md), so there is nothing to keep in step. Your development database is not used and may keep running.
**Without Docker, `verify` fails.** It never skips these tests: a green build means that they ran.

To write one, add the tag and take the address from the run:

```java
@Tag("database")
@SpringBootTest
class ProductRepositoryTests {
    @DynamicPropertySource
    static void databaseOfThisRun(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }
}
```

A test that reads the log of the server or changes its settings also gets `@Tag("container")`. `test-database.ps1` leaves it out, because there the server belongs to Compose.

All classes share the database, so a test removes what it creates. The class name must end in `Tests`. A test without the tag that needs a database is refused.

[TestDatabaseGuard](src/test/java/com/cun/fixture/TestDatabaseGuard.java) refuses every database without the random mark of the current run, before Flyway or any
test runs. It enforces this for every application that a test starts, whatever setting chose the address. `mvnw -Pdatabase` is only for
`test-database.ps1` and is refused without it. A test must take its connections from the injected `DataSource` or
from `flyway.getConfiguration().getDataSource()`, never from a configured address such as `spring.datasource.url`: another setting can
override that address, and the guard cannot see a connection that the test opens itself.

## Errors and logs

A controller only throws. The [handler](src/main/java/com/cun/ecommerce/common/GlobalExceptionHandler.java) turns the exception into the
error format and logs it if it is a 5xx. So do not catch, log and throw again: the error would be in the log twice.

To find what happened, search the log for the `requestId` of the error or the header `X-Request-ID`:

```text
INFO ... [6f784401-f482-4e3f-b996-3bf80f566aec] [0b9c1f0e-3a55-4d0c-9a57-6f1f5a1f7c11] ...RequestIdFilter : GET /api/v1/unknown 401 2 ms
```

`spring-boot:run` logs readable text. The packaged JAR logs one JSON object per line, for log collectors.
Threads that the application starts itself have no request ID.

The second value is the correlation ID, in JSON the field `correlationId`. The server creates it. The audit log stores only this one. From an error to its audit entry: search the
log for the request ID, then `audit_log` for the correlation ID of that line.

The log of a 5xx shows classes and code lines, but no exception message, because a message can contain personal data or secrets
([why](../docs/SECURITY.md#6-implemented-baseline)):

```text
ERROR ... [6f784401-...] ...GlobalExceptionHandler : Request failed
com.cun.ecommerce.common.LoggableException: java.lang.IllegalStateException
    at com.cun.ecommerce.order.internal.OrderService.place(OrderService.java:71)
Caused by: com.cun.ecommerce.common.LoggableException: java.sql.SQLException (SQLState 23505)
```

Start with the first line of `com.cun` in the last `Caused by`. [SQLState codes](https://www.postgresql.org/docs/18/errcodes-appendix.html) name the
kind of database error. If that is not enough, reproduce the error in a test, where the original exception is visible.

If an error line has the same request ID as a request line with status 200, the error came after a part of the response was sent. The client
saw a broken connection. For large results, use pages instead of one long response.

In an error of the database, Hibernate's own line names the constraint: `violates unique constraint "user_account_email_key"`. The values are left out on purpose, here and in the log of PostgreSQL. Never pass input to SQL as another type
(`CAST(? AS uuid)`): PostgreSQL quotes it in the log. Convert it in Java first.

To log an exception yourself, use `LoggableException.of(error)`, never the exception or its message. This covers only what
goes through it, so never put a password, token or personal data into any log statement.

## Modules

Each package directly under `com.cun.ecommerce` is a module. `verify` fails when one uses another in a way that
[ARCHITECTURE.md](../docs/ARCHITECTURE.md#checked-by-the-build) does not allow; that section also explains how to add a module and read a failure.
Check only this, in a few seconds: `.\mvnw.cmd test "-Dtest=ModuleArchitectureTests"`.

## Changing an account

`UserAccountRepository` has `insert()` for new accounts and no `save()`. To change the display name, load the account and change it inside one transaction; Hibernate writes it at the end.

Password hash, status, `security_version` and roles are different: Hibernate writes them once and then never again. **A new value in the Java object is ignored without an error**; a changed set of roles fails with `Immutable collection`. Change them with an SQL statement of their own
([rules](../docs/M2_PLAN.md#12-state)). The reason is in [LEARNING_GUIDE.md](../docs/LEARNING_GUIDE.md), section 26.

## Going back to an earlier version

Tried on 2026-12-26 with a disposable database: the version of M1 starts on a database with V2, reports health 200 and leaves tables and data as they are; afterwards the new version starts again without a migration. Flyway only warns that the schema is newer.
This holds because V2 only adds tables. Try it again for each migration that changes existing ones.

## Database settings

| Variable | Default | Meaning |
|---|---|---|
| `CUN_DB_APP_PASSWORD` | None, required | Password of `cun_app`, used for all queries |
| `CUN_DB_MIGRATION_PASSWORD` | None, required | Password of `cun_migration`, used by Flyway at startup |
| `CUN_DB_HOST`, `CUN_DB_PORT` | `localhost`, `5432` | Address of the database |

`spring-boot:run` uses the profile `dev`, which reads them from `infrastructure/.env.backend`. The administrator
password is in another file, which the backend never reads. The packaged JAR reads only environment variables.

## Migrations

Add `src/main/resources/db/migration/V<next number>__<description>.sql`. It runs at the next start. Rules and privileges:
[DATABASE_DESIGN.md](../docs/DATABASE_DESIGN.md#6-migrations). Never edit a merged file, and never change the schema by hand.

## Common problems

| Message | Cause and solution |
|---|---|
| `CUN is built with JDK 21` or `JAVA_HOME ... not defined correctly` | The window is not activated. Run the activation script |
| `Port 8080 was already in use` | Find the process: `Get-NetTCPConnection -LocalPort 8080 -State Listen`. Stop it if it is yours, or start with `$env:SERVER_PORT=8081` |
| `Could not resolve placeholder 'CUN_DB_...'` | The variable is not set. Create `infrastructure/.env.backend`, and start with `spring-boot:run` from this folder |
| `Connection to localhost:5432 refused` | The database is not running, or uses another `CUN_DB_PORT` |
| `password authentication failed` | See [infrastructure/README.md](../infrastructure/README.md#common-problems) |
| `Database test refused` | A test tried to use a database that is not the temporary one. Use `TestDatabase.register`, and remove `SPRING_DATASOURCE_*` and `SPRING_FLYWAY_*` from the window; do not set the identifier by hand |
| `Could not find a valid Docker environment` | Docker is not running. Start it, or run only the fast tests with `.\mvnw.cmd test` |
| `Could not connect to Ryuk` | The build itself runs in a container of Docker Desktop. Set `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal` there |
| `Migration checksum mismatch` | A migration that already ran was edited. Undo the edit and write a new migration |
| `Schema validation: missing table` or `missing column` | An entity has no matching migration |
| `permission denied for table` | The migration of that table does not grant the needed right to `cun_app` |
| `The API has changed` | See [API document](#api-document) |
| `The following files had format violations` | Run `.\mvnw.cmd spotless:apply` |
| `Failed to validate Maven distribution SHA-256` | The download is damaged or was changed. Try again. Do not remove the checksum; if it repeats, find out why |
| `Could not transfer artifact` | No network or a proxy blocks Maven Central |

A warning that Mockito attaches itself as a Java agent is harmless on Java 21. It must be solved before a newer Java version.

## Dependencies

Spring Boot manages the versions. Add a dependency only when code needs it.

| Dependency | Needed now for |
|---|---|
| `starter-webmvc` | HTTP server |
| `starter-security` | Denying requests by default |
| `starter-actuator` | Health check |
| `starter-validation` | Rules on input, reported by the error format |
| `starter-data-jpa` | Connection pool and Hibernate, which compares entities with the tables. First entity: `UserAccount` |
| `starter-flyway`, `flyway-database-postgresql` | Migrations |
| `postgresql` | JDBC driver |
| `starter-webmvc-test` | JUnit, AssertJ, test context and HTTP test client |
| `spring-modulith-core` | Module boundaries, only in tests |
| `swagger-annotations` | Descriptions for the API document |
| `springdoc-openapi-starter-webmvc-api` | Generating the API document, only in tests |
