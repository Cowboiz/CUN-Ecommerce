# ADR-0008: Risk-based tests on real PostgreSQL

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
The most damaging failures are overselling, duplicate orders, wrong payment state and access to others' data. Mocks do not reveal them.

## Decision
Unit test pure rules; test persistence, use cases and concurrency against PostgreSQL in Testcontainers; keep few end-to-end tests. Gate on required scenarios, not on a coverage percentage.

## Alternatives considered
- **Mostly mocked unit tests:** fast, but miss SQL and locking errors.
- **H2:** fast, but behaves differently.
- **Mostly end-to-end:** realistic, but slow and fragile.
- **80% coverage gate:** easy to satisfy without testing risk.

## Rationale
Test effort goes where failure costs most.

## Consequences
Docker is needed locally and in CI. Concurrency tests must be reliable.

## Trade-offs
Slower than mocks, in exchange for results that can be trusted.

## Revisit when
The test suite becomes slow enough that developers avoid running it.

## Tóm tắt tiếng Việt
Rủi ro lớn nhất nằm ở SQL và concurrency nên test phải chạy trên PostgreSQL thật. Lấy kịch bản nghiệp vụ làm tiêu chí thay cho phần trăm coverage.
