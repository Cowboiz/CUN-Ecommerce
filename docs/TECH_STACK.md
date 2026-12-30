# Technology Stack

Versions checked on **2026-12-24** against Maven Central, the npm registry, endoflife.date and official docs.
The owner accepted the technologies on 2026-12-24. **That does not approve each version**: rows below give the proposed
version, and section "Compatibility" separates what was checked from what only an M1 build can prove.

## Backend

| Technology | Version | Status | Why |
|---|---|---|---|
| Java | 21 LTS | Accepted | Baseline from the brief. Spring Boot 4.2 supports Java 17–27. See ADR-0004 for Java 25 |
| Spring Boot | 4.2.x (4.2.1) | Accepted | Newest supported line; 4.0 support ends 2026-12-31, 3.5 already ended |
| Maven Wrapper | 3.3.4 with Maven 3.9.16 | Accepted | Boot needs 3.6.3 or later; wrapper gives everyone the same version and checks its SHA-256 |
| Spring Web MVC, Validation, Data JPA (Hibernate 7.4), Security 7.2 | Managed by Boot | Accepted | Standard, well-documented stack |
| Spring Session JDBC | Managed by Boot (4.2.0) | Accepted | Sessions survive a redeploy without adding Redis |
| Flyway | Managed by Boot (12.11) | Accepted | Versioned schema changes. Do not override with 13.x |
| springdoc-openapi | 3.3.1, only `springdoc-openapi-starter-webmvc-api`, test scope | Accepted | Generates [openapi.json](openapi.json) in a test. Not in the JAR, so there is no documentation page or address that could be public by mistake |
| Swagger annotations | 3.0.0, `swagger-annotations` | Accepted with springdoc | Descriptions on endpoints and types. The only part in the JAR; contains no logic |
| Spring Mail | Managed by Boot (Angus Mail 2.0.5) | Accepted | SMTP is provider-neutral; no vendor library |
| Spring Modulith | 2.2.x (2.2.0), only `spring-modulith-core`, test scope | Accepted | Fails the build on cycles or access to module internals. Not managed by Boot; one artifact needs no BOM |

Do not set versions for anything Spring Boot manages. **Not adopted:** Lombok (records and explicit code are better
for learning), MapStruct (hand-written mapping is enough at this size).

## Database

| Technology | Version | Status | Why |
|---|---|---|---|
| PostgreSQL | 18, image `postgres:18.7-alpine3.25` | Accepted | Mature and supported to 2030-11. Version 19 is only one month old; reconsider after a few minor releases |

## Frontend

| Technology | Version | Status | Responsibility |
|---|---|---|---|
| Node.js | 24 LTS, exact version in `.node-version` | Accepted | Build tool runtime |
| React | 19.3 | Accepted | UI |
| TypeScript | **6.0.3, not 7** | Accepted | `typescript-eslint` 8.77 accepts only versions below 6.1 |
| Vite | 8.4 | Accepted | Dev server and build |
| React Router | 8.5 | Accepted 2026-12-25 | Routing |
| TanStack Query | 5.108 | Accepted 2026-12-25 | Server state: caching, refetching, mutations |
| React Hook Form, Zod, `@hookform/resolvers` | 7.94, 4.6, 7.1, exact pins | Accepted | Forms. `zod/mini` in the mode `jitless`: smaller, and it does not try `new Function`, which the Content Security Policy forbids |
| Tailwind CSS | 4.3 | Accepted 2026-12-25 | Styling, limited to the design tokens |
| `@hey-api/openapi-ts` | 0.99, exact pin | Accepted, development only | Only types from OpenAPI. Still pre-1.0. `overrides` in `package.json` raise three of its own dependencies (`cross-spawn`, `js-yaml`, `semver`), whose pinned versions have known vulnerabilities; the output stays the same. Remove them when a new version no longer pins the old ones. `openapi-typescript` declares TypeScript 5 only |
| Lucide (`lucide-react`) | 1.96 | Accepted 2026-12-25 | Icons, imported one by one |
| Inter (`@fontsource-variable/inter`) | 5.3 | Accepted 2026-12-25 | Self-hosted font with Vietnamese subset |

No global state library: server data belongs to TanStack Query, and little else is shared.
`package.json` names exact versions, and `package-lock.json` those of all indirect packages.

## Testing and quality

| Area | Tools |
|---|---|
| Backend | JUnit 6 and Mockito 5 (both managed by Boot), Spring Boot Test, Testcontainers 2.0 (managed by Boot; only the general module, no PostgreSQL module) |
| Frontend | Vitest 5.1, Testing Library (React 16, user-event 14, jest-dom 8), jsdom 31, MSW 3 |
| Real browser | Playwright 1.66 with the installed Edge or Chrome, axe-core 4.14; no browser is downloaded |
| Static checks | Spotless 3.12 with Palantir Java Format (4 spaces, as in `.editorconfig`), ESLint 10 with `typescript-eslint` and the React Hooks rules, Prettier 3, `tsc` |
| Supply chain | Dependabot, Trivy 0.77.0, Gitleaks 8.30.1. Versions and checksums: `.github/scripts/install-tool.sh` |

The brief lists JUnit 5. Spring Boot 4.2 manages JUnit 6, whose Jupiter programming model is the same, so it is used
instead of forcing an older version.

## Infrastructure

Docker, Docker Compose and GitHub Actions (Accepted); nginx (required by the brief of M1-11 and by ADR 0003). Mailpit 1.35.1 catches email in development (Accepted, owner, 2026-12-28); only its program, in an image without an operating system.

| Base image | Used for |
|---|---|
| `eclipse-temurin:21.0.13.1_2-jdk-alpine-3.24`, `...-jre-alpine-3.24` | Build and run the backend; same Java as in development |
| `node:24.24.0-alpine3.24` | Build the frontend; same version as `.node-version` |
| `nginx:1.30.9-alpine3.24-slim` | Serve the frontend; stable line. Needs 1.29.3 or later for `add_header_inherit` |
| `postgres:18.7-alpine3.25` | Database |

Both final images of CUN also install the fixes that Alpine published since (`apk upgrade`). So a rebuild can contain newer system packages; the version of Java and nginx stays.

Tags name exact versions, never `latest`. Update them together with the versions of the development environment.

## Reviewed updates

Decided by the owner on 2026-12-27, as the review recommended. The versions above stay.

| Update | Decision | Why | Look again |
|---|---|---|---|
| nginx 1.30.9 to 1.31 ([PR 12](https://github.com/Cowboiz/CUN-Ecommerce/pull/12)) | Rejected | 1.31 is the development line. 1.30.9 has the same security fixes of the same day, and CUN needs no new function. The proposed tag has no patch version. 1.31.11 passed all system checks | When a stable 1.32 appears, or a fix is missing in 1.30 |
| Maven 3.9.16 to 3.10.3 ([PR 13](https://github.com/Cowboiz/CUN-Ecommerce/pull/13)) | Deferred | Works, but 3.9 is still maintained and 3.10 changes more than the build tool: the order of all 88 libraries in the class path of the JAR, and requests to other repositories that the POM of Flyway names. The pull request also stores `mvnw.cmd` with CRLF, against `.gitattributes` | When Maven 4.0 is released, because then 3.9 is no longer one of the two maintained lines; or when a security fix exists only in 3.10 |

## Compatibility

| Combination | Verified from published metadata or documentation | Needs the M1 build |
|---|---|---|
| Spring Boot 4.2 and Java 21 | Documentation: Java 17–27 | **Verified** in M1-03: compiled, tested and run on Windows; compiled and tested on Linux |
| Spring Boot 4.2 and Maven 3.9 | Documentation: 3.6.3 or later | **Verified** in M1-03: wrapper build with Maven 3.9.16 |
| Spring Modulith 2.2.0 and Boot 4.2 | Its published POM depends on Boot 4.2.0 and ArchUnit 1.5.1. The compatibility table in its reference does not list 2.2 | **Verified** in M1-06 with Boot 4.2.1: adds 3 test artifacts, changes no other version, finds deliberate violations |
| springdoc 3.3.1 and Boot 4.2 | Its parent POM is Boot 4.2.0 | **Verified** in M2-02 with Boot 4.2.1 and Jackson 3: the document is produced and equals the real answers |
| Security 7.2, JUnit 6 | Versions managed together by Boot 4.2.1 | **Verified** in M1-03: Security 7.2.1, JUnit 6.1.3 |
| Hibernate 7.4, HikariCP 7.1, PostgreSQL JDBC 42.7 | Versions managed together by Boot 4.2.1 | **Verified** in M1-04 with PostgreSQL 18.7: Hibernate 7.4.18, HikariCP 7.1.0, JDBC 42.7.15 |
| Testcontainers 2 | Version managed by Boot 4.2.1; also the latest release | **Verified** in M1-10: 2.0.5 with Docker Engine 28.2 and PostgreSQL 18.7, on Windows and Linux |
| Spring Session JDBC | Version managed by Boot 4.2.1 | **Verified** in M2-03: 4.2.0 with PostgreSQL 18.7, tables from Flyway |
| Flyway 12.11 and PostgreSQL 18 | Not confirmed from documentation | **Verified** in M1-04: migration on PostgreSQL 18.7, no version warning. The fallback to 17 is not needed |
| React 19.3, Vite 8.4, React Router 8.5, TanStack Query 5.108, Tailwind 4.3 | Peer dependency ranges match | **Verified** in M1-07: `npm ci` without peer conflicts, build, and run in Chrome with the real backend |
| React Hook Form 7.94, Zod 4.6, resolvers 7.1, openapi-ts 0.99, Playwright 1.66 | Peer dependency ranges match | **Verified** in M2-08: `npm ci` without peer conflicts, types, build, tests in jsdom and Edge |
| TypeScript 6.0 and `typescript-eslint` 8.77 | Range is below 6.1 | **Verified** in M1-07: lint with type information, type check |
| Vitest 5.1, jsdom 31, MSW 3.0, Testing Library with Vite 8 and React 19 | Peer and Node.js ranges match | **Verified** in M1-10: `npm ci` without peer conflicts, all tests run |

## Optional technologies: not included

| Technology | Condition for adding it |
|---|---|
| Redis | More than one backend instance, or a measured read bottleneck |
| Object storage | Host has no persistent disk, or image volume outgrows it |
| Message queue | Work must survive a restart and cannot use a database table |
| `spring-modulith-docs` | Tried in M1-06: writes PlantUML and AsciiDoc, which GitHub does not display, and brings a diagram library. Reconsider when there are many modules |
| `spring-modulith-starter-core`, event registry | An event must survive a crash. Needs a table and an ADR |
| `eslint-plugin-jsx-a11y` | Its version 6.10.2 accepts ESLint up to 9, CUN uses 10. Until it does, accessibility is checked in the browser |
| Search engine | PostgreSQL search misses NFR-02 or relevance needs |
| Extra monitoring | Logs and Actuator metrics cannot answer an actual incident |

## Developer machine

Setup, isolation from other projects and verification: [DEVELOPMENT_ENVIRONMENT.md](DEVELOPMENT_ENVIRONMENT.md).

## References

- [Spring Boot system requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Spring Boot support dates](https://endoflife.date/spring-boot) · [PostgreSQL support dates](https://endoflife.date/postgresql)
- [Spring Security: CSRF for single-page applications](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)
- [VNPay PAY integration](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html)
