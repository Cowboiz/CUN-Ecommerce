# ADR-0002: Modular monolith

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
One developer builds a marketplace in which checkout must update orders, stock and payment together. Domain boundaries are still uncertain.

## Decision
Build one deployable application with modules that have explicit APIs and an acyclic dependency graph.

## Alternatives considered
- **Microservices:** independent scaling and deployment, but distributed transactions, network failures and much more operations work.
- **Traditional layered monolith** (all controllers together, all services together): quick to start, but features become tangled.

## Rationale
No requirement asks for independent scaling or separate teams. One database transaction gives checkout strong consistency simply.

## Consequences
One build, one deployment and one database. Boundaries exist only if they are enforced (ADR-0007).

## Trade-offs
Modules cannot scale separately, and a serious fault can affect the whole application.

## Revisit when
A module has measured scaling needs of its own, or a separate team must release it independently.

## Tóm tắt tiếng Việt
Checkout cần ACID trên order, tồn kho và payment, và chỉ có một người phát triển. Microservices sẽ thêm saga và chi phí vận hành mà chưa giải quyết vấn đề nào đang có.
