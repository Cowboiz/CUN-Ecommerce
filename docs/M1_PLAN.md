# M1 Plan: Environment and Foundation

Status: M1 was approved by the owner on 2026-12-24; each task still starts only when the owner asks for it. Scope and purpose are in
[ROADMAP.md](ROADMAP.md#m1--environment-and-foundation); progress is recorded only in [TASKS.md](TASKS.md).

M1 contains no business feature. Commands are for PowerShell from the repository root, in a window activated as described in
[DEVELOPMENT_ENVIRONMENT.md](DEVELOPMENT_ENVIRONMENT.md). All were run; the results are in the [M1 report](M1_COMPLETION_REPORT.md).

## Order

```mermaid
flowchart LR
    T1[M1-01 Repository] --> T3[M1-03 Backend]
    T2[M1-02 Environment] --> T3
    T1 --> T7[M1-07 Frontend]
    T2 --> T7
    T3 --> T4[M1-04 Database]
    T3 --> T5[M1-05 Web basics]
    T3 --> T6[M1-06 Modules]
    T4 --> T10[M1-10 Test infrastructure]
    T7 --> T10
    T5 --> T11[M1-11 Containers]
    T10 --> T11
    T6 --> T8[M1-08 CI]
    T11 --> T8
    T8 --> T9[M1-09 Final check]
```

Rollback for every code task: revert its pull request. Only differences are listed below.

## Environment preparation

### M1-02 Isolated tools

| | |
|---|---|
| Prerequisites | None |
| Work | JDK 21 and Node.js 24 in their own folders, activation script, local settings, Docker Desktop started by the owner |
| Accept when | An **activated** window shows Java 21, `javac` 21 and the Node.js version in `.node-version`; a new window still shows the earlier versions; global settings are unchanged; Docker reports a server version |
| Verify | [Table of checks](DEVELOPMENT_ENVIRONMENT.md#verify); `docker version`; `docker run --rm hello-world` |
| Rollback | Delete the new folders and the local settings file. Existing JDK and Node.js installations are never replaced |

### M1-01 Repository conventions

| | |
|---|---|
| Prerequisites | M0 baseline commit |
| Work | `.editorconfig`, pull request template, narrow Gitleaks exception for the known false positive. (`.gitignore` and `.gitattributes` were completed in M0) |
| Accept when | Editor and Git agree on UTF-8 and line endings; Gitleaks reports nothing, but still finds other made-up secrets in the same file |
| Verify | `git ls-files --eol` shows `i/lf` for text files; `gitleaks git . --redact` |

## Backend foundation

### M1-03 Spring Boot skeleton

| | |
|---|---|
| Prerequisites | M1-01, M1-02 |
| Work | Maven Wrapper, Spring Boot 4.2.x, Java 21, Spotless, base package, deny-by-default security with only `/api/actuator/health` public. No profile files yet: nothing differs between environments, and tests prove that no profile opens an endpoint |
| Accept when | Builds without a global Maven; an unknown URL without login returns 401; no generated default password is used |
| Verify | `cd backend; .\mvnw.cmd verify`; `.\mvnw.cmd dependency:tree` compared with [TECH_STACK.md](TECH_STACK.md#compatibility) |
| Risk | A library does not work with Boot 4.2: record it, then choose another version or the fallback in the ADR |

### M1-05 Web basics

| | |
|---|---|
| Prerequisites | M1-03 |
| Work | Problem response with `code` and `requestId`, request ID filter, JSON logs. The 401 and 403 of the filter chain get the same format; health exists since M1-03 |
| Accept when | Validation, unknown URL and unexpected errors follow [API_CONTRACT.md](API_CONTRACT.md#errors) and reveal no stack trace; the same request ID is in response and log |
| Verify | `.\mvnw.cmd verify`; `pwsh -File scripts/test-database.ps1`; with the application running, `curl.exe -i http://localhost:8080/api/v1/unknown` |
| Rollback | Revert the pull request; no data or setting changes |

## Database and migration foundation

### M1-04 PostgreSQL and Flyway

| | |
|---|---|
| Prerequisites | M1-03, Docker running |
| Work | PostgreSQL 18 in Compose with a named volume, example settings files, separate migration and application users, first migration that sets default privileges, Hibernate `validate` |
| Accept when | Migration works on an empty database and does nothing the second time; the application user cannot create a table |
| Verify | `pwsh -File scripts/test-database.ps1`, which does all of this on a temporary database. `scripts/test-database-failures.ps1` shows that it notices failures. `mvnw -Pdatabase verify` alone must be refused |
| Risk | Flyway 12.11 with PostgreSQL 18 was unconfirmed; it works, see TECH_STACK |
| Rollback | Local data may be recreated with [`scripts/reset-database.ps1`](../infrastructure/README.md#empty-the-database). This **deletes the local database** of this copy |

## Module boundary verification

### M1-06 Spring Modulith

| | |
|---|---|
| Prerequisites | M1-03 |
| Work | Verification test over the packages that exist. No empty business modules are created |
| Accept when | The test passes, and fails for a deliberate cycle, for access to an `internal` package and for a dependency that ARCHITECTURE does not allow |
| Verify | `.\mvnw.cmd verify`; the violations are permanent examples in the test sources |
| Risk | Modulith does not fit: use ArchUnit as described in ADR-0007. It fits, see TECH_STACK |
| Rollback | Revert the pull request; production code is unchanged |

Because M1 has almost no modules, test fixtures in the test source tree are used to prove that violations are detected.

## Frontend foundation

### M1-07 React skeleton

| | |
|---|---|
| Prerequisites | M1-01, M1-02 |
| Work | Vite, React 19, TypeScript 6.0 (exact), strict mode, routing, design tokens, Inter font, ESLint, Prettier, `/api` proxy, status page with loading, error and success |
| Accept when | The page shows backend health, and a clear error when the backend is stopped; no raw colours outside the theme file |
| Verify | `cd frontend; npm ci; npm run lint; npm run format:check; npm run build` (includes the type check); then open `/status` with the backend running, with the database stopped, and with the backend stopped |

The status page checks the technical path only. It is not a design for a real screen.

## Testing infrastructure

### M1-10 Tests

| | |
|---|---|
| Prerequisites | M1-04, M1-07 |
| Work | Testcontainers base with PostgreSQL 18, created with the same role script; the tests tagged `database` (M1-04) become part of `verify`; the container setup writes the mark that `TestDatabaseGuard` requires, and the guard stays; separate fast and integration tests, Vitest with Testing Library and MSW. [Who tests what](TESTING_STRATEGY.md#4-implemented-test-suites) |
| Accept when | One integration test uses real PostgreSQL and one component test covers success and failure; both fail when the behaviour is broken |
| Verify | `cd backend; .\mvnw.cmd verify`, which must fail while Docker is off; `cd frontend; npm run test:run`; `pwsh -File scripts/test-database.ps1` and `scripts/test-database-failures.ps1` |

## Docker integration

### M1-11 Containers

| | |
|---|---|
| Prerequisites | M1-05, M1-10 |
| Work | Multi-stage images with non-root users (tests run before, not in the image build: the module test reads `docs/ARCHITECTURE.md`), nginx for static files (unknown paths answer `index.html`, but never under `/api`) and `/api`, health checks, `.dockerignore`, Mailpit deferred to M2 |
| Accept when | One command starts everything on one origin; the database port is reachable only from this computer; images and build stages contain no secrets |
| Verify | `pwsh -File scripts/test-stack.ps1`; `pwsh -File scripts/test-stack-failures.ps1`; `docker compose -f infrastructure/compose.yaml up -d --build --wait`; `curl.exe -i http://localhost:8088/api/actuator/health` |
| Rollback | `docker compose down` keeps data |

## CI configuration

### M1-08 GitHub Actions

| | |
|---|---|
| Prerequisites | M1-06, M1-11; GitHub repository approved and pushed |
| Work | Parallel backend, frontend, secret (with `.gitleaks.toml`), dependency, database, image and system jobs; the jobs that build images start only after the tests of the same commit; read-only token by default; actions pinned to a commit; Dependabot |
| Accept when | All gates marked M1 in [TESTING_STRATEGY.md](TESTING_STRATEGY.md#3-quality-gates) run; a deliberate failing test blocks a pull request |
| Verify | `gh pr checks`. How CI works: [DEVELOPMENT_WORKFLOW.md](DEVELOPMENT_WORKFLOW.md#ci) |
| Rollback | Revert the workflow. Do not disable a gate to merge |

## Final integration and quality gates

### M1-09 Clean clone check

| | |
|---|---|
| Prerequisites | M1-08 |
| Work | README setup steps, compatibility table updated with real results, M1 report |
| Accept when | A new clone in another folder starts by following only README; all M1 gates pass; no critical defect is open |
| Verify | Clone to a temporary folder, then follow README |
| Rollback | None needed; documentation and evidence only |

## Not in M1

Login, users, business tables, real screens, public deployment, Redis, message queues.
