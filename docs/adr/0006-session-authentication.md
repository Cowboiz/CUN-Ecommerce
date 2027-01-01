# ADR-0006: Session authentication with secure cookies

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
The only client is a browser application on the same origin. Locking an account must take effect immediately.

## Decision
Use server-side sessions stored with Spring Session JDBC, an HttpOnly, Secure, SameSite=Lax cookie, and Spring Security's CSRF support for single-page applications.

## Alternatives considered
The options are compared in [SECURITY.md](../SECURITY.md#1-authentication): token in localStorage, access and refresh tokens, and JWT in a cookie.

## Rationale
Immediate revocation, no token readable by JavaScript, and less custom security code.

## Consequences
CSRF tokens must be handled, including refreshing the token after login and logout. Each authenticated request reads the session from the database.

Refined on 2026-12-26 (owner, decision D3 of M2): sessions end through a `security_version` on the account, not through deleted rows. The decision above is unchanged. Rules: [M2_PLAN.md](../M2_PLAN.md#rules-for-security_version).

Refined on 2027-01-01 (owner, decision E4 of M3): an open session never gains the rights of a seller. Each granted SELLER role has a random ID, and only a login after the approval stores it in the session. This replaces "the role is visible at the next request" and "the session ID changes when a user becomes a seller" of M2. `security_version` stays and is checked first. The decision above is unchanged, and the refinement is not implemented yet. Rules: [M3_PLAN.md](../M3_PLAN.md#6-seller-rights-and-sessions).

## Trade-offs
The backend is not stateless. At this scale the cost of the lookup is expected to be small; M8 measures it.

## Revisit when
A mobile app or third-party API client is approved, or session reads become a measured bottleneck.

## Tóm tắt tiếng Việt
Không mặc định dùng JWT. Với một SPA cùng origin, session cookie đơn giản hơn, thu hồi được ngay và JavaScript không đọc được. Đổi lại cần chống CSRF và lưu session ở server.
