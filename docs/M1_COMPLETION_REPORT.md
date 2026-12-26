# M1 Completion Report

Final acceptance of the development foundation, done for M1-09 on 2026-12-26. Progress is recorded in [TASKS.md](TASKS.md); this report records evidence at one point in time and is not updated later.

Words used here: **Verified** means that it was run and seen. **Design** means decided, but not built. **Plan** means intended.

## 1. Executive summary

- **Verified:** a new clone from GitHub, with empty Maven, npm and Node.js folders, was set up, built, tested and started by following the documents. All tests and checks passed.
- **Verified:** `main` cannot receive a pull request while `CI gate` is red.
- Two defects were found and corrected in the pull request of M1-09: two copies of the repository shared one database volume (fixed in M1-09.1 after the review found that instructions alone were not enough), and the backend in development listened on all network addresses.
- M1 contains no business feature. It is a base for development, **not** for production.
- Recommendation: close M1 when the pull request of M1-09 has a green `CI gate`, is reviewed and merged.

## 2. Scope and objectives

Objective from the [roadmap](ROADMAP.md#m1--environment-and-foundation): an empty but real application that builds, tests and runs the same way everywhere. M1 serves NFR-06 (observability) and NFR-08 (maintainability).
Both continue in later milestones. Login, users, business tables, real screens and deployment were never part of M1.

## 3. Architecture at the end of M1

```mermaid
flowchart LR
    B[Browser] -->|127.0.0.1:8088| W[web: nginx and React files]
    W -->|/api| A[backend: Spring Boot]
    A -->|cun_app, cun_migration| D[(db: PostgreSQL)]
    P[Developer tools] -->|127.0.0.1:5432| D
```

nginx has no network connection to the database, and the backend has no port on the computer. The complete design, including parts that do not exist yet, is in [ARCHITECTURE.md](ARCHITECTURE.md).

## 4. Technology and verified versions

| Area | Version used in this acceptance |
|---|---|
| Computer | Windows 11, Docker Engine 28.2.2, Compose 2.37.1, PowerShell 7.7.1, Git 2.49.0 |
| Backend | Java 21.0.13.1, Maven 3.9.16 through the wrapper, Spring Boot 4.2.1, Spring Modulith 2.2.0 |
| Database | PostgreSQL 18.7, Flyway 12.11 |
| Frontend | Node.js 24.24.0, npm 11.21.3, React 19.3, Vite 8.4.6, TypeScript 6.0.3, Vitest 5.1 |
| Entrance | nginx 1.30.9 |

Reasons and compatibility: [TECH_STACK.md](TECH_STACK.md).

## 5. Timeline

| Task | Pull request | Merged as | Date |
|---|---|---|---|
| M1-02 Environment | 1 | `b34180d` | 2026-12-24 |
| M1-01 Conventions | 2 | `8f8acc5` | 2026-12-24 |
| M1-03 Backend | 3 | `29b3b9f` | 2026-12-24 |
| M1-04 Database | 4 | `8d54494` | 2026-12-24 |
| M1-05 Errors, request ID, logs | 5 | `81043e8` | 2026-12-25 |
| M1-06 Module boundaries | 6 | `2663a4f` | 2026-12-25 |
| M1-07 Frontend | 7 | `c96f461` | 2026-12-25 |
| M1-10 Tests | 8 | `db2a3e3` | 2026-12-25 |
| M1-11 Containers | 9 | `2a67f2c` | 2026-12-25 |
| M1-08 CI | 10 | `1af5d8f` | 2026-12-26 |
| M1-09 Final check | The one that adds this report | Open | — |

## 6. Acceptance of the tasks

The criteria are in [M1_PLAN.md](M1_PLAN.md). "Clone" means checked again in the new clone.

| Task | Evidence | Result |
|---|---|---|
| M1-01 | Clone has no changed files after build, tests and start; Gitleaks job green | Verified |
| M1-02 | Clone: activation shows the right versions, a new window is unchanged, 51 checks of `test-activate-dev.ps1` | Verified |
| M1-03 | Clone: build through the wrapper; unknown address gives 401 | Verified |
| M1-04 | Clone: 18 and 10 checks; `cun_app` cannot create a table | Verified |
| M1-05 | Clone: error format with request ID; the same ID in the page, the nginx log and the backend log | Verified |
| M1-06 | Clone: 12 architecture tests, including deliberate violations | Verified |
| M1-07 | Clone: all frontend checks and 23 browser checks | Verified |
| M1-08 | Eight jobs green on `main`; `CI gate` blocks a red pull request | Verified |
| M1-10 | Clone: 133 fast and 69 PostgreSQL tests, 83 frontend tests, none skipped | Verified |
| M1-11 | Clone: 36 and 13 checks; complete system on <http://localhost:8088> | Verified |
| M1-09 | This report | Complete after review and merge |

## 7. Fresh clone

| | |
|---|---|
| Source | GitHub, `main` at `1af5d8ff9da630b4b19f0200cb77d16a2dc65627` |
| Place | A new folder on another drive; no changed, untracked or ignored files at the start |
| Not copied | Settings, passwords, `target`, `node_modules`, `dist`, data |
| Empty at the start | Maven cache, npm cache, folder for Node.js |
| Used from the computer | JDK, `fnm`, Git, PowerShell, Docker Desktop, base images already in Docker |
| Compose project | A name of its own, so that the real development database was never touched |

This was a fresh **repository**, not a fresh **operating system**. Installing the JDK, `fnm` and Docker Desktop was not repeated. CI is the nearest check of an empty computer, but on Linux.

| Step of the documents | Result |
|---|---|
| Local settings and activation | Works. Without the settings the script explains what is missing |
| Install Node.js with `fnm` | Works in an empty folder |
| Create the settings files | Two files, three different random passwords, ignored by Git |
| `mvnw clean verify` | Works; 5 min 41 s including all downloads |
| `npm ci` | 46 s, no reported vulnerability |
| Database, `spring-boot:run`, `npm run dev` | Works; page and API through Vite |
| Complete system with one command | Healthy after 19 s with base images and build cache present |
| Stop | No container left, volume kept |

### Defects and corrections

| # | Found | Correction | Checked again |
|---|---|---|---|
| 1 | Every copy of the repository used the Compose project `cun`. A second copy replaced the container of the first and got `password authentication failed`; `down --volumes` there deleted the data of the first | Fixed in M1-09.1: [each copy has its own persistent identity](../infrastructure/README.md#which-copy-owns-which-data), Compose refuses without it, and the reset checks ownership and asks | Problem repeated with a disposable project, including the loss. Then `test-workspaces.ps1`: 21 checks passed; four copies with one protection removed each failed |
| 2 | `spring-boot:run` listened on all network addresses, although only the public health answer existed | `server.address: localhost` in the profile `dev`, checked by `DevelopmentProfileTests` | Test fails without the setting; port is on `127.0.0.1` only; Vite still reaches it |
| 3 | Outdated statements: required check "not active", image sizes, status of M1 and of the exceptions, one duplicate row | Corrected in the owning documents | Compared with GitHub and Docker |

## 8. Backend and frontend tests

| Check in the clone | Result |
|---|---|
| Fast backend tests | 133 passed, 0 skipped |
| Tests on PostgreSQL | 69 passed, 0 skipped |
| Type check, ESLint, Prettier, production build | Passed |
| Frontend tests | 83 passed |
| Browser, on the complete system | 23 checks: loading, success, both errors, retry, reload, unknown address, focus and keyboard, five widths, accessibility scan (axe), one origin |

The browser checks were a temporary script. Automatic end-to-end tests are planned for M8.

## 9. Infrastructure and security tests

| Suite in the clone | Result |
|---|---|
| `test-database.ps1` | 18 checks passed |
| `test-database-failures.ps1` | 10 cases passed |
| `test-stack.ps1` | 36 checks passed |
| `test-stack-failures.ps1` | 13 cases passed |
| `test-workspaces.ps1`, added by M1-09.1 | 21 checks passed, run in the repository, not in the clone of section 7 |

Seen by hand on the running clone: health 200 with a request ID; unknown API address 401; change without CSRF token 403; `env`, `beans` and `metrics` 401; missing asset 404;
`cun_app` may neither read the migration history nor create a table; only 8088 and 5432 are open, both on `127.0.0.1`; no main process runs as root.

## 10. GitHub Actions and branch protection

| Evidence | Result |
|---|---|
| [CI on `main` after M1-08](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/51916747997) | Success |
| Ruleset *main protection* | Pull request required, `CI gate` from GitHub Actions required, no force-push, no deletion |
| [Pull request 14](https://github.com/Cowboiz/CUN-Ecommerce/pull/14) with [one failing test](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/51917925581) | `CI gate` failed, GitHub reported `BLOCKED` |
| Same pull request [after the correction](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/51918266404) | `CI gate` passed, no longer blocked |
| Afterwards | Closed without merging, branch deleted, `main` unchanged |

GitHub's own state was read; no merge was attempted. After the correction GitHub showed `UNSTABLE` instead of `CLEAN`, because `pre-commit.ci`, which CUN does not use or require, reports an error.

## 11. Vulnerability exceptions

34 exceptions are accepted temporarily for development and CI. The only register is [VULNERABILITY_EXCEPTIONS.md](VULNERABILITY_EXCEPTIONS.md). M1-09 changed no entry, version, checksum or date.
The first end date is 2027-01-31. All must be assessed again before M9.

## 12. Resources

| | Measured |
|---|---|
| Memory without load | Backend 220 MB, database 57 MB, nginx 3 MB |
| Images of CUN | Backend 286 MB, web 21 MB |
| Clone with dependencies and builds | 320 MB, plus 161 MB Maven cache |
| Duration | `test-stack-failures.ps1` 232 s, `test-stack.ps1` 108 s, database suites 80 s and 77 s |

## 13. Known limitations

- No HTTPS, backup, monitoring, Content Security Policy or rate limits. Do not open the system to a network.
- After a database outage the first check can still fail. It happened in 3 of 34 outages; the longest measured recovery was 7 seconds. In two of the three the page was checked only once, so their recovery time is unknown. The backend was not restarted in any of them. The exact cause inside the connection pool was not proven.
- With the variable `COMPOSE_PROJECT_NAME`, `docker compose stop` and `down` act on the project of that name without reading the files of CUN. Nothing in CUN sets it, activation removes it, and the reset script refuses. A direct Docker command can still delete any volume.
- A folder copied together with its ignored `.env*` files has the identity of the original. The scripts refuse there, but plain Compose commands cannot see it.
- Copies share the default ports. To run two at once, change the ports of one.
- `CI gate` does not demand that a branch contains the newest `main`.
- Not checked: a fresh operating system, macOS, ARM, a real screen reader, browsers other than Chrome, load.

## 14. Technical debt

| Debt | Consequence | When |
|---|---|---|
| 34 vulnerability exceptions | CI becomes red at the end dates | Look monthly; assess before M9 |
| No scheduled scan | New vulnerabilities are noticed only with the next pull request | Owner decides |
| Browser checks by hand | Mistakes in layout or real network behaviour can pass CI | M8 |
| `pre-commit.ci` reports an error on each pull request | A red mark that means nothing | Owner removes the app for this repository |
| Proposals 12 and 13 of Dependabot | nginx proposal has no exact version tag and leaves the stable line; Maven proposal has a red check | Review separately |

## 15. Deferred on purpose

Accounts and login (M2), shops and catalog (M3), and everything after them in the [roadmap](ROADMAP.md); Mailpit (M2); end-to-end tests (M8); hosting, HTTPS and backups (M9); Redis and message queues without evidence of a need.

## 16. Readiness for M2

**The foundation is ready; M2 itself is not approved.** Nothing of M2 was built.

| Exists | Where |
|---|---|
| Requirements FR-ID-01 to FR-ID-05 with acceptance criteria | [REQUIREMENTS.md](REQUIREMENTS.md), [REQUIREMENTS_TRACEABILITY.md](REQUIREMENTS_TRACEABILITY.md) |
| Sessions, passwords, reset, roles (Accepted) | [SECURITY.md](SECURITY.md), [ADR-0006](adr/0006-session-authentication.md) |
| Endpoints (Proposed) | [API_CONTRACT.md](API_CONTRACT.md#m2--identity) |
| Tables `user_account`, `user_role`, `address`, `password_reset_token`, sessions | [DATABASE_DESIGN.md](DATABASE_DESIGN.md#2-tables) |
| Screens SF-11 to SF-16 (list only, no detailed design) | [SCREEN_INVENTORY.md](SCREEN_INVENTORY.md) |
| Tests: session change at login, CSRF, isolation of addresses, limits, reuse and expiry of reset links | [ROADMAP.md](ROADMAP.md#m2--identity), [TESTING_STRATEGY.md](TESTING_STRATEGY.md) |

Decisions the owner must make. The proposals are not accepted requirements:

| # | Decision | Proposal | Needed |
|---|---|---|---|
| 1 | Start M2 and its division into tasks | Backend before screens | Before M2 |
| 2 | Spring Session JDBC, Spring Mail and Mailpit (all Proposed) | Accept; they carry out ADR-0006 and FR-ID-05 | Before the first task that uses them |
| 3 | M2 endpoints (Proposed) | Accept as listed | Before the endpoints |
| 4 | Format of Vietnamese addresses | Province, ward, street line as text | Before the address table |
| 5 | Limits for login and registration: numbers are missing. For reset, the limit per IP is missing | Propose numbers with the first security task | Before login |
| 6 | Detailed design of SF-11 to SF-16 | Validate login and registration first | Before any screen |
| 7 | Hibernate can log values such as email addresses in database errors | Switch that logger off and test it | With the first entity |

## 17. Lessons learned

- Instructions do not protect data. The first correction asked people to set a variable in every window; the second made a missing identity an error.
- A clone beside the original finds what CI cannot: CI never has a first copy whose data could be damaged.
- A check that fails once is information. Repeating it showed a rare delay after a database outage, and also that the first script had pressed the button only once.
- A skipped job counts as passed for GitHub, so one gate must judge all others.
- Statements such as "not active yet" become wrong silently. The end of a milestone is a good time to search for them.

More in the [learning guide](LEARNING_GUIDE.md#23-nghiệm-thu-nền-tảng-m1-09).

## 18. Recommendation

Close M1 after: a green `CI gate` for the final revision, the independent review, and the merge by the owner. Then decide the items of section 16. Do not start M2 before that approval.
