# Testing and Quality Strategy

Status: the foundation of M1 is implemented; [section 4](#4-implemented-test-suites) lists what exists. Sections 1 and 2 also describe tests that come with their features.
The table in section 3 shows when each gate starts.

## 1. Levels

| Level | Tests | Tools |
|---|---|---|
| Unit | Money, commission, state machine, VNPay signature. No Spring, no database | JUnit, Mockito only at real boundaries |
| Repository | Queries, constraints, atomic stock update | Testcontainers with PostgreSQL 18 |
| Integration | Use case through HTTP to a real database, including errors and rollback | Spring Boot Test, Testcontainers |
| Concurrency | Real parallel transactions | Threads released together, Testcontainers |
| Module | No cycles, no access to internals, only allowed dependencies | Spring Modulith and [ModuleRules](ARCHITECTURE.md#checked-by-the-build) |
| API contract | Generated OpenAPI compared with the committed file; frontend client regenerated without differences | springdoc, CI diff |
| Security | Roles, ownership, CSRF, session change on login | Spring Security Test |
| Frontend component | User-visible behaviour, errors, form validation | Vitest, Testing Library, MSW |
| Real browser | Tabs, pages, accessibility, storage and Content Security Policy, against a model of the backend | Playwright, axe |
| End to end | A few critical journeys only | Playwright, in `scripts/test-stack.ps1` |

Never use H2 instead of PostgreSQL: locking, partial indexes and SQL behaviour differ, and those are exactly what CUN
relies on. Every fixed bug gets a test that failed before the fix; that is the regression suite.

## 2. Required scenarios

Planned scenarios for accounts and sessions: ID-01 to ID-30 in [M2_PLAN.md](M2_PLAN.md#10-tests). For shops and the catalog: [M3_PLAN.md](M3_PLAN.md#15-tests): SE-01 to SE-11 and MO-01 passed in the scope of M3-01 ([results](M3_PLAN.md#results-of-m3-01)); SH-01 and DB-01 for shops passed in M3-02 ([results](M3_PLAN.md#results-of-m3-02)); the others are only planned.

| Area | Must be proven |
|---|---|
| Stock | 50 parallel reservations for 10 units: 10 succeed, stock never negative. Two carts holding the same SKUs in opposite order: no deadlock |
| Idempotency | 10 parallel checkouts with one key: 1 order. Same key, other body: 409 |
| Atomicity | Last item of a three-shop checkout is unavailable: no order, reservation or payment remains |
| Snapshots | Edit price, name and commission after ordering: the order is unchanged |
| State machine | Every pair of states: allowed transitions work, all others return 409 |
| Cancellation | Customer cancels while seller confirms: one wins; stock is released at most once |
| Payment | Valid, wrong signature, wrong amount, unknown reference, failed, repeated, 10 parallel copies |
| Payment timing | IPN during expiry; IPN after expiry; two attempts both succeed: correct refund records |
| Lost result | IPN never arrives: query finds success before expiry (paid) and after expiry (refund); VNPay unavailable: order still expires |
| COD | Order, delivery and collection are three facts; collection before delivery or twice is refused |
| Moderation | Scenarios MS-01 to MS-10 below, every pair of states, and every row of the change classification |
| Suspension | An already logged-in seller loses access on the next request; buyers still see their orders |
| Password reset | Reused, expired, replaced and parallel use of a token; same response for unknown email |
| Commission | Boundary and rounding values; rate 0 and 100%; rate change during checkout |
| Isolation | For each seller and customer resource, another user gets 404 for read and write |
| Settlement | Mixed COD and VNPay fixture equals a hand calculation, including rounding |

### Errors and logs

Implemented in M1-05 with [ErrorEndpoints](../backend/src/test/java/com/cun/fixture/ErrorEndpoints.java): endpoints that exist only in tests, with their
own filter chain, so production stays closed. Rules for new tests of errors:

- Compare the **whole** body. A check of single fields does not notice an additional field that reveals something.
- Put a known secret into the request and into the exception, then prove that neither response nor log contains it.
- Use a real server for errors outside controllers. `MockMvc` has no container and never reaches `/error`.
- Logging is set up once per process: a test of the log format needs its own ([SeparateProcess](../backend/src/test/java/com/cun/fixture/SeparateProcess.java)).
- The chain of these endpoints writes the security headers first (`setShouldWriteHeadersEagerly`), the chain of production when the request returns. With a
  `StreamingResponseBody` two threads otherwise change the headers of one response: headers were lost, and at times the connection broke. This is open in Spring
  Security 7.2.1 ([issue 15510](https://github.com/spring-projects/spring-security/issues/15510)). Production streams nothing today. **Before its first streaming endpoint, decide
  this for the chain of production too**, with the owner.

### Module boundaries

Implemented in M1-06. Static: it reads class files and starts nothing. Each kind of violation has an example in
[com.cun.fixture.modules](../backend/src/test/java/com/cun/fixture/modules), outside the application's packages. A new rule needs an example that breaks it, and the test compares
the **reason** of the failure, not only that something failed.

### Moderation scenarios

Planned tests for [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md). **None has been executed.** Those marked C need real parallel
transactions on PostgreSQL.

| ID | Scenario | Expected |
|---|---|---|
| MS-01 | A seller lists a SUSPENDED product, or sends a status or approved revision in an edit. Also each action on an archived product, and an admin's own product (2027-01-01) | 409 `PRODUCT_SUSPENDED`, `PRODUCT_ARCHIVED`, `OWN_SHOP`; extra fields have no effect; still hidden |
| MS-02 | Admin reinstates an unchanged suspended product; also without a reason, and as a seller | APPROVED with the same revision; 400; 403 |
| MS-03 | Suspended content is changed, then reinstated; then submitted and approved. Also changed and changed back | 409 `REVIEW_REQUIRED`; public only after approval; changing back still needs review |
| MS-04 | Price, stock, SKU, listing and shop status change while PENDING_REVIEW | Revision unchanged; `version` raised by all of them except stock; the open approval succeeds |
| MS-05 | Admin opens revision 1; seller withdraws, edits and resubmits; admin approves 1. Also a resubmission without edits | 409 `REVISION_CONFLICT`; without edits the approval succeeds |
| MS-06 | Each material change on an approved, listed product, including alt text, image order and variant image | Hidden from search, detail, shop page, image URL, cart and checkout; an identical save changes nothing |
| MS-07 | New free-text value; renamed value; free text sent with a claim that it is controlled; SKU with other characters | Material; material; classified by the server; 400 |
| MS-08 | New controlled value; new combination of reviewed values; retired value; controlled value renamed to another | Stays public; stays public; refused; material |
| MS-09 | Shop is suspended while the seller is logged in; a product is created at the same time (C); an admin approves a product of that shop | 403 on the next request; nothing public in any case |
| MS-10 | C: approve against edit, approve against suspend, two admins, suspend against checkout, edit against review screen read; many repetitions in both orders | BR-14 always holds; exactly one decision wins; no deadlock; the review screen never mixes two revisions |

The database constraint is tested directly: SQL that sets APPROVED with different revisions must fail. A test also lists all editable fields and
fails when a new one has no classification.

### End-to-end journeys

1. Register, find a product, choose a variant, order by COD, seller confirms and delivers.
2. Checkout across two shops with a fake payment gateway, then success.
3. Shop application, approval, product creation, stock, product review, visible in the storefront.

## 3. Quality gates

A pull request is merged only when all active gates pass.

| Gate | Pass condition | Starts |
|---|---|---|
| Backend build and tests | `./mvnw verify` succeeds, no skipped tests without a linked issue | M1 |
| Frontend build and tests | Type check, tests and build succeed | M1 |
| Formatting and static analysis | No violations | M1 |
| Migrations | Apply to an empty database; Hibernate validation passes | M1 |
| Module boundaries | Modulith verification passes | M1 |
| Secrets | Gitleaks finds nothing | M1 |
| Dependencies and images | No known critical or high vulnerability with a fix available, or a documented [exception](#vulnerabilities) with an end date | M1 |
| API contract | [openapi.json](openapi.json) equals the document generated from the code; real answers match it. Part of the backend tests | M2, active since M2-02 |
| Required scenarios | Those of the milestone pass | Each milestone |
| End to end | Journeys pass | M5 onwards |
| Performance and accessibility | NFR-02 and NFR-04 measured | M8 |
| Documentation | Changed behaviour is documented | Every PR |
| Defects | No open critical defect | Every milestone |

CI runs the gates marked M1 and the API contract on every pull request: [jobs and check names](DEVELOPMENT_WORKFLOW.md#ci).

### Vulnerabilities

Trivy scans the libraries of Maven, also those of tests, the packages of npm, also development ones, and the three images. The policy:

| Finding | Result |
|---|---|
| Critical or high, a fix exists | CI fails |
| Critical or high, no fix yet | Shown in the log, does not fail |
| Medium or low | Counted in the log, does not fail |
| The scan stops, does not list packages that must be there, or does not find an old vulnerable sample | CI fails with "Scan ... is not valid". That is not a finding, but also not a clean result |

When it fails: read the table (package, installed and fixed version). `dependency:tree` in the log, or the tree below an npm result, shows whether CUN names the package itself or another one brings it.
Update the direct dependency. Do not force the version of a transitive one without testing.

**Found is not the same as exploitable.** Trivy compares names and versions. Whether CUN runs the affected code is a separate question, answered for every exception in [VULNERABILITY_EXCEPTIONS.md](VULNERABILITY_EXCEPTIONS.md).

**Exceptions** are in [.github/trivy](../.github/trivy), one file for each scanned target. Now there are 34: 31 for the PostgreSQL image and 3 for libraries of tests. The rules, enforced by `scan-vulnerabilities.sh`:

- An entry names one CVE, the package **with its version**, a reason and an end date. From 00:00 UTC of that date CI fails again. Decide again, do not simply move the date.
- An entry for one file is valid only for the reviewed file. Its SHA-256 is in the `.sha256` file next to the list. Another file, even with the same name and version, stops CI until it is assessed.
- An exception never applies to another target, because each scan gets only its own list.
- Only the owner accepts one, by merging the pull request. It is temporary and for development and CI, not for production: all are assessed again before M9.

`test-exceptions.sh` shows in every CI run, with a made-up project, that invalid, ended and foreign exceptions, a changed file and a broken scanner are refused.

A green check means: no *known* critical or high vulnerability with a fix, apart from the list. It does not mean zero vulnerabilities.

Not covered: Maven plugins, the build stages of the images, the scanners themselves, and mistakes that nobody has reported.

Coverage is not a gate, and is not measured before M8. Line coverage shows which lines ran, branch coverage which decisions went both ways. Neither shows whether
the result was checked, or whether the forbidden case was tried. For that, CUN lists required scenarios and breaks the code on purpose (section 4).

## 4. Implemented test suites

| Suite | Command | Proves | Needs Docker |
|---|---|---|---|
| Fast backend tests | `mvnw test` | Rules, error format, logs, security baseline, module boundaries, and that the guard refuses | No |
| Full backend build | `mvnw verify` | All of the above, then migrations, roles, privileges and Hibernate on PostgreSQL, formatting, the JAR | Yes; fails without it |
| Compose setup | `scripts/test-database.ps1` | What Testcontainers cannot show: Compose files, passwords, port, restart, volume, recovery of the packaged JAR, cleanup. Runs the PostgreSQL tests once on that database | Yes |
| Complete system | `scripts/test-stack.ps1` | What reaches the builds and images, file rights, nginx, networks, passwords, faults and recovery, data after replacing containers. Errors and cut answers through nginx, with a substitute backend. Registration and login through nginx: real and forged addresses, floods, size of the body, cookies, session after a new container, logout, private values in all logs. Password reset with the link from Mailpit, and the command for the first admin with a real terminal | Yes |
| Test of that script | `scripts/test-stack-failures.ps1` | The script notices each of 12 weakened build inputs and file rights, and only that one | Yes |
| Test of the database script | `scripts/test-database-failures.ps1` | The script notices failing and silent Docker commands | Yes |
| Copies of the repository | `scripts/test-workspaces.ps1` | Two copies have their own containers and data; missing or foreign identity and wrong resets are refused; an old copy keeps its database. 21 checks with disposable projects, never `cun` | Yes |
| Frontend | `npm run test:run` | Contract of the API client, session between tabs, screens, routes; broken connections with a real local server | No |
| Frontend in a browser | `npm run test:browser` | Real tabs, accessibility, storage, policy | No; Edge or Chrome |

Run these scripts after a change in `infrastructure/`, a Dockerfile, a migration, a role or the scripts.

**Order for an image:** `mvnw clean verify` and the frontend checks first, then the image build from the same commit, then `test-stack.ps1`. The Dockerfiles run no tests, because PostgreSQL
tests need Docker and the module test needs `docs/`. In CI, the jobs that build images need the test jobs.

 Maven Surefire runs the tests without the tag `database`, Maven Failsafe those with it.

### PostgreSQL in tests

- [TestDatabase](../backend/src/test/java/com/cun/fixture/TestDatabase.java) starts **one** container for the run. One per class would repeat the start for no additional
  proof. The price: tests share the database, so each one removes what it creates, and they do not run in parallel. Tests of real concurrency (M4) use threads inside one test.
- It reads image and settings from `database.yaml` and uses the same `start.sh` and `create-roles.sh`. There is no second description of the roles.
- Spring keeps one application for each combination of test settings until the end of the run. In tests each keeps only one idle connection ([application.yml](../backend/src/test/resources/config/application.yml)); with the usual ten, the last classes got
  "remaining connection slots are reserved", depending on the order of the classes. Repeat such an order with `-Dfailsafe.runOrder=alphabetical`.
- Passwords, port and the identifier of the run are new each time. No container is reused. Testcontainers removes it a few seconds after the end, even if the build is killed.
- The [guard](../backend/src/test/java/com/cun/fixture/TestDatabaseGuard.java) does not know Testcontainers. It has no exception for it: the container gets the mark, and every connection is asked for it.
- [AccountSchemaTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountSchemaTests.java) sends one wrong row for each constraint, removes that constraint in a transaction that is undone, and sends the row again. It must pass then, otherwise the row was wrong for
  another reason. The list of all rights of `cun_app` is in the same class: **a new table must be added there.**
- [StaleAccountTests](../backend/src/test/java/com/cun/ecommerce/identity/StaleAccountTests.java) proves an order of two transactions without waiting: the second one runs on its own connection (`REQUIRES_NEW`) and commits between two lines of the first. Each test also checks that the harmless change was
  written; otherwise "nothing was overwritten" could mean "nothing was saved".
- Searching a log for a made-up value proves something only if the error itself is found there, and if the search fails without the protection. `PersonalDataInLogsTests` does all three.
- [RegistrationTests](../backend/src/test/java/com/cun/ecommerce/identity/RegistrationTests.java) proves parallel requests with threads that start together, moves the start of a window in the database instead of waiting an hour, and restarts the application on the same database. [PasswordHasherTests](../backend/src/test/java/com/cun/ecommerce/identity/internal/application/PasswordHasherTests.java)
  replaces bcrypt by a calculation that waits for the test, so "never more than N at once" does not depend on the speed of the computer.
- [RegistrationRequestTests](../backend/src/test/java/com/cun/ecommerce/identity/RegistrationRequestTests.java) needs no database: an invalid request must end before it. A valid one fails there with 500, which also shows that nothing is registered without counting.
- Next to it lies the database `control` without a mark and with too many rights. After each class, the server log must show no write to it.

### Forgotten files and file rights

`test-stack.ps1 -Part Images` needs about half a minute and starts no system.

- It puts files with a random made-up value next to the sources: `.env`, keys, local settings, also deep inside source folders. Then it looks for the value in the build context, both build stages and both
  final images, and inside the JAR.
- The context must equal the list of source files that Git knows. **A new type of file, such as an image or a second settings file, fails here until `.dockerignore` names it.**
- The scripts delete their containers, volumes and images, but not the build cache of Docker, which grew by several hundred MB in one day of testing. Docker limits it by itself.
- It tries to write to every program file and folder separately. One command for several places would hide a success behind a failure.

### Break it on purpose

A test that cannot fail proves nothing. After changing one of these areas, break the code on a copy, never in a commit, and see the named test fail. Done in M1-10:

| Break | Noticed by |
|---|---|
| Guard accepts any database; tests point at `control`; a test opens the configured address itself | `TestDatabaseIdentityTests`, the guard, `controlDatabaseIsUntouched` |
| `cun_app` may create tables; `V1` is missing | `DatabaseFoundationTests` |
| Forbidden module dependency is not checked | `ModuleArchitectureTests` |
| Client ignores the status, accepts an object with only `code`, puts text into the message | `client.test.ts`, `StatusPage.test.tsx` |
| Retry does nothing; old request ID stays; a busy button can be clicked | `StatusPage.test.tsx`, `Button.test.tsx` |
| Timeout, cancelling or cut connections are not handled | `test/transport` |
| nginx logs the query string, passes on forged headers, answers missing files with the page; backend has a port, runs as root or gets the administrator password (M1-11) | `test-stack.ps1` |
| `.dockerignore` allows folders; one file or folder is writable; the read-only file system is off | `test-stack-failures.ps1`, which repeats this automatically |
| CI does not run a test, a scanner is missing or an exception has expired (M1-08) | `check-tests.ps1`, the scan scripts in `.github/scripts`; `test-exceptions.sh` repeats 16 cases automatically |
| Compose accepts a project without identity file, a default name returns, the reset ignores the typed name or a container of another folder (M1-09) | `test-workspaces.ps1` |
| Either log setting is missing; the application may delete or not change accounts; the email rule is weaker; `security_version` is written back; `toString()` shows an address (M2-01) | `PersonalDataInLogsTests`, `AccountSchemaTests`, `UserAccountRepositoryTests`, `UserAccountTests` |
| Hash, status or `security_version` may be updated by Hibernate; the roles are not immutable; `insert()` merges (M2-01.1) | `StaleAccountTests` |
| Role comes from the client; no length check; account and role without a transaction; no registration limit; the count inside the transaction of the registration; no processor limit; no CSRF check; forged address trusted without a proxy; email in a log line (M2-02) | `RegistrationTests`, `RegistrationRequestTests`, `PasswordPolicyTests`, `PasswordHasherTests`, `SecurityBaselineTests`, `RegistrationPrivacyTests` |
| nginx passes on the forged address or does not limit registrations (M2-02) | `test-stack.ps1` |
| Backend without the size limit, or without counting bodies in chunks (M2-02.1) | `RegistrationRequestTests`, `RegistrationTests` |
| Numbers and booleans accepted as text (M2-02.1) | `RegistrationRequestTests`, `RegistrationTests` |
| Registration sends `Location` (M2-02.1) | `RegistrationTests` |
| A stored hash with an impossible cost is calculated (M2-02.1) | `PasswordHasherTests` |
| nginx without the size limit, or without its own 413 answer (M2-02.1); without the limit for login (M2-03) | `test-stack.ps1` |
| Session is accepted without comparing the version, status or age; the version is read after bcrypt; no second look at the account; the ID of the session stays or only the ID changes; roles come from the session; a database error counts as a guest; no CSRF check; cookies without `Secure`; cookie value decoded from base64; error pages use the session again; an unused event reads the account again (M2-03) | `SessionTests`, `LoginTests` |
| CSRF: cookie compared instead of the token of the session; session without a token treated as a guest; parameter accepted; token cookie not repaired. Late 401 deletes or writes a cookie. Impossible password reaches bcrypt (M2-03.1) | `SessionCsrfTests`, `PasswordHasherTests` |
| One of the three login limits is missing; an attempt is given back in the next window (M2-03) | `FailedLoginLimitTests` |
| No calculation for an unknown account or damaged hash; a password over 72 bytes matches or is accepted; the lock is shown before the password is checked; email in a log line (M2-03) | `PasswordHasherTests`, `LoginTests`, `LoginRequestTests`, `LoginPrivacyTests` |
| Endpoint without a rule, or a rule for `/**`; no role check; role from a header; roles kept in the session; roles that include each other; rules in the wrong order (M2-04) | `EndpointRulesTests`, `RoleTests` |
| Rule of another endpoint is enough; no check of the chosen endpoint, or not for Actuator; method ignored; `?` in a rule (M2-04) | `EndpointAccessTests`, `EndpointRulesTests` |
| Two controller methods for one method and path: no check, only within one handler mapping, or other names of variables count as another path (M2-04) | `UniqueEndpointsTests`, `EndpointRulesTests` |
| Correlation ID from the client, equal to the request ID, new for each dispatch, left on the thread, or missing in the JSON or text log; column with text (M2-04) | `RequestIdFilterTests`, `JsonLogTests`, `AuditTests`, `RoleTests`, `AuditPrivacyTests` |
| `UPDATE` or `DELETE` allowed on `audit_log`; audit with `REQUIRED` or `REQUIRES_NEW`; a failed entry is ignored; a text in an event, also with personal data (M2-04) | `AccountSchemaTests`, `AuditTests`, `AuditEventTests`, `AuditPrivacyTests` |
| Reset link: no expiry, used twice, status not checked or only before the lock, older or other links survive; no new version; no lock of the account; audit entry missing, failure ignored or outside the transaction; no limit per address or account; old counters stay; work or the full line on the thread of the request; no CSRF check (M2-05) | `PasswordResetTests`, `PasswordResetRaceTests`, `ResetLinkWorkerTests`, `PasswordResetRequestTests` |
| Worker for reset links at the stop: finishes the line as before, does not wait for started emails, is not stopped, waits too long (M2-05.1); email before the link is stored, no waiting for a worker that waits for a lock (M2-10) | `ResetLinkWorkerShutdownTests`, `PasswordResetShutdownTests` |
| The rows are not locked any more when the test of a held lock looks at them (M2-10.1) | `PasswordResetShutdownTests`: a second connection asks with `NOWAIT` |
| Session store hides an error of the database, so somebody who is logged in counts as a guest (M2-10) | `test-stack.ps1` |
| First admin: no advisory lock, no password or email proof, code never expires or can be guessed without end, any confirmation, version not compared, bean in the web application, pipe accepted as a terminal (M2-05) | `FirstAdminCommandTests`, `CommandTests`, `CommandLineTests` |
| Level of the mail library not fixed; exception of the mail server logged with its message; hash of a token in a log line (M2-05) | `PasswordResetPrivacyTests` |
| nginx without the limits for the reset; Mailpit answers foreign host names; nginx can reach the emails (M2-05) | `test-stack.ps1` |
| Password change: version not compared in the transaction or not raised; open links survive; audit entry outside the transaction; current version read for the new session; CSRF token or time of the login wrong in it; no RL-7 (M2-06) | `PasswordChangeTests` |
| Addresses: no owner when reading, changing or deleting; no limit; no lock of the account; no unique index for the default (M2-06) | `AddressTests`, `AccountSchemaTests` |
| Password or address in a log line (M2-06) | `AccountPrivacyTests` |
| 23 faults in logs, audit, rights, input and the tests themselves (M2-07) | [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md#7-deliberate-faults) |
| Rights on `user_account`: right on the table not revoked, only columns revoked, `email` granted, `security_version` forgotten (M2-07.2) | `AccountSchemaTests`; the last one also by `PasswordChangeTests`, `PasswordResetTests`, `FirstAdminCommandTests` |
| Password change without the lock, or the lock free before `GET /auth/me`, or none at all; work not bound to the account; late answer accepted; private cache kept; private query past the coordinator; page does not follow a new session (M2-09) | `coordinator.test.ts`, `account.test.tsx`, `accounts.spec.ts` |
| Form of A stays for B; late answer written into the cache of B; result of A told to B; waiting change sent in the new session (M2-09.1) | `account.test.tsx`, `accounts.spec.ts` |
| `POST` of an address repeated after a lost answer; changed address overwritten; form in the storage; no route guard; 73 bytes; focus taken twice; refused logout hidden in the menu (M2-09) | `account.test.tsx`, `schemas.test.ts`, `newPassword.test.ts`, `pages.spec.ts` |
| SELLER without comparing the grant, only "yes or no", or by comparing times; password change reads the new grant; open session gets the missing grant; grant in a log line (M3-01) | `SellerGrantTests` |
| Grant in `toString()` (M3-01) | `AccountRightsTests`, `AccountSessionTests` |
| Check without a lock; `FOR SHARE` made stronger later (`40P01`); higher ID first, or the order of Java; error of the database counts as a yes; role granted without the lock (M3-01) | `IdentityApiTests` |
| Another module uses a repository of `identity` (M3-01) | `ModuleArchitectureTests` |
| nginx without the limit for the body of the whole API (M3-01) | `test-stack.ps1` |
| Two shops for one account: no unique key (M3-02) | `ShopSchemaTests`, `ShopRaceTests` |
| Right to change the owner; right to change or delete the history; no limit in the table (M3-02) | `ShopSchemaTests`, the rights also by `AccountSchemaTests` |
| Shop read without its owner; application in every state; revision stays; no history, or only after the commit; SELLER with the application; client chooses state or owner; no limit in the request (M3-02) | `ShopTests` |
| Account not asked again in the transaction (M3-02) | `OwnShopServiceTests` |
| Shop not locked when a rejected one applies again (M3-02) | `ShopRaceTests` |
| State of a test is not removed; a test forgets to announce a request | `test/setup.test.tsx`, `test/setup.ts` |

Delete `backend/target/classes` when a file is removed: Maven keeps the old copy, and the build stays green.

### Tests in a real browser

`npm run test:browser` in `frontend` builds the application and serves it with the policy from `nginx.conf` and a [model of the backend](../frontend/test/fakeBackend.ts). The model follows the rules for sessions and CSRF tokens, and a test can
stop it at any point, so the order of answers is chosen and not a matter of luck. That the real backend follows the same rules is proven by its own tests and by the two journeys in `scripts/test-stack.ps1` (`browser/system.spec.ts`, `browser/accounts.spec.ts`).

- Edge on Windows, Chrome elsewhere, or the one named in `CUN_BROWSER`. Without a browser the tests fail; they are never skipped.
- Each page in each state is checked at 1280, 1024, 768, 360 and 320 px (320 px is 640 px with 200 % zoom): axe, no horizontal scrolling, targets of 44 px. `CUN_PICTURES=<folder>` also saves pictures.
- Every test fails on an error in the console, a blocked resource or a request to another host.
- After a click on a link, wait for the heading of the new page before typing. The old page stays for some milliseconds, and its fields can have the same names: this made the journey fail in CI and not on Windows (M2-08).
- `accounts.spec.ts` has two tabs and two accounts, and a [proxy](../frontend/browser/delayingProxy.ts) that holds back one request or answer. The proxy stands outside of the application, so the product has no switch for tests. `npm run test:browser` runs it with the model, which only proves that the test works; the evidence is the run with the real backend in `scripts/test-stack.ps1`.
- A value in a field is no text: `getByText` and `toContainText` do not see it. Read `value`, or check that the field has left the document (M2-09.1).
- The last state hides what was wrong for a moment. Whoever claims that something was never shown must look after every change, and must prove that it looked (M2-09.1).
- A model can be wrong. That of the backend deleted a cookie that the real one keeps; the two-tab journey failed because of it (M2-09).
- axe finds only a part of the problems. A screen reader has not been tried.

### Browser checklist

jsdom has no layout, no real network stack and no screen reader. What `npm run test:browser` does not cover, check by hand after a change of client, proxy, theme or page.
Start the database, `mvnw spring-boot:run` and `npm run dev`; repeat the first two with the complete system on <http://localhost:8088>.

1. `/status` shows "Backend đang hoạt động" and a request ID, and the same ID is in the log of the backend.
2. `/`, an unknown address and reloading `/status` work.
3. Stop the database: "Backend chưa sẵn sàng" with a request ID. Start it: the button recovers.
4. Stop the backend: "Không kết nối được backend" without a request ID. Start it: the button recovers.
5. Widths 375, 768 and 1280: no horizontal scrolling, nothing is cut.
6. Only with the keyboard: every control is reachable, the focus ring is visible at once, and the button keeps the focus after a check.
7. axe reports no violation; the console shows no error.
8. `dist/` contains no source map, no test code and no `mockServiceWorker.js`.
