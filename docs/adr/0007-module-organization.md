# ADR-0007: Feature modules checked by Spring Modulith

**Status:** Accepted (owner, 2026-12-24), subject to compatibility verification in the M1 build · **Date:** 2026-12-24

## Context
A modular monolith loses its value when code reaches across boundaries, which happens easily and unnoticed.

## Decision
Package by business module with an `internal` package, following [ARCHITECTURE.md](../ARCHITECTURE.md#3-backend-modules). Verify with Spring Modulith in tests.

## Alternatives considered
- **Package by layer:** spreads each feature over the whole code base.
- **One Maven module per feature:** compiler enforcement, but heavier build files.
- **ArchUnit alone:** flexible, but the module rules would have to be written by hand.
- **Convention only:** erodes over time.

## Rationale
Modulith detects cycles and access to internals with one test, and needs no production dependency.

## Consequences
Cross-module needs must be designed: a public API or an event. IDs replace object references between modules.

## Trade-offs
Some extra types and mapping in exchange for isolated change.

## Revisit when
Modulith does not support the chosen Boot version (check in M1; then use ArchUnit), or it blocks useful work repeatedly.

## Tóm tắt tiếng Việt
Chia package theo nghiệp vụ và để build thất bại khi vi phạm ranh giới. Quy ước không được kiểm tra tự động thì sớm muộn cũng bị phá.
