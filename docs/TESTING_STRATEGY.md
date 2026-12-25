# Testing and Quality Strategy

Status: **planned**, except for the platform tests of M1: security baseline, error format, request ID, logs and module boundaries (`mvnw verify`), and
migrations and privileges (`scripts/test-database.ps1`). The table in section 3 shows when the others start.
The frontend has no automated tests before M1-10; M1-07 was checked by lint, types, build and a browser run with the real backend.
M1-10 must repeat the contract cases of that run as tests: incomplete error, status or request ID that differs, wrong media type, unsafe code, and
health answers whose status contradicts the body.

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
| End to end | A few critical journeys only | Playwright |

Never use H2 instead of PostgreSQL: locking, partial indexes and SQL behaviour differ, and those are exactly what CUN
relies on. Every fixed bug gets a test that failed before the fix; that is the regression suite.

## 2. Required scenarios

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

### Module boundaries

Implemented in M1-06. Static: it reads class files and starts nothing. Each kind of violation has an example in
[com.cun.fixture.modules](../backend/src/test/java/com/cun/fixture/modules), outside the application's packages. A new rule needs an example that breaks it, and the test compares
the **reason** of the failure, not only that something failed.

### Moderation scenarios

Planned tests for [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md). **None has been executed.** Those marked C need real parallel
transactions on PostgreSQL.

| ID | Scenario | Expected |
|---|---|---|
| MS-01 | A seller lists a SUSPENDED product, or sends a status or approved revision in an edit | 409 `PRODUCT_SUSPENDED`; extra fields have no effect; still hidden |
| MS-02 | Admin reinstates an unchanged suspended product; also without a reason, and as a seller | APPROVED with the same revision; 400; 403 |
| MS-03 | Suspended content is changed, then reinstated; then submitted and approved. Also changed and changed back | 409 `REVIEW_REQUIRED`; public only after approval; changing back still needs review |
| MS-04 | Price, stock, SKU, listing and shop status change while PENDING_REVIEW | Revision unchanged; the open approval succeeds |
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
| Dependencies | No known critical or high vulnerability with a fix available, or a documented exception with an end date | M1 |
| API contract | No unexplained difference | M2 |
| Required scenarios | Those of the milestone pass | Each milestone |
| End to end | Journeys pass | M5 onwards |
| Performance and accessibility | NFR-02 and NFR-04 measured | M8 |
| Documentation | Changed behaviour is documented | Every PR |
| Defects | No open critical defect | Every milestone |

Coverage is reported but is not a gate. A percentage shows which lines ran, not whether overselling is prevented.
