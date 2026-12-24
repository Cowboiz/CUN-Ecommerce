# ADR-0009: Docker Compose on one host

**Status:** Accepted (owner, 2026-12-24) for Docker Compose; hosting provider Deferred to M9 (OQ-08) · **Date:** 2026-12-24

## Context
The project needs a public demo with HTTPS, a persistent disk and low cost, run by one person.

## Decision
Run nginx, the backend and PostgreSQL with Docker Compose on one Linux host. GitHub Actions builds the images.

## Alternatives considered
- **Kubernetes:** far more operation than three containers need.
- **Managed platform and database:** less maintenance, but recurring cost and limits on disks and networking.
- **Separate static hosting for the frontend:** breaks the same-origin design.

## Rationale
Development and production are similar, the cost is small, and each part can be understood.

## Consequences
The owner is responsible for updates, backups and monitoring. No purchase is made without approval.

## Trade-offs
One host is a single point of failure, and deployments cause a short interruption.

## Revisit when
Availability matters to real users, or one host is no longer sufficient.

## Tóm tắt tiếng Việt
Ba container trên một máy là đủ cho demo và giúp hiểu rõ vận hành. Đánh đổi là single point of failure, nên backup và diễn tập restore là bắt buộc.
