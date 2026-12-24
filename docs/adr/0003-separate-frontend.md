# ADR-0003: Separate frontend and backend

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
The owner requires frontend and backend separation. The product has public pages plus interactive seller and admin areas.

## Decision
Build a React, TypeScript and Vite single-page application that uses the REST API. nginx serves both under one origin.

## Alternatives considered
- **Thymeleaf:** simpler, but does not meet the separation decision.
- **Frontend on another domain:** allows a static host or CDN, but needs CORS and makes cookies harder.
- **Server-side rendered React:** better for search engines, but adds a second server runtime.

## Rationale
The API is a clear contract that can be tested alone. One origin avoids CORS and allows SameSite cookies.

## Consequences
Two builds. The API needs consistent errors and generated types.

## Trade-offs
Product pages are rendered in the browser, so search engine visibility is weaker. Acceptable for a portfolio project.

## Revisit when
Search engine traffic becomes a requirement, or a mobile client is approved.

## Tóm tắt tiếng Việt
Tách frontend và backend để có hợp đồng API rõ ràng. Đặt chung một origin qua nginx nên không cần CORS và dùng cookie an toàn hơn. Điểm yếu là SEO.
