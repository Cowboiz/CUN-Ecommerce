# Implementation Roadmap

Status: **Accepted** scope and order; details of each milestone are confirmed when it starts. Detailed criteria are in [REQUIREMENTS_TRACEABILITY.md](REQUIREMENTS_TRACEABILITY.md).
Progress is tracked in [TASKS.md](TASKS.md).

## Changes from the brief's draft

| Change | Reason |
|---|---|
| Seller onboarding joins the catalog in M3 | A product cannot exist without a shop |
| Inventory moves to M4, before checkout | Checkout is not correct without stock reservation |
| Checkout and orders are together in M5 | Splitting them would leave a cart that leads nowhere |
| Essential admin actions are built with their feature | Shops and products need approval in M3; M7 holds the rest |
| CI, containers and security defaults start in M1 | Adding them late is expensive |

```mermaid
flowchart LR
    M0[M0 Plan] --> M1[M1 Foundation] --> M2[M2 Identity] --> M3[M3 Sellers and catalog]
    M3 --> M4[M4 Inventory and cart] --> M5[M5 Checkout and COD orders]
    M5 --> M6[M6 VNPay] --> M7[M7 Admin and settlement] --> M8[M8 Quality] --> M9[M9 Deployment]
```

**First complete business flow: end of M5** (buy by COD, seller delivers). CUN is a long-term project: the owner decided to
keep the full scope and control complexity through increments, not cuts.

These apply to **every** milestone and are not repeated: gates in
[TESTING_STRATEGY.md](TESTING_STRATEGY.md#3-quality-gates), Definition of Done and rollback in
[DEVELOPMENT_WORKFLOW.md](DEVELOPMENT_WORKFLOW.md). Each milestone with screens
starts by validating their detailed design with the owner. Items below are additions.

---

## M0 — Architecture and technical planning

| | |
|---|---|
| Objective | Agree on what to build and how |
| Requirements | None implemented |
| Scope | Documents in `docs/`, including UI/UX direction, and agent instructions |
| Out of scope | Code, dependencies, tables |
| Dependencies | None |
| Tasks | Discovery, requirements, architecture, ADRs, roadmap |
| Deliverables | This documentation set |
| Acceptance | Owner approves requirements and ADRs, or requests changes |
| Testing | Links, IDs, module dependencies and diagram syntax checked |
| Quality gate | Documents do not contradict one another |
| Risks | R-01, invented scope |
| Rollback | Documents only |
| Learning | Requirements, trade-offs, ADRs |

## M1 — Environment and foundation

| | |
|---|---|
| Objective | An empty but real application that builds, tests and runs the same way everywhere |
| Requirements | NFR-06, NFR-08 |
| Scope | Backend and frontend skeletons, PostgreSQL in Compose, first migration, theme tokens, error format, request ID, health endpoint, CI |
| Out of scope | Business features, login, production deployment |
| Dependencies | M0 closed; owner approval; isolated JDK 21 and Node.js 24 |
| Tasks | See [M1_PLAN.md](M1_PLAN.md): Spring Boot with Maven Wrapper; Vite app with design tokens; Compose; Flyway; ProblemDetail handler; Modulith verification; CI; dependency compatibility check |
| Deliverables | One documented command sequence from clone to running app |
| Acceptance | A clean clone starts by following README; the page shows backend health through the proxy; CI passes; a deliberate boundary violation fails the build |
| Testing | Context start, migration, error format, one component test |
| Quality gate | All M1 gates active |
| Risks | R-06, R-10 |
| Rollback | Revert the pull request; local volumes can be recreated |
| Learning | IoC and dependency injection, auto-configuration, Maven, Docker, CI |

## M2 — Identity

| | |
|---|---|
| Objective | Secure accounts and sessions |
| Requirements | FR-ID-01 to FR-ID-05 |
| Scope | Register, login, logout, profile, password change and email reset, addresses, roles, first admin, audit recording |
| Out of scope | Email verification, social login, real email provider |
| Dependencies | M1; screens SF-11 to SF-16 validated |
| Tasks | See [M2_PLAN.md](M2_PLAN.md): account schema; security filter chain; session store; CSRF; reset tokens and Mailpit; `audit` module; address API; frontend auth and route guards |
| Deliverables | Working account area |
| Acceptance | All FR-ID criteria; session ID changes at login; request without CSRF token returns 403 |
| Testing | Security tests, address isolation, login and reset limits, reset token reuse and expiry |
| Quality gate | API contract check starts |
| Risks | R-04, R-15; CSRF token refresh after login |
| Rollback | Revert; schema is additive |
| Learning | Filter chain, authentication versus authorization, sessions, CSRF, JPA basics |

## M3 — Sellers and catalog

| | |
|---|---|
| Objective | Approved sellers offer reviewed products that anyone can find |
| Requirements | FR-SEL-01 to 03, FR-CAT-01 to 06, FR-CAT-08 and 09, FR-ADM-02 |
| Scope | Shop application and approval, categories with attributes, products, variants, images, product review, search |
| Out of scope | Stock, customer reviews, filtering by attribute |
| Plan | [M3_PLAN.md](M3_PLAN.md): design and tasks M3-01 to M3-16 **Accepted** (owner, 2027-01-01), details of screens still to be confirmed. Progress: [TASKS.md](TASKS.md#m3--sellers-and-catalog) |
| Dependencies | M2; OQ-11, OQ-17 and ADR-0013 (all decided on 2027-01-01); the screens of each slice validated before they are built |
| Tasks | Shop state machine; category tree; product and variant model; attribute validation; moderation state machine with content revisions and change classification; protected image delivery; search; seller, admin and public pages |
| Deliverables | Public catalog and seller product management |
| Acceptance | All FR-SEL and FR-CAT criteria; suspending a shop hides its products and locks the seller out immediately; **an open session never gains seller rights: only a login after the approval does, and nobody is logged out** ([E4](M3_PLAN.md#conditions-of-the-approval-e4)). Until 2027-01-01 the criterion was a changed session ID; that would also have served somebody who knows the old one |
| Testing | MS-01 to MS-10 (cart and checkout parts in M4 and M5), cross-shop isolation, upload attacks, query count to detect N+1 |
| Quality gate | `EXPLAIN` recorded for the main search |
| Risks | R-04, R-11, R-14, R-16, complex variant form. Largest milestone: deliver it as three slices, (a) shops, (b) products and review, (c) public catalog and search |
| Rollback | Revert; additive schema; keep image files |
| Learning | JPA mapping, fetching and N+1, indexes, specifications, multi-tenant authorization |

## M4 — Inventory and cart

| | |
|---|---|
| Objective | Correct stock under concurrency, and a usable cart |
| Requirements | FR-INV-01 to 03, FR-CART-01 and 02 |
| Scope | Adjustments, history, reserve, release and deduct operations, cart |
| Out of scope | Guest cart, warehouses |
| Dependencies | M3. Its decision E8 leaves two questions here: stock of a variant that got a value of a new option, and whether a buyer confirms a cart line whose option text changed |
| Tasks | Inventory schema; atomic update; movements; cart API; seller stock and cart pages |
| Deliverables | Tested inventory module ready for checkout |
| Acceptance | All criteria; the 50-for-10 test passes 20 times in a row |
| Testing | Concurrency, deadlock, constraint tests |
| Quality gate | No unreliable concurrency test |
| Risks | R-02 |
| Rollback | Revert; correct stock through movements, never by editing history |
| Learning | Transactions, isolation levels, optimistic, pessimistic and atomic updates |

## M5 — Checkout and orders (COD)

| | |
|---|---|
| Objective | First complete purchase, from cart to delivery |
| Requirements | FR-ORD-01 to 07, FR-SHP-01 and 02, FR-PAY-01 and 07, FR-SET-01 |
| Scope | Checkout, split by shop, snapshots, idempotency, state machine, simulated delivery and COD collection, customer and seller order pages, admin actions for a suspended shop |
| Out of scope | Online payment, returns |
| Dependencies | M4; example commission and shipping values. Orders copy name, options and price (BR-07), so later changes of a variant (E8 of M3) never reach them |
| Tasks | Order schema; pricing; checkout transaction; transitions; cancellation; pages; first E2E tests |
| Deliverables | Demonstrable marketplace with COD |
| Acceptance | All criteria; totals always add up; forced failure at each checkout step leaves no data behind |
| Testing | Idempotency, atomicity, every state pair, cancel against confirm |
| Quality gate | E2E journeys 1 and 3 |
| Risks | R-01, R-02 |
| Rollback | Revert code; never delete orders |
| Learning | Transaction design, idempotency, state machines, aggregates, domain events |

## M6 — Online payment

| | |
|---|---|
| Objective | Reliable VNPay sandbox payment |
| Requirements | FR-PAY-02 to 05 |
| Scope | Redirect, IPN, retry, expiry, recovery of missing results, refund records |
| Out of scope | Real money, automatic refunds |
| Dependencies | M5; ADR-0014 decided; owner registers for the sandbox (OQ-15); HTTPS address for the real IPN test |
| Tasks | Gateway interface and fake; signing; attempts; IPN; expiry and recovery jobs; result page; refund records |
| Deliverables | Sandbox payment plus an offline fake for demos |
| Acceptance | All criteria; one real sandbox payment recorded by a real IPN. If the sandbox is unavailable, report **BLOCKED**, not passed |
| Testing | All payment scenarios, with signed fixtures |
| Quality gate | E2E journey 2 |
| Risks | R-03, R-08, R-09, R-13 |
| Rollback | Setting to switch VNPay off; COD continues; IPN stays on for payments in progress |
| Learning | Webhooks, HMAC, eventual consistency, ports and adapters |

## M7 — Administration and settlement

| | |
|---|---|
| Objective | The platform can be operated without database access |
| Requirements | FR-ADM-01, 03 to 05, FR-SEL-04, FR-SET-02 |
| Scope | Users, order and payment overview, refunds, settings, settlement report, audit search, seller dashboard |
| Out of scope | Payouts, analytics dashboards |
| Dependencies | M6; OQ-12 |
| Tasks | Admin APIs and pages; report query; audit search; seller dashboard |
| Deliverables | Admin area and settlement reports |
| Acceptance | All criteria; a non-admin gets 403 on every admin endpoint |
| Testing | Automated role check over all `/admin` routes; settlement fixture |
| Quality gate | Report equals hand calculation |
| Risks | R-04 |
| Rollback | Revert; mostly read-only |
| Learning | Reporting queries, read models, audit |

## M8 — Integration and quality

| | |
|---|---|
| Objective | Evidence that the system meets its targets |
| Requirements | NFR-01 to 06 and 09 verified |
| Scope | Load test, accessibility and security review, fixes |
| Out of scope | New features, except the basic metrics that NFR-06 still misses |
| Dependencies | M7 |
| Tasks | **First, as a task of its own:** basic metrics (NFR-06), design and access approved by the owner, not reachable from the Internet. Then: generate 10,000 products; load test, also with the database stopped; query tuning; OWASP Top 10 review; keyboard and screen reader pass; Firefox and Safari |
| Deliverables | Reports with measured numbers, including misses |
| Acceptance | Targets met, or gap documented and accepted by the owner |
| Testing | Full regression |
| Quality gate | No open critical or high defect |
| Risks | Results from a laptop do not represent the host; state the environment |
| Rollback | Each fix is its own pull request |
| Learning | Profiling, reading query plans, threat review |

## M9 — Deployment and portfolio

| | |
|---|---|
| Objective | A public demo and honest portfolio evidence |
| Requirements | NFR-07; R-12 respected |
| Scope | Provider evaluation (cost, security, backup, monitoring), host, HTTPS, release process, backup, monitoring, demo data, case study |
| Out of scope | Real trading, high availability |
| Dependencies | M8; OQ-08, OQ-13, OQ-14; real commission and shipping values; budget approval |
| Tasks | Harden host; deploy; restore rehearsal; runbook; clear "demo, sandbox payment" notice |
| Deliverables | URL, runbook, README with verified results |
| Acceptance | Deploy and roll back each performed once; restore rehearsed and timed |
| Testing | Smoke tests after deployment |
| Quality gate | No default credentials; only ports 80, 443 and restricted SSH open; every [vulnerability exception](VULNERABILITY_EXCEPTIONS.md) assessed again; all [gates before production](#gates-before-production) decided |
| Risks | R-11, R-12, cost |
| Rollback | Previous image tag |
| Learning | Operations, observability, presenting engineering work |

### Gates before production

Required by the owner on 2026-12-26. The site is not opened to the public until the owner has written a decision for each gate: solved, or accepted with a reason and an end date. A public demo with invented data also needs the decisions, but may accept more.

| Gate | Question | Why it is open | What the review needs |
|---|---|---|---|
| PG-1 | Email verification (FR-ID-07) | Anybody can register the address of somebody else (R-19) | Decision whether FR-ID-07 is built first; what an unverified account may do |
| PG-2 | Second factor for administrators | One password, or the mailbox behind it, gives full control | Method, loss of the second factor, sessions of admins |
| PG-3 | Recovery of administrators | No procedure if the only admin is lost or locked (R-21) | Written and rehearsed procedure with audit entry; at least two admins, or a reason against it |
| PG-4 | Limits of the password policy | 72 bytes, no 64 characters in every script, no permanent stop after 100 failures, bcrypt instead of Argon2id | Comparison with the guidance valid then; bcrypt measured on the real host; limits compared with real traffic |

## After M9

Post-MVP capability areas are listed in [REQUIREMENTS.md](REQUIREMENTS.md#10-future-capability-areas). Each one needs its own approved
requirements before work starts. A sensible first group is email verification, notifications and reviews, because they build on
finished modules.
