# Architecture Decision Records

| ADR | Decision | Status |
|---|---|---|
| [0001](0001-spring-boot-backend.md) | Spring Boot as the backend framework | Accepted |
| [0002](0002-modular-monolith.md) | Modular monolith | Accepted |
| [0003](0003-separate-frontend.md) | Separate frontend and backend | Accepted |
| [0004](0004-java-21-and-maven.md) | Java 21 and Maven | Accepted |
| [0005](0005-postgresql-and-flyway.md) | PostgreSQL and Flyway | Accepted |
| [0006](0006-session-authentication.md) | Session authentication | Accepted |
| [0007](0007-module-organization.md) | Feature modules checked by Spring Modulith | Accepted |
| [0008](0008-testing-strategy.md) | Risk-based tests on real PostgreSQL | Accepted |
| [0009](0009-single-host-deployment.md) | Docker Compose on one host | Accepted; provider Deferred |
| [0010](0010-order-split-and-inventory.md) | Split orders and stock reservation | Accepted |
| [0011](0011-vnpay-integration.md) | VNPay with IPN as the source of truth | Accepted |
| [0012](0012-product-moderation.md) | Product moderation as a separate state machine | Accepted |
| [0013](0013-category-attributes.md) | Category attributes as validated JSONB | Proposed; decide before M3 |
| [0014](0014-payment-result-recovery.md) | Ask VNPay for missing payment results | Proposed; decide before M6 |

Accepted means the direction is approved. It does not mean implemented or proven by a build.

Status is one of Proposed, Accepted, Superseded or Rejected. Only the owner accepts a decision. To change an accepted
decision, write a new ADR that supersedes it. Each ADR ends with a short Vietnamese summary for interview practice.
