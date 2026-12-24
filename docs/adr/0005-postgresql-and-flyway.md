# ADR-0005: PostgreSQL and Flyway

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
Orders, stock and payments are strongly related and need transactions, constraints and row locks. The schema must change safely over time.

## Decision
Use PostgreSQL 18 and Flyway SQL migrations. Hibernate only validates the schema.

## Alternatives considered
- **MySQL:** suitable, but partial indexes and trigram search are useful here.
- **MongoDB:** weaker fit for relational constraints.
- **PostgreSQL 19:** released only a month ago.
- **Liquibase:** portable formats and rollback support, but more abstract than plain SQL.
- **Hibernate schema update:** unpredictable and not reviewable.

## Rationale
Constraints and atomic updates let the database protect the most important rules even when application code has a bug.

## Consequences
Developers write SQL. Tests need Docker because H2 cannot replace PostgreSQL behaviour.

## Trade-offs
Ties the project to PostgreSQL features in exchange for stronger guarantees.

## Revisit when
Version 19 has had several minor releases, or search needs exceed what PostgreSQL offers.

## Tóm tắt tiếng Việt
Dữ liệu đơn hàng có quan hệ chặt và cần transaction. PostgreSQL có constraint, row lock và partial index. Flyway giúp thay đổi schema có lịch sử và review được.
