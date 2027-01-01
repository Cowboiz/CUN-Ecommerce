# Engineering Instructions

Rules for people and AI agents working on CUN. This is the only copy; `CLAUDE.md` imports it.

## Before working

1. Read [docs/TASKS.md](docs/TASKS.md) for the current milestone and status.
2. Read the document that owns your topic: see the map in [docs/PROJECT_OVERVIEW.md](docs/PROJECT_OVERVIEW.md#document-map).
3. Check `git status`. Do not overwrite changes you did not make.
4. Before `java`, `mvnw`, `node` or `npm`, run `. .\scripts\activate-dev.ps1` in the same PowerShell window. Never change global runtimes, `PATH` or
   `JAVA_HOME` ([docs/DEVELOPMENT_ENVIRONMENT.md](docs/DEVELOPMENT_ENVIRONMENT.md)).

## Approval gates

- **Do not start a milestone until the owner has approved the previous one.** M0, M1
  and M2 are closed. The design of M3 is accepted ([docs/M3_PLAN.md](docs/M3_PLAN.md), [decisions](docs/M3_DECISIONS.md)): start each of its tasks only when the
  owner gives a brief for it.
- Ask before: changing approved requirements, adding a dependency or paid service, changing an Accepted ADR,
  committing, pushing, or creating remote resources.
- `Proposed` means not approved. `Accepted` means approved, not implemented. `Verified` needs evidence and must say how it
  was checked. Never mark an ADR `Accepted` yourself.
- For a blocking decision, give options, a recommendation, trade-offs and consequences. For other uncertainty, record
  an assumption in `docs/RISK_REGISTER.md` and continue.

## Architecture rules

- Spring Boot modular monolith. Do not propose Next.js as the main framework, or microservices without evidence.
- Follow the module dependency table in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#3-backend-modules). No cycles; no
  access to another module's `internal` package or tables.
- No business logic in controllers. Never return JPA entities from the API.
- No fashion-specific columns. SKU properties are options; descriptive ones are category attributes.
- No interface, layer, pattern or dependency without a present need.

## Rules that protect data

- Money is whole VND in `long` / `bigint`. Never use floating point.
- The server calculates prices and totals.
- Change stock only through the inventory module's atomic operations.
- Change order status only through the state machine, under a lock, in the documented lock order.
- Only a signature-verified server-to-server result can mark a payment as paid, never the browser return.
- A COD order is unpaid until collection is recorded after delivery.
- Never call an external system inside a database transaction.
- A product is public only through the visibility rule BR-14. Seller-written public content is material unless
  [docs/PRODUCT_MODERATION.md](docs/PRODUCT_MODERATION.md) says otherwise. Approve by content revision, in one conditional update.
- Commission rate and shipping fee come from settings, never from constants in code.
- Every seller or customer query includes the owner, taken from the session.
- An open session never gains seller rights by itself. Write the seller grant only while creating a new session, never into a stored one.
- Every change of a product, its options, variants or images raises the one `version` of the product in the same transaction. A seller's
  change must send and check that `version`. A moderation decision checks the content revision or the precondition of its transition instead. Suspending
  or reinstating a shop raises the `version` of its products and needs none from a client.
- Free text, such as the reason of a decision, never goes into the audit log or a technical log.
- Never edit a merged Flyway migration.

## Interface

- Follow [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) and [docs/UI_UX_GUIDELINES.md](docs/UI_UX_GUIDELINES.md). Use semantic tokens, never raw colours.
- Do not build a screen before the owner has validated its detailed design. An accepted scope is not enough. Do not copy an existing shop's design.
- Every screen handles loading, empty, error and no-permission states, and works with a keyboard.

## Quality

- Follow [docs/DEVELOPMENT_WORKFLOW.md](docs/DEVELOPMENT_WORKFLOW.md) and [docs/TESTING_STRATEGY.md](docs/TESTING_STRATEGY.md).
- Test against PostgreSQL through Testcontainers, never H2.
- Report what you ran and what happened. Say clearly when something was not tested.
- Never commit secrets. Never weaken a test or gate to make it pass.
- Update the owning document in the same change. Do not copy facts between documents.

## Working with the owner

- Explain key decisions in Vietnamese. Use English for code, identifiers, file names and technical documents.
- The owner is learning: explain why, name the trade-off, and leave core parts for them to write when they want to.
