# Architecture

Status: direction **Accepted** by the owner on 2026-12-24. The modules `common`, `config`, `identity` and `audit` and the pages for accounts exist; all others are designed. Items marked Proposed still need a decision.
Reasons and alternatives are in [adr/](adr/README.md). Diagrams are in
[diagrams/architecture.md](diagrams/architecture.md) and [diagrams/workflows.md](diagrams/workflows.md).

## 1. Shape

- **Frontend**: React single-page application, built to static files.
- **Backend**: one Spring Boot process, divided into modules by business capability.
- **Database**: one PostgreSQL database.
- **nginx** serves the frontend and forwards `/api` to the backend, so the browser sees **one origin**. This is what
  makes simple, secure session cookies possible.

## 2. Repository structure

Directories are created when the first real file needs them.

```text
CUN-Ecommerce/
├── backend/          Spring Boot application (M1)
├── frontend/         React application (M1)
├── infrastructure/   Compose files, nginx configuration, backup scripts (M1, M9)
├── scripts/          Development environment activation, tests of the environment, database and containers (M1)
├── docs/             Documentation, adr/, diagrams/
├── .github/          CI workflows, pull request template (M1)
├── AGENTS.md         Engineering rules for people and agents
├── CLAUDE.md         Imports AGENTS.md
└── README.md
```

## 3. Backend modules

Base package `com.cun.ecommerce`.

| Module | Owns | May depend on |
|---|---|---|
| `audit` | Append-only record of sensitive actions | — |
| `identity` | Accounts, roles, addresses, login, password reset | audit |
| `seller` | Shop applications, shop status and profile | identity, audit |
| `catalog` | Categories and their attributes, products, variants, images, moderation, search | identity, seller, audit |
| `inventory` | Stock levels, reservations, stock history | catalog |
| `cart` | Cart lines | catalog, inventory |
| `payment` | Online payments, attempts, IPN, refunds | audit |
| `order` | Checkout, customer and seller orders, state machine, COD collection, commission rate, shipping fee | identity, seller, catalog, inventory, cart, payment, audit |
| `settlement` | Read-only settlement report | order, seller |
| `common` | Error model, paging, `Money`, current-user access, names of the roles. No business rules | — |
| `config` | Spring wiring, security filter chain | any module's public API |

Every business module may use `common`. The graph has **no cycles**.

These are 9 business modules and 2 technical ones. `common` is a small shared kernel for technical types; `config` connects everything and is used by
nobody. `CunApplication` is the entry point and belongs to no module. **The build reads this table**, so changing it changes the rules:
see [Checked by the build](#checked-by-the-build).

Differences from the illustrative structure in the brief: `auth` and `user` are one module (`identity`) because they
change together and share one table; `security` lives in `config`, with ownership checks in each module; `seller` and
`settlement` follow from the marketplace decision. Administration is a role, not a module: admin endpoints belong to
the module that owns the data. The seller dashboard and admin overview are combined by the frontend from
endpoints of the owning modules, so no module has to depend on all the others.

`catalog` → `identity` was added on 2027-01-01 (owner, E5 of M3): decisions about products check the rights of the admin again inside their transaction, and only `identity` knows accounts. `catalog` uses only its public API ([contract and proof without a cycle](M3_PLAN.md#public-api-of-identity-e5)). No code uses the arrow yet.

### Inside a module

```text
catalog/
├── CatalogApi.java        Public interface for other modules
├── ProductSnapshot.java   Public records and events
└── internal/
    ├── web/               Controllers, request and response DTOs
    ├── application/       Use cases, transactions, authorization by ownership
    ├── domain/            Entities, value objects, business rules
    └── persistence/       Spring Data repositories, queries
```

| Layer | Does | Must not |
|---|---|---|
| web | Validate shape, call one use case, map to DTO | Contain business rules, open transactions, return entities |
| application | Orchestrate, define the transaction, check ownership | Know about HTTP |
| domain | Enforce invariants and transitions | Call repositories, other modules or external services |
| persistence | Load and store | Decide business outcomes |

JPA entities are the domain model. A separate persistence model would double the mapping without solving a current
problem. A simple module may leave out layers it does not need.

### Communication rules

1. Modules use only types in another module's base package. `internal` is private; Spring Modulith fails the build otherwise.
2. No JPA association crosses modules. Store the ID. Database foreign keys may still cross modules.
3. No module queries another module's tables.
4. **Call directly** when the caller needs an answer. **Publish an event** when a lower module must inform a higher one
   without depending on it.
5. Events that protect consistency are handled **synchronously in the same transaction**. Nothing in MVP needs a queue.

| Event | From → to | Purpose |
|---|---|---|
| `ShopStatusChanged` | seller → catalog | Update `shop_active`, which hides a suspended shop's products |
| `PaymentSucceeded` | payment → order | Move orders on, or request refunds if already cancelled |
| `PaymentExpired` | payment → order | Cancel orders and release stock |

Stock is requested from `inventory` by a separate endpoint, because letting `catalog` call `inventory` would create a
cycle. "In stock only" search filtering is therefore not in MVP.

### Checked by the build

`mvnw verify` runs [ModuleArchitectureTests](../backend/src/test/java/com/cun/ecommerce/ModuleArchitectureTests.java) on the compiled classes, without Spring, Docker
or a database.

| | Modules |
|---|---|
| Designed (table above) | 11: 9 business, `common`, `config` |
| Exist in code | 5: `common`, `config`, since M2-01 `identity` with [IdentityApi](../backend/src/main/java/com/cun/ecommerce/identity/IdentityApi.java) since M3-01, since M2-04 `audit` with [AuditApi](../backend/src/main/java/com/cun/ecommerce/audit/AuditApi.java). And since M3-02 `seller`, without an API of its own. Six dependencies: `config`, `identity`, `audit` and `seller` → `common`, since M2-05 `identity` → `audit`, the first call between two business modules, and `seller` → `identity` |
| Rules proven in production code | Those 5, with the calls from `identity` to `AuditApi` and from `seller` to `IdentityApi`. Small examples in the test sources prove that violations are found |

| Refused | Found by |
|---|---|
| Cycle between modules | Spring Modulith |
| Use of a class in a subpackage of another module, whatever its name | Spring Modulith |
| Dependency that the table does not allow, also on a public API | [ModuleRules](../backend/src/test/java/com/cun/ecommerce/ModuleRules.java) |
| Module that is not in the table, or a table that cannot be read | ModuleRules |
| Public signature that contains an internal class, such as an entity or repository | ModuleRules |
| Class next to `CunApplication`, which belongs to no module | ModuleArchitectureTests |

Spring Modulith can also check allowed dependencies, but only with an annotation in production code. ADR-0007 keeps production free of it.

**Add a module** when its first real feature starts, never empty in advance:

1. Check its row in the table. A new module or arrow needs the owner's approval first; then change the table and the
   [diagram](diagrams/architecture.md#3-backend-modules).
2. Create `com.cun.ecommerce.<module>`. Put into it only the interface, records and events that others need; everything else goes to `internal`.
3. Keep repositories and entities in `internal`. Another module asks the API, never the repository or the table.
4. Run `mvnw verify` and update the second table of this section.

**Read a failure**

| Message | Solution |
|---|---|
| `Module 'a' depends on non-exposed type ... within module 'b'` | Use the public API of `b`. If something is missing there, add a method or record, do not move the internal class |
| `Module 'a' must not depend on module 'b'` | Usually the direction is wrong: let `b` call `a`, or let `a` publish an event. Change the table only with approval |
| `Cycle detected: Slice a -> Slice b -> Slice a` | Turn one direction into an event, or move the responsibility to the module that owns it |
| `Public API of module 'a' exposes an internal type` | Return a public record, such as `ProductSnapshot` |
| `Module 'x' is not in the table` | The package is misspelled, or the module is not approved |

**Limits.** The check reads class files. It does not see: SQL on tables of another module, which
[database privileges do not stop either](DATABASE_DESIGN.md#8-roles-and-privileges); reflection; a constant copied by the compiler; a public type that extends or
implements an internal one; a repository that someone places directly in the public package. It also cannot judge whether a business rule is in the
right module. Review covers these. Java's `public` alone means nothing here: a class in `internal` may be `public` for its own module.

### Conventions

- Use cases are named by intention: `PlaceOrderService`, not `OrderManager`. Split a service when it has unrelated reasons to change.
- DTOs are records ending in `Request` or `Response`. Mapping is hand-written, in the web layer.
- Interfaces are introduced for module APIs and external systems (`PaymentGateway`, `ImageStorage`), not for every service.
- Something moves to `common` only when at least two modules need it **and** it has no business meaning of its own.

## 4. Consistency and transactions

One database lets a checkout be one ACID transaction, which is the main reason to prefer a monolith here. Exact
transaction boundaries, lock order and constraints are in [DATABASE_DESIGN.md](DATABASE_DESIGN.md#5-transactions-and-concurrency).
Never call an external system inside a database transaction. Building a VNPay redirect URL is a local calculation, so
no call is needed at checkout. The line between local transactions and VNPay is described in
[CHECKOUT_AND_PAYMENT.md](CHECKOUT_AND_PAYMENT.md).

## 5. Cross-cutting concerns

| Concern | Approach |
|---|---|
| Errors | One format ([API_CONTRACT](API_CONTRACT.md#errors)), built in one place, `common.Problems`. Three callers: the `@RestControllerAdvice` for controllers, `SecurityProblemHandler` for the filter chain, `ProblemErrorController` for everything else. Domain exceptions with a stable code join the first one when a module needs them |
| Configuration | `application.yml` defaults, environment variables per environment, validated `@ConfigurationProperties`; startup fails when a secret is missing |
| Logging | JSON logs (Elastic Common Schema) with request ID, correlation ID (since M2-04, made by the server, connects to the audit log; in JSON and in text), user ID (from M2), module (logger name) and outcome; readable text in the profile `dev`; never passwords, cookies, or payment signatures |
| Access to endpoints | One rule each in `config`, applied by the filter chain by address, and confirmed by `EndpointCheck` for the endpoint that Spring MVC really chose. One controller method for each method and path: `UniqueEndpoints` stops the start otherwise. For another input or output format, use another path, or one controller method that handles both |
| Health and metrics | Actuator liveness and readiness; metrics reachable only from inside the network |
| Time | Injected `Clock`, stored in UTC, displayed in Asia/Ho_Chi_Minh |
| Scheduling | `@Scheduled` jobs for payment expiry and recovery; safe to run twice because rows are locked and states rechecked |
| Email | Sent after commit, outside the request thread, through SMTP with 5 seconds for each step. Two threads and a line of 100 that belong to this work only; a full line loses the message. When the application stops, the line is dropped at once and started emails get 5 seconds. A lost message is acceptable because the user can ask again |
| Commands for the operator | The same JAR with `--cun.command=...`, without web server; ends with an exit code. A command is not a bean of the web application. Unknown names are refused |
| Product visibility | One predicate inside `catalog`, applied by every public read and by `CatalogApi` for cart and checkout ([PRODUCT_MODERATION.md](PRODUCT_MODERATION.md)) |
| Audit | Written through the `audit` API in the same transaction as the action, so neither exists without the other |

## 6. Frontend

Visual direction and screens: [UI_UX_GUIDELINES.md](UI_UX_GUIDELINES.md), [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md),
[SCREEN_INVENTORY.md](SCREEN_INVENTORY.md). This section covers code structure.

```text
frontend/src/
├── app/          Router, providers, layouts, error boundary
├── features/     auth, catalog, cart, checkout, orders, seller, admin
│   └── <name>/   api/  components/  pages/  schemas/
├── shared/       ui/ (design system), theme/ (tokens), lib/, api/ (client and generated types)
└── main.tsx
```

Features may import from `shared`, not from one another, and `shared` imports neither features nor `app`. ESLint checks this since M1-07.

Exist today: `app` (router, providers, the layouts, not-found and error pages), the features `status`, `auth` (login, registration, password reset, account menu) and `account` (profile, password, addresses), and `shared` with
the theme, form components, the API client, generated types and the session. The rest of this section is planned. [frontend/README.md](../frontend/README.md) explains daily use.

| Topic | Decision |
|---|---|
| Routing | Public routes, `/account/*`, `/seller/*`, `/admin/*`; the last two load lazily |
| Protected routes | A route guard reads the current user. This is only for usability; the backend decides access |
| Authentication state | One entry in the query cache, written only by the [session coordinator](#session-in-the-browser). Nothing is kept in the storage of the browser |
| Server state | TanStack Query. After a mutation, refetch related data |
| Client state | Component state or URL parameters (filters, page). Context only for small UI concerns |
| Theming | CSS variables hold the semantic tokens and Tailwind reads them. A dark theme would redefine variables, not components |
| Three areas | Storefront, Seller Center and Admin have separate layouts and lazy-loaded routes, and share `shared/ui` |
| Forms | React Hook Form with Zod. Server field errors are shown on the matching field |
| API client | One wrapper adds the CSRF header, parses errors and handles 401. Types are generated from OpenAPI and committed; a function still checks each answer while the application runs |
| Loading and errors | Every page defines loading, empty, error and success. The order button is disabled while pending and reuses its idempotency key on retry |
| Accessibility | Semantic HTML, visible focus, labels, keyboard use, announced errors |
| Responsive | Mobile first from 360 px |

### Session in the browser

All tabs of a browser share the cookies, so they share one login. [SessionCoordinator](../frontend/src/shared/session/coordinator.ts) is the only code that asks who is logged in and that
sends changes. It uses two standard functions of browsers: Web Locks (one lock for all tabs of an origin) and BroadcastChannel (a message to the other tabs).

| For | Method | Lock |
|---|---|---|
| `GET /auth/me` | `refresh` | Alone |
| Login, registration with login, logout, password reset, password change | `change` | Alone, until the `GET /auth/me` afterwards has ended |
| Every other change | `send` | Shared with other `send`. With `changesUser` (the name) it asks `GET /auth/me` afterwards and tells the other tabs; the session stays. If that reading fails, the session is marked `isOutdated` until the next one |
| Data of the user | `read` | None; `refresh` before and after if the token is not the known one |

```mermaid
stateDiagram-v2
    [*] --> Initializing
    Initializing --> Anonymous: 401 UNAUTHENTICATED
    Initializing --> Authenticated: 200
    Initializing --> Unavailable: no usable answer
    Initializing --> Unsupported: no Web Locks or BroadcastChannel
    Anonymous --> Authenticated: login
    Authenticated --> Anonymous: logout, ended session
    Authenticated --> Unavailable: result of a change is unknown,<br/>or the token has changed and nobody can say whose it is
    Unavailable --> Anonymous: asked again
    Unavailable --> Authenticated: asked again
```

- **One lock, never twice.** Work that holds the lock never asks for it again. `send` gives the shared lock back before it needs the exclusive one. So no tab waits for itself or in a circle.
- **Work belongs to a session.** Each started action remembers the generation, a number in memory that changes with the account and with each new session of the same account. If it is
  another one when the lock is free, the action ends with "session changed" and nothing is sent.
- **Work belongs to an account.** The generation is read when the work starts, which can be later than the click: a form is checked first. So pages below `RequireLogin` also pass the ID of the account for which they were drawn
  ([useAccount](../frontend/src/shared/session/account.tsx)). If it is not the present one, nothing is sent.
- **The result of a password change outlives its page.** "Changed" or "unclear" is part of the states Anonymous and Unavailable until somebody logs in.
- **The token closes the remaining gap.** The tab sends only the CSRF token with which it has read the user. The backend accepts only the token of the session in the cookie. So a request of A cannot act
  on B, even if the cookies change after the check. A different token only means "ask again"; it says nothing about the person.
- **One repetition at most,** and only after 403 `CSRF_TOKEN_INVALID`, which means that nothing has happened. After a missing answer or a 5xx CUN does not repeat; it asks `GET /auth/me` and tells the user what is unknown.
- **The message between tabs is empty.** The receiver asks the backend, so a late message cannot bring an old state back.
- **When the session changes, all cached data goes,** except queries with `meta: { public: true }`. Forgetting this mark costs a request and never shows data of somebody else.
- **A failed check is not a check.** `refresh` never fails and may return the state of before, so it only serves pages. `read` and `send` need a check that has succeeded.
- **A reset link belongs to one page.** Each opened link is one unchangeable object ([resetLink.ts](../frontend/src/features/auth/lib/resetLink.ts)). A result counts only while its link is still the present one, so a late
  answer neither removes a newer link nor leads away from another page. The change of the password itself stays: it happened in the backend.

**Rules for a query with data of the user:**

1. It uses `useAccountQuery`, whose `queryFn` calls the backend only inside `coordinator.read(...)`. Without a session that is proven before **and** after the request, it fails and no data reaches the cache.
2. It never has `meta: { public: true }`. The mark is forbidden for everything that depends on the account, the role or a right, also when only one field does. It is for answers that are the same for a guest.
3. It is used only below `RequireLogin`, which draws the pages of another account anew.
4. It never repeats by itself. After a failure the person decides.
5. A failed reading is shown as a failure, never as "nothing here".
6. Its key holds the number of the session. So an open page reads again when the same account gets a new session, and an old answer has no place to go.

What this does not solve: a request that is already on its way continues when its tab closes or gives up after 10 seconds. The next tab then gets the lock while the backend may still work on it. The state is repaired by the next
`GET /auth/me`, but the old login or logout may take effect in between. Other browsers and devices do not take part. If a connection is cut before any answer, Chromium itself sends a `POST` a second time (measured in Edge 159: one `fetch`, two requests;
not after a 502). For login, reset and logout this does no harm; orders need their [idempotency key](API_CONTRACT.md#idempotency) for this reason too.

## 7. Deployment

Since M1-11 the three containers run locally ([infrastructure](../infrastructure/README.md)). HTTPS, a public host and backups follow in M9.

- Network `web`: nginx and backend. nginx is the only entrance.
- Network `data`: backend and database. nginx cannot reach the database.

One Linux host running nginx, backend and PostgreSQL as containers. PostgreSQL is not exposed publicly. Data and images
use persistent volumes. HTTPS is required for secure cookies and the VNPay IPN. Deploying a new version causes a short
interruption, which is acceptable for MVP. The provider is open (OQ-08).

## 8. When to change direction

Extract a module into a service only with evidence: it must scale or deploy independently, or a separate team owns it.
Candidates would be image processing or search, not `order`, `inventory` and `payment`, whose shared transaction is valuable.

## 9. Long-term evolution

CUN is a long-term project. The strategy is to keep boundaries clean and postpone infrastructure until there is evidence.

| Growth | First step | Later, only if measured |
|---|---|---|
| More traffic | Indexes and query tuning | HTTP and application caching, then Redis with a second instance |
| More background work | Scheduled jobs and database tables | Queue, when work must survive restarts and run in volume |
| Better search | PostgreSQL trigram search | Search engine fed by catalog events |
| Seller and marketplace analytics | Read-only queries | Reporting tables or a read replica |
| More payment or shipping providers | New adapter | — |
| Independent scaling | Module API is already the boundary | Extract that one module |
