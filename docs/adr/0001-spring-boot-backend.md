# ADR-0001: Spring Boot as the backend framework

**Status:** Accepted (owner, 2026-12-24); exact patch version is selected in M1 · **Date:** 2026-12-24

## Context
The owner already has a Next.js project and wants to build Java backend skills. The system needs transactions, security and a relational database.

## Decision
Use Spring Boot. Start on the 4.2 line, using its latest stable patch.

## Alternatives considered
- **Next.js full stack:** excluded by the owner; repeats existing experience.
- **Quarkus or Micronaut:** capable, but with a smaller community and fewer learning resources.
- **Spring Boot 3.5:** many more examples online, but open-source support has already ended.

## Rationale
Spring covers transactions, persistence and security in one consistent ecosystem and is widely used for Java backends.

## Consequences
Frontend and backend use different languages, so API types are generated from OpenAPI. Many tutorials target Boot 2 or 3 and must be checked against current documentation.

## Trade-offs
More memory and concepts than a small framework, in exchange for mature, integrated features.

## Revisit when
The 4.2 line nears the end of support (2027-12-31): upgrade to a newer line.

## Tóm tắt tiếng Việt
Chọn Spring Boot để đa dạng hóa kỹ năng và vì hệ thống cần transaction, security và JPA. Dùng bản 4.2 vì 3.5 đã hết hỗ trợ; đổi lại phải cẩn thận với hướng dẫn cũ trên mạng.
