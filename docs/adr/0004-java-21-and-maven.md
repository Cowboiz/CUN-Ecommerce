# ADR-0004: Java 21 and Maven

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
The brief proposes Java 21 LTS and Maven. Spring Boot 4.2 supports Java 17 to 27. Java 25 is the newest LTS. The developer machine has only JDK 24, which is no longer supported.

## Decision
Use Java 21 LTS and Maven through the Maven Wrapper.

## Alternatives considered
- **Java 25 LTS:** longer support and newer features; a reasonable choice for a new project, but it changes the brief's baseline.
- **JDK 24 already installed:** end of life.
- **Gradle:** faster and more flexible, but its build scripts take more learning.

## Rationale
Java 21 satisfies every requirement and matches many learning resources. Maven is declarative and common in Java companies.

## Consequences
The owner must install JDK 21. CI and the container image use the same version.

## Trade-offs
Gives up newer language features and some years of support for familiarity.

## Revisit when
A library needs a newer version, a Java 25 feature is wanted, or at the latest when planning the move after Boot 4.2. The change is expected to be small.

## Tóm tắt tiếng Việt
Java 21 là LTS, đủ cho mọi yêu cầu và đúng với đề bài. Java 25 cũng hợp lý; chủ dự án đã chốt Java 21.
