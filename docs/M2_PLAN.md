# M2 Plan: Identity and Access Management

Status: **D1 to D12 Accepted** (2026-12-31, [section 1](#1-decisions-for-the-owner)). Done: M2-01 (tables, grants, log settings), M2-02 (registration), M2-03 (login, sessions), M2-04 (rules for roles, audit), M2-05 (password reset, first admin), M2-06 (display name, password change, addresses), M2-07 ([privacy verification](M2_PRIVACY_VERIFICATION.md)), M2-07.2 (narrower rights on `user_account`), M2-08 and M2-09 (screens), M2-10 (acceptance). **M2 is complete.** M2-08 (login screens). In review: M2-09. Everything else is a plan.
Accepted rules are not repeated: requirements in [REQUIREMENTS.md](REQUIREMENTS.md), sessions, passwords and reset in [SECURITY.md](SECURITY.md) and
[ADR-0006](adr/0006-session-authentication.md). This file refines them and marks each addition. Screens: [design/M2_SCREENS.md](design/M2_SCREENS.md).

| State | What |
|---|---|
| Accepted | FR-ID-01 to 05, BR-18, sessions in PostgreSQL, CSRF protection (since M2-03.1 with the token in the session, accepted 2026-12-27), bcrypt through `DelegatingPasswordEncoder`, 72 bytes at most, reset rules, three roles, module table, visual direction |
| Accepted with this plan | D1 task order, D2 log settings and canary tests, D3 `security_version` instead of deleted sessions as the guarantee |
| Accepted for registration (M2-02) | Springdoc (D4), password policy with 15 instead of 12 characters (D5), RL-4a, RL-4b, RL-9 and the life of a counter (D6), contract of `POST /auth/register` with `EMAIL_TAKEN` and `RATE_LIMITED` (D11) |
| Accepted for login (M2-03) | Spring Session JDBC (D4), RL-1, RL-2, RL-3a, RL-3b and the life of their counters (D6), session length (D7), locked account (D8), contract of login, logout and `/auth/me` with `INVALID_CREDENTIALS` and `ACCOUNT_LOCKED` (D11) |
| Accepted for M2-04 | No IP address in the audit log; column `actor_type`; one explicit rule for each endpoint instead of `/admin/**` and `/seller/**`; a correlation ID made by the server in the audit log instead of the request ID (2026-12-28) |
| Accepted for M2-05 | Spring Mail and Mailpit (D4), RL-5a, RL-5b, RL-5c, RL-6, RL-8 and the life of their counters (D6), first admin by an interactive command instead of environment variables (D9), contract of both reset endpoints with `RESET_LINK_INVALID` (D11) (2026-12-28) |
| Accepted for M2-06 | Address model with two levels as text (D10); RL-7 and the life of its counter (D6); contract of the six endpoints below `/me` with `CURRENT_PASSWORD_WRONG` and `ADDRESS_LIMIT_REACHED` (D11); a **completely new session** after a password change instead of a new ID (2026-12-28) |
| Accepted for M2-08 | Form libraries (D4), screens SF-13 to SF-16 (D12) |
| Accepted for M2-09 | Screens SF-11 and SF-12 (D12), with the rules in [M2_SCREENS.md](design/M2_SCREENS.md) (2026-12-31) |
| Deferred | Email verification (FR-ID-07), social login (FR-ID-06), change of email address, real email provider (OQ-13), locking users through the interface (M7), audit search (M7), HTTPS (M9), retention of personal data (OQ-14) |

## 1. Decisions for the owner

The owner accepted **D1, D2 and D3** on 2026-12-26, with the clarifications that are now part of sections 4, 7 and 9. Accepted means approved, not implemented. With M2-02 the owner accepted **D4, D5, D6 and D11 only as far as registration needs them**; the table names the exact part. With M2-03, on 2026-12-27, they accepted D7, D8 and the parts of D4, D6 and D11 that login needs. With M2-05, on 2026-12-28, they accepted D9 and the parts of D4, D6 and D11 that the password reset needs. With M2-06, on the same day, they accepted D10, RL-7 and the rest of D11. **Everything else is Proposed**; the opinion of the review about them is not an approval.

| # | Decision | Proposal | State after the review | Needed before | Owner |
|---|---|---|---|---|---|
| D1 | Tasks | [Section 9](#9-tasks). The command for the first admin is in M2-05, because it needs email and audit | Confirmed, with the move | M2-01 | **Accepted**, owner, 2026-12-26 |
| D2 | Personal data in database errors | Two exact settings ([section 7](#7-audit-and-privacy)) | Confirmed, with canary tests and the limits named | M2-01 | **Accepted**, owner, 2026-12-26 |
| D3 | How sessions end | `security_version` with rules V1 to V8 ([section 4](#4-sessions-and-authorization)) | Confirmed, with rules on renewal and revalidation | M2-01 | **Accepted**, owner, 2026-12-26 |
| D4 | Dependencies | [Section 2](#2-technology) | Recommended; compatibility is proven at first use | First use | **Accepted for springdoc**, owner, 2026-12-26, **Spring Session JDBC**, owner, 2026-12-27, **Spring Mail and Mailpit**, owner, 2026-12-28, **form libraries**, owner, with the brief of M2-08 |
| D5 | Password policy | 15 characters, 72 bytes, blocklist, bcrypt cost 12 ([section 3](#password-policy)) | Changed as asked | M2-02 | **Accepted**, owner, 2026-12-26. Its use at login, change and reset comes with those tasks |
| D6 | Limits | Matrix RL-1 to RL-9 ([section 5](#5-limits)) | Completed as asked | M2-02 | **Accepted for RL-4a, RL-4b, RL-9**, owner, 2026-12-26, **RL-1, RL-2, RL-3a, RL-3b**, owner, 2026-12-27, **RL-5a, RL-5b, RL-5c, RL-6, RL-8 and RL-7**, owner, 2026-12-28, with the life of their counters |
| D7 | Session length | 30 minutes idle, 12 hours in total | Recommended | M2-03 | **Accepted**, owner, 2026-12-27 |
| D8 | Locked account at login | Say so, but only after the correct password | Recommended | M2-03 | **Accepted**, owner, 2026-12-27 |
| D9 | First admin | Interactive command with two proofs of ownership ([section 3](#first-admin)) | Strengthened as asked | M2-05 | **Accepted**, owner, 2026-12-28 |
| D10 | Address model | Two levels and street, as text ([section 8](#8-delivery-address)) | Recommended | M2-06 | **Accepted**, owner, 2026-12-28 |
| D11 | API additions | Seven error codes ([section 6](#6-api)) | Completed as asked | Each endpoint | **Accepted for `POST /auth/register`**, `EMAIL_TAKEN`, `RATE_LIMITED`, owner, 2026-12-26, **for `POST /auth/login`, `POST /auth/logout`, `GET /auth/me`**, `INVALID_CREDENTIALS`, `ACCOUNT_LOCKED`, owner, 2026-12-27, **for `POST /auth/password-reset-requests`, `POST /auth/password-resets`**, `RESET_LINK_INVALID`, **and for the six endpoints below `/me`**, `CURRENT_PASSWORD_WRONG`, `ADDRESS_LIMIT_REACHED`, owner, 2026-12-28 |
| D12 | Screens SF-11 to SF-16 | [Design](design/M2_SCREENS.md) | Published for review | M2-08 | **Accepted**, owner: SF-13 to SF-16 with the brief of M2-08, SF-11 and SF-12 with that of M2-09, 2026-12-31 |

## 2. Technology

Checked on 2026-12-26 in the published POMs, the npm registry and the reference documentation. "Tried" means a disposable copy of the repository with PostgreSQL 18.7.

| Technology | Version | Compatibility |
|---|---|---|
| `spring-boot-starter-session-jdbc` | Boot 4.2.1 manages Spring Session 4.2.0 | **Tried**: starts, stores and finds sessions with the role `cun_app` |
| `spring-boot-starter-mail` | Boot 4.2.1, Angus Mail 2.0.5 | **In use** since M2-05: sending, timeouts and refusals are tested against a real socket (`EmailSenderTests`) |
| Mailpit | 1.35.1, the program from `axllent/mailpit:v1.35.1` in an [image of our own](../infrastructure/mailpit/Dockerfile) | **In use** since M2-05. Development only, reachable from this computer only. The published image has three findings with a fix in the Alpine around it; without Alpine there are none, so no exception is needed |
| React Hook Form, Zod, `@hookform/resolvers` | 7.94.0, 4.6.7, 7.0.29 | Published peer ranges accept React 19 and Zod 4. Not tried |
| springdoc | 3.3.1, test scope | **In use** since M2-02 with Boot 4.2.1; `swagger-annotations` 3.0.0 is the only part in the JAR |

No blocker found. No JWT, Redis, OAuth or message queue. **No dialog library in M2**: the only dialog confirms a deletion, and the native `<dialog>` element keeps
the focus inside by itself. Decide again in M3, when menus and selects come.

`spring.session.jdbc.initialize-schema` is `never`: Flyway creates the two session tables from the script inside the library, plus the grants.

## 3. Data

Module `identity` owns all tables here except `audit_log`. Final columns are fixed by the migration of each task.

| Table | Columns and constraints | Grants for `cun_app` | Task |
|---|---|---|---|
| `user_account` | `id` uuid v7; `email` text UNIQUE, CHECK lower case and at most 254; `password_hash`; `display_name` 1–100; `status` ACTIVE or LOCKED; **`security_version`** integer, starts at 0, never decreases; `created_at`, `updated_at` | INSERT; UPDATE on the columns that may change | M2-01, M2-07.2 |
| `user_role` | PK (user_id, role); CHECK role; `created_at` | INSERT | M2-01 |
| `auth_throttle` (new) | PK (scope, key_hash); `window_start`; `attempts` | INSERT, UPDATE, DELETE | M2-02 |
| `spring_session`, `spring_session_attributes` | From Spring Session | INSERT, UPDATE, DELETE; for the attributes only INSERT | M2-03 |
| `audit_log` (module `audit`) | As in [DATABASE_DESIGN.md](DATABASE_DESIGN.md#audit_log) | INSERT, without `id` and `created_at` | M2-04 |
| `password_reset_token` | user_id FK; `token_hash` UNIQUE; `expires_at`; `used_at`; `created_at` | INSERT, UPDATE, DELETE | M2-05 |
| `address` | user_id FK; `recipient`, `phone`, `province`, `ward`, `street`; `is_default`; partial UNIQUE (user_id) where default | INSERT, UPDATE on the columns that may change, DELETE | M2-06 |

Rules:

- **Email.** Spaces at the ends removed, lower case, ASCII only, stored in that form. So Java and PostgreSQL cannot disagree about "the same address", and a plain UNIQUE replaces the
  index on `lower(email)`. Dots and `+tags` stay: only the provider knows whether they matter.
- **Lifecycle.** ACTIVE ⇄ LOCKED. No deletion in MVP. Nothing in M2 locks an account, but login, reset and every request already respect it.
- **Roles.** Registration always gives CUSTOMER, set by the service. The request type has no field for a role, so a sent one has no effect. SELLER comes from shop approval (M3), ADMIN from the command.

### Password policy

**Accepted (D5), replaces the minimum of 12.** In use for registration.

| Rule | Exact meaning |
|---|---|
| Normalise | Unicode NFC, once, before every other step, at registration, login, change and reset. Nothing is trimmed; spaces count |
| At least 15 characters | Counted as **Unicode code points after NFC**: Java `codePointCount`, JavaScript `[...text.normalize('NFC')].length`. So "ế" is one character on every system |
| At most 72 bytes | UTF-8 bytes after NFC, checked before bcrypt. A longer password is **refused, never cut**. Spring's encoder also refuses it (tried with 75 bytes) |
| Not common | The whole password, in lower case, is compared with a list stored with the application; also with the email address. No check of parts |
| Not demanded | Capital letters, digits, symbols, regular changes |
| Supported | Password managers, automatic filling, pasting, showing the password |
| Stored | `DelegatingPasswordEncoder`, `{bcrypt}` with cost 12. If the server that is chosen in M9 needs much more than 250 ms, measure and decide again; never below 10 |

**Characters and bytes.** The two limits never contradict each other: 15 characters need at most 60 bytes. But the maximum depends on the letters: 72 plain letters, or as few as 24 Vietnamese letters with three bytes each ("ế"), or 18 emoji.
The message therefore says "too long" without a number. Hashing the password first with SHA-256 would remove the limit, but it is easy to do wrong and an own construction. Argon2id has no such limit, and the stored prefix allows a later change; it needs another library.

**List of common passwords.** Most known lists contain mainly short passwords, which the minimum already refuses. CUN stores only entries that pass the length rule:

| Part | Content |
|---|---|
| [common.txt](../backend/src/main/resources/passwords/common.txt) | 341 entries with 15 or more characters, from the first 300,000 ranks of `xato-net-10-million-passwords-1000000.txt` in SecLists 2026.2, MIT licence (text and checksum of the source in the file) |
| [cun.txt](../backend/src/main/resources/passwords/cun.txt) | Written by hand: phrases with "cun" and common Vietnamese ones, with and without accents |
| Code | Whole password repeats a part of up to 4 characters, follows a keyboard row or the alphabet, or equals the email address |

Entries with `@` were left out, because they could be real addresses. Update: `scripts/update-common-passwords.ps1` with a newer version, then review the difference; look at it once a year and before M9. The application does not start without the list.
**It is small on purpose and does not know every leaked password.** A service that knows more would receive a part of the hash of each password; decide before production (PG-4).

| Guidance | CUN | Difference |
|---|---|---|
| NIST SP 800-63B-4: at least 15 as only factor, code points counted, NFC, blocklist, no composition, no regular change, no cutting, paste allowed | Same | — |
| NIST: should accept at least 64 characters | 64 plain letters yes, 64 Vietnamese letters no | **Not met**, because of bcrypt |
| NIST: at most 100 consecutive failures, then disable the password | Limits by time, no permanent stop | **Not met** on purpose ([section 5](#5-limits)) |
| OWASP: below 15 without a second factor is weak | 15 | — |
| OWASP: Argon2id for new systems; bcrypt with cost 10 or more and 72 bytes for older ones | bcrypt, cost 12 | bcrypt was accepted for simplicity |

CUN takes these documents as advice and does not claim conformity.

### Registration

**Implemented in M2-02.**

```mermaid
sequenceDiagram
    participant C as Client
    participant N as nginx
    participant W as Security and web
    participant S as RegistrationService
    participant D as PostgreSQL
    C->>N: POST /auth/register
    N-->>C: 413 over 64 KiB, 429 when over RL-4a
    N->>W: with the real address of the client
    W-->>C: 403 without CSRF token, 413, 400 for wrong values
    W->>S: normal form of email, password, name
    S->>D: count the attempt (own commit)
    S-->>C: 429 when over RL-4b
    S->>S: wait for a free processor (RL-9), then bcrypt without a connection
    S->>D: one transaction: account if the email is free, role CUSTOMER
    S-->>C: 201 User, or 409 EMAIL_TAKEN
```

- **Which refusal comes first** (tested):

  | # | Where | Check | Answer |
  |---|---|---|---|
  | 1 | nginx | `Content-Length` over 64 KiB. Does not count for RL-4a, because nothing is read or passed on | 413 |
  | 2 | nginx | RL-4a | 429 |
  | 3 | nginx | Body in chunks, counted while it arrives; the backend is not asked before the end | 413 |
  | 4 | Backend | CSRF token, before the first byte of the body is read | 403 |
  | 5 | Backend | Media types; then size again, while reading | 415, 406, 413 |
  | 6 | Backend | JSON to its end, and types | 400 `MALFORMED_REQUEST` |
  | 7 | Backend | Values | 400 `VALIDATION_FAILED` |
  | 8 | Backend | RL-4b, RL-9, then bcrypt | 429 |

  Text after the JSON that is wrong ends the reading at once, so a large body of this kind can get 400 from the backend instead of 413. Neither costs a count or a calculation.
- The counter commits first and by itself. A taken email, an error or a crash afterwards does not give the attempt back.
- A taken email costs one bcrypt calculation too. The code does not look first whether the address exists: two requests could both get "no", so only the unique constraint decides.
- Settings: `cun.identity.registrations-per-address` and `cun.identity.password-hashing` in [application.yml](../backend/src/main/resources/application.yml). Cost 12 is a constant, because a setting could lower it unnoticed.

### First admin

**Problem.** Without email verification, an account with the address of the operator may belong to somebody else, who knows its password. Giving ADMIN by email address alone would make that person the admin.

**Accepted (D9), built in M2-05:** a privileged command, never an endpoint. It needs access to the server and an interactive terminal, and both proofs: the password shows control of the **account**, the code control of the **mailbox**.

1. The operator registers normally and starts the application with `--cun.command=grant-first-admin`. No web server starts. Without this option the code does not exist in the running application.
2. The command stops if an ADMIN exists, if there is no terminal, or if email is not configured.
3. It asks for the email and, hidden, the password. Unknown, locked and wrong get the same message. After 3 tries it ends.
4. It sends a random code to that mailbox, valid 10 minutes, kept only in memory. The operator types it.
5. It shows account ID, registration time and environment, and asks to type `GRANT ADMIN`.
6. One transaction: advisory lock; check again that no ADMIN exists; lock the account; check that it is ACTIVE and its `security_version` is the one from step 3; add the role; version + 1; end open reset links; audit entry with the actor "command".
7. All sessions of the account end. The operator logs in again.

- **Mistakes and repeats.** Two commands at once: the lock lets one win. A second run is refused. Every abort before step 6 changes nothing.
- **Secrets.** Email, password and code are never arguments, environment variables or log lines, so they are not in the shell history or the list of processes. In a container it needs `docker compose run` with a terminal.
- **It prevents mistakes, not a malicious operator:** somebody with the database password can change the role directly.
- **Residual risk.** Somebody can still occupy the address first; then the operator cannot register, and uses password recovery to take the account over before step 1. Later, whoever controls the mailbox can reset the admin's password.
  The [gates before production](ROADMAP.md#gates-before-production) PG-1 to PG-3 cover this: email verification, a second factor for admins, and a way back if the only admin is lost.

### Transactions and races

| Case | One transaction | Two at the same time |
|---|---|---|
| Register | Account, role | `INSERT ... ON CONFLICT DO NOTHING`; no row means 409. No exception, so nothing can be logged |
| Login | None around bcrypt: it would hold a connection for a quarter of a second | The attempt is counted **before** the check, so parallel guesses cannot pass the limit |
| Change password, reset, lock, change of roles | See [section 4](#transactions-and-parallel-requests) | See there |
| Default address | Lock the account row (`FOR NO KEY UPDATE`), remove the old default, set the new one | They wait for each other; the last wins; the index is the last protection |
| Number of addresses | Same lock, then count | The limit of 20 holds |

Every transaction of `identity` locks its account row first, then its tokens or addresses. They lock one account and no row of another module, so the [lock order](DATABASE_DESIGN.md#lock-order) stays as it is.

## 4. Sessions and authorization

```mermaid
sequenceDiagram
    participant B as Browser
    participant F as Security filters
    participant I as identity
    participant D as PostgreSQL
    B->>F: GET /auth/me
    F-->>B: 401 and cookie XSRF-TOKEN
    B->>F: POST /auth/login with X-XSRF-TOKEN
    F->>I: email, password
    I->>D: count the attempt, read account
    I->>I: compare with bcrypt
    I->>D: new session: account ID, version, login time
    I-->>B: 200, session cookie, CSRF cookie removed
    B->>F: GET /auth/me
    F->>D: session, then account and roles
    F-->>B: 200 and new XSRF-TOKEN
```

**Why a version and not only deleted sessions.** The accepted design deletes a user's sessions in the transaction that changes the password. Tried with Spring Session 4.2.0:

| Tried | Result |
|---|---|
| Delete sessions, then the transaction fails and is undone | The sessions are gone anyway: the library uses its own transaction (`REQUIRES_NEW`) |
| 8 password resets at once with 4 database connections | All 8 fail: each holds one connection and waits for a second |
| Raise `security_version` instead | All 8 succeed; the old session gets 401 at once although its row still exists |

ADR-0006 stays: sessions remain in PostgreSQL through Spring Session. Two things are now separate:

| | Logical end | Physical end |
|---|---|---|
| What | The version of the account is no longer the one in the session | The row is deleted |
| When | At the commit of the change | After the commit, or when Spring Session removes expired rows |
| If it fails | The whole change is undone | Nothing: the row is useless |
| Guarantees security | **Yes** | No |

### Rules for `security_version`

| # | Rule |
|---|---|
| V1 | It changes only through `security_version = security_version + 1` inside an `UPDATE`, never by reading in Java and writing back |
| V2 | It changes in the **same statement or transaction** as: password change, password reset, lock, unlock, removal of any role, new ADMIN role. A new SELLER role (M3) does not change it: nobody is logged out for opening a shop. Until 2027-01-01 this rule also said that the role is visible at the next request; E4 of M3 replaced that ([below](#new-seller-role-requirement-for-m3)) |
| V3 | If that transaction is undone, the version is unchanged and all sessions continue |
| V4 | Every request that needs a login compares it with the database, before any authority exists. No cache |
| V5 | If the account cannot be read, the request ends with an error. It never continues as logged in, and never as a guest |
| V6 | Roles and status come from the same query, never from the session. A removed role is therefore gone even if somebody forgot V2. From M3-01 on, SELLER also needs the ID of the grant in the session (E4 of M3): this only takes rights away, it never adds them |
| V7 | A session gets the version that was read **together with the password hash**, never one read later |
| V8 | It never decreases and is never sent to a client |

**Renewal after a password change.** The session that changed the password continues, but only for its own change:

1. The transaction runs `UPDATE ... SET security_version = security_version + 1 ... RETURNING security_version`. The returned number belongs to exactly this change.
2. After the commit, this browser gets a **completely new session** with **that returned number** and the old time of the login; the old row is deleted. The code never reads the version again for this purpose. A new ID alone is not enough: a request that is still running could write the old session back.
3. If another security event commits between 1 and 2, such as a lock or a reset, the database is already one further. The renewed session carries the older number and gets 401 at its next request. That is correct.

Reading the current version in step 2 would be the mistake: the session would receive the number of the other event and survive a lock or a reset. If step 2 fails, the password is changed and the user logs in again. The answer 204 says that the password was changed, not that the session lives on. So the new session is stored **before** the answer is sent; if that fails, the answer is still 204, but it removes both cookies.

**The client after 204:** `GET /auth/me`, as after a login. 200 gives the new CSRF token; 401 means "log in with the new password".

### Transactions and parallel requests

All changes begin by locking the account row (`FOR NO KEY UPDATE`), so they run one after another. PostgreSQL checks the `WHERE` conditions again after waiting.

| Operation | Conditions in the transaction | Writes |
|---|---|---|
| Change password | Account ACTIVE; version equals that of this session | Hash, version + 1, open reset links ended, audit entry. Afterwards this browser gets a new session with the version returned by this update |
| Add, replace or delete an address | Account ACTIVE; version equals that of this session; for a new one, fewer than 20 | Address; the old default first, if another one takes its place |
| Create reset link | Account ACTIVE | Older links ended, hash of the new token |
| Use reset link | Token unused, not expired; account ACTIVE | Token used, hash, version + 1, other links ended, audit entry |
| Lock (M7) | Not locked yet | Status, version + 1, open links ended, audit entry |
| Role added or removed | Role is missing or present | Role, version + 1 (except new SELLER), audit entry |

| At the same time | Result |
|---|---|
| Login and password change, reset or lock | Login reads hash, status and version at once, calculates bcrypt without a transaction, then **reads the version again** and refuses with `INVALID_CREDENTIALS` if it changed. If the change commits after that, the new session carries the old version and fails at its first request (V4, V7) |
| Password change, then lock or reset before the session is renewed | The renewed session has the version of its own change, which is old: 401 |
| Two uses of one link | One wins, the other gets `RESET_LINK_INVALID` |
| Two password changes in two sessions | The first wins. The version of the second session is old: 401 |
| Password change and reset | If the reset is first, the change gets 401. If the change is first, the link has ended |
| Reset and lock | Lock first: the link no longer works. Reset first: the lock comes after it, and the new password does not help |
| New link while the old one is used | They wait for each other. Use first: a new link is created afterwards. New link first: the old one is refused |

### Requests that are already running

The check happens once, at the start of a request. A request that passed it can finish with its old rights after a revocation commits, and **there is no upper limit for how long**: it can wait for a lock or a connection, call another system, or send a large answer. The version
stops the *next* request, not the running one.

Where that matters, the operation checks again **inside its own transaction**: it locks the account row `FOR SHARE` and compares status, role and version. Revocations lock the same row `FOR NO KEY UPDATE`, so one waits for the other: either the operation commits first, or it sees the revocation and is refused with 401.

| Kind of operation | Check in the transaction |
|---|---|
| Password change, reset, granting ADMIN (M2) | Yes; they lock the row anyway |
| Changing addresses (M2) | Yes; they lock the row anyway |
| Decisions of admins, locking users, settings, refunds (M3, M6, M7) | **Required** |
| Checkout, order status by the seller, stock and price changes (M3 to M5) | The milestone decides for each operation and writes the reason into its plan |
| Reading, display name | No. The statement for the name writes nothing else, so it cannot undo a security change |

- Other modules call the public API of `identity` for this and never read its tables.
- The account lock comes **before** all locks of the [lock order](DATABASE_DESIGN.md#lock-order). The first milestone that uses it outside `identity` adds it there and tests it for deadlocks.
- Background jobs and payment notifications have no user session and use their own rules.

### New SELLER role: requirement for M3

**Replaced on 2027-01-01 by E4 of M3 ([design](M3_PLAN.md#6-seller-rights-and-sessions), owner).** The aim stays: an ID that was learned earlier must not become a seller session. The way changed, because a new session ID goes to whoever asks first, which can be the wrong person. Now an open session never gets seller rights; only a login after the approval does, and nobody is logged out. Built in M3-01. The text below is the old requirement, kept as history.

**Mandatory for M3:** when a user gets the SELLER role, the ID of their session changes before the first request with seller rights is answered. An ID that somebody learned while the account was only a customer must not become a seller session. The roadmap contains this as an acceptance criterion.

An admin approves the shop in another session, so the change has to happen at the next request of the user. M3 designs how, and must solve one detail: a page often sends several requests at once, and those with the old ID must not log the user out.

### Session details

- The session holds four plain values: account ID, version, login time, CSRF token (the fourth accepted 2026-12-27). M3-01 added a fifth, the ID of the seller grant or `none` (E4 of M3). Sessions without it stay valid, as customers. No email, role, hash or Java object, so a new release can still read old sessions. A small `SecurityContextRepository`, [AccountSession](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AccountSession.java), writes and reads them.
- The check costs one short query for each request with a login. M8 measures it. Public pages do not need it.
- **New session** at login and after a password change; the second one keeps the time of the login. A session exists only after login, so nobody can prepare one for a victim.
- **End:** logout; 30 minutes without a request; 12 hours after login; password change (other sessions); reset, lock, removed role or new ADMIN (all). Spring Session removes expired rows every minute.
- **CSRF.** See [section 6](#csrf-for-the-client).
- **Authorization.** Deny by default. One rule for each endpoint in [EndpointRules](../backend/src/main/java/com/cun/ecommerce/config/EndpointRules.java): public, login, or one role. No wildcards, by the brief of M2-04: `/admin/**` would open a new endpoint before anybody has thought about it. [EndpointCheck](../backend/src/main/java/com/cun/ecommerce/config/EndpointCheck.java) refuses an endpoint that only the rule of another one matches. Each module adds the owner to its query, from the session.
- **Locked account.** Spring normally checks the status *before* the password and would reveal it to anybody. CUN checks it after (D8). A locked account gets no reset link, without saying so.

| Cookie | Local HTTP | Production |
|---|---|---|
| Session | `CUN_SESSION`; HttpOnly, SameSite=Lax, path `/` | Also `Secure`; name `__Host-CUN_SESSION`, which browsers accept only with `Secure`, path `/` and no domain |
| `XSRF-TOKEN` | Readable by JavaScript on purpose; SameSite=Lax | Also `Secure` |

`Secure` is on unless a local setting switches it off, so a forgotten setting fails closed.

## 5. Limits

RL-4a, RL-4b and RL-9 are **Accepted** and implemented for registration (M2-02), RL-1, RL-2, RL-3a and RL-3b for login (M2-03), RL-5a to RL-6 and RL-8 for password reset and first admin (M2-05), RL-7 for the password change (M2-06). The numbers are configurable. They are starting points, not measured values.

| # | Protects | Key | Limit | Where | Counts | Over the limit |
|---|---|---|---|---|---|---|
| RL-1 | Login | Account **and** IP | 5 in 15 minutes | PostgreSQL | Failed tries | 429 |
| RL-2 | Login | Account | 20 in 1 hour | PostgreSQL | Failed tries from all IPs | 429 |
| RL-3a | Login | IP | 10 per minute, burst 10 | nginx | All requests | 429 |
| RL-3b | Login | IP | 100 in 1 hour | PostgreSQL | Failed tries for all accounts, against one password tried on many accounts | 429 |
| RL-4a | Registration | IP | 5 per minute, burst 5 | nginx | All requests | 429 |
| RL-4b | Registration | IP | 10 in 1 hour | PostgreSQL | Valid requests, also when the email is taken | 429 |
| RL-5a | Reset request | IP | 5 per minute, burst 5 | nginx | All requests | 429 |
| RL-5b | Reset request | IP | 10 in 1 hour | PostgreSQL | Valid requests | 429 |
| RL-5c | Reset request | Account | 3 in 1 hour (accepted) | PostgreSQL | Valid requests | **Silent 202**, no email |
| RL-6 | Use of a reset link | IP | 10 per minute, burst 10 | nginx | All requests | 429 |
| RL-7 | Change password | Account | 5 in 15 minutes | PostgreSQL | Wrong current password | 429 |
| RL-8 | Admin command | Run of the command | 3 | Memory | Wrong password or code | Ends |
| RL-9 | Processor time | Whole server | bcrypt calculations at once = number of processors; wait at most 2 seconds | Memory | Running calculations | 429, `Retry-After: 5` |

RL-6 needs no counter in the database: a token has 256 random bits, and bcrypt runs only for a valid one.

**Life of a counter**

| Moment | What happens |
|---|---|
| Before bcrypt | The try is counted first. Order: RL-3b, RL-1, RL-2. **It stops at the first refusal**, so somebody who is stopped by RL-1 cannot use up RL-2 of the victim |
| Correct password | RL-1 of this pair is deleted; RL-2 and RL-3b go down by one, because this was no failure. RL-7 also only goes down by one: four mistakes stay four |
| Wrong password | Nothing more: it is already counted |
| Crash in between | The try stays counted. That is the safe side |
| Password reset | RL-2 and RL-7 of the account are deleted, and RL-1 for the IP that did the reset. RL-1 of other IPs cannot be found, because account and IP are hashed together; they end after 15 minutes |
| End of the window | The next try starts again at 1. Windows are fixed and begin with the first try; a refused try does not extend them |
| Cleaning | A job deletes ended windows every hour, so a row lives at most about 2 hours |

- **RL-7** comes after the check of the new password, so a new password that is too short costs no try. A server that is busy (RL-9) keeps the try counted, as at the login.
- **Parallel requests.** One statement checks the window, counts and answers: `INSERT ... ON CONFLICT DO UPDATE ... RETURNING attempts`. Tried five times with 50 parallel tries and a limit of 5: exactly 5 passed each time.
- **Unknown accounts** are counted in the same way, with the same answer, and also cost one bcrypt calculation with a made-up hash. So neither 429 nor the time reveals an account.
- **Keys** are SHA-256 values of the normalised email or the IP. That is a pseudonym, not anonymity: an IP can be found by trying all. It keeps readable addresses out of the table; the short life does the rest.
- **Before expensive work:** nginx, then size and form of the request, then the counters, then RL-9, then bcrypt. RL-9 also helps against many IPs with many invented addresses, which no single counter sees.
- **Lock-out attack.** No limit locks an account for good. RL-1 does not disturb the owner on another IP. An attacker with four or more IPs can fill RL-2 and stop new logins for up to an hour, again and again. Then open sessions continue, and a password reset
  deletes the counters. Accepted for MVP; a challenge or known devices could improve it later.
- **Guesses in the worst case:** 20 per hour, 480 per day for one account. Together with 15 characters and the blocklist this is slow, but above the 100 of NIST.
- **Fixed windows** allow up to twice the number around the border of two windows. Accepted for simplicity.
- **PostgreSQL unreachable:** no login at all, never a login without counting.
- **Trusted proxy.** nginx replaces `X-Forwarded-For` with the address it sees (since M1-11). The backend uses the header only in the container setup (`server.forward-headers-strategy=native`), where nothing else can reach it; the local profile ignores it.
  A second proxy, such as a CDN, must be added on purpose in M9, otherwise all visitors would share one counter. The backend counts IPv6 by /64 network, nginx by single address; look at this again with the host (M9).
- **Shared addresses.** Many people can share one IP (mobile networks, companies), and in Docker Desktop all requests seem to come from one. So limits per IP are higher. Look at them again with real traffic.
- **nginx** counts in memory and forgets at a restart. That is enough against floods; the exact limits are in PostgreSQL. No Redis.

## 6. API

Base `/api/v1`, JSON. This is the complete design for M2. Accepted and built: all of it; [API_CONTRACT.md](API_CONTRACT.md) keeps the general rules. Once built, the generated OpenAPI document is the authority.

| Endpoint | Access | Request | Success | Own errors |
|---|---|---|---|---|
| `POST /auth/register` | Public | `RegisterRequest` | 201 `User`, no `Location` | 409 `EMAIL_TAKEN`, 429 |
| `POST /auth/login` | Public | `LoginRequest` | 200 `User`, session cookie | 401 `INVALID_CREDENTIALS`, 403 `ACCOUNT_LOCKED`, 429 |
| `POST /auth/logout` | User | — | 204, session cookie removed | 401: the client treats it as done |
| `GET /auth/me` | Public | — | 200 `User` | 401 `UNAUTHENTICATED`. Sets `XSRF-TOKEN` if the browser has none, or not the one of its session |
| `POST /auth/password-reset-requests` | Public | `{ email }` | 202 without body, always | 429 (per IP only) |
| `POST /auth/password-resets` | Public | `{ token, newPassword }` | 204, no login | 400 `RESET_LINK_INVALID`, 429 |
| `PATCH /me` | User | `{ displayName }` | 200 `User` | — |
| `PUT /me/password` | User | `{ currentPassword, newPassword }` | 204 and a new session cookie; `XSRF-TOKEN` removed | 400 `CURRENT_PASSWORD_WRONG`, 429 |
| `GET /me/addresses` | User | — | 200 `{ "items": [Address] }`, default first, then newest; at most 20, so no pages | — |
| `POST /me/addresses` | User | `AddressRequest` | 201 `Address`, `Location` | 409 `ADDRESS_LIMIT_REACHED` |
| `PUT /me/addresses/{id}` | Owner | `AddressRequest` | 200 `Address` | 404 |
| `DELETE /me/addresses/{id}` | Owner | — | 204 | 404 |

Every endpoint can also answer 400 `VALIDATION_FAILED` or `MALFORMED_REQUEST`, 403 `CSRF_TOKEN_INVALID` (not `GET`), 415 and 500; endpoints for users also 401.

**Ownership.** `/me` always means the account of the session. No request contains a user ID. The query for an address contains the owner; an address of somebody else is 404, the same as a missing one, for admins too.

### Types

| Type | Fields |
|---|---|
| `RegisterRequest` | `email`, `password`, `displayName`; all required |
| `LoginRequest` | `email`, `password`; both required |
| `User` | `id` (UUID), `email`, `displayName`, `roles` (list of `CUSTOMER`, `SELLER`, `ADMIN`) |
| `AddressRequest` | `recipient`, `phone`, `province`, `ward`, `street`; `isDefault` optional, false if missing |
| `Address` | `id` and all of `AddressRequest`; `phone` in stored form |

```json
{ "id": "0193f0a1-0000-7000-8000-000000000001", "email": "an@example.com", "displayName": "An", "roles": ["CUSTOMER"] }
```

| Field | Rule |
|---|---|
| `email` | 3–254 characters, one `@`, ASCII; normalised as in section 3 |
| `password`, `newPassword` | [Password policy](#password-policy). Login checks only: present, at most 72 bytes |
| `displayName`, `recipient` | 1–100 after trimming, no control characters |
| `token` | 43 characters from `A-Z a-z 0-9 _ -`; any other text is also `RESET_LINK_INVALID` |
| Address fields | [Section 8](#8-delivery-address) |
| Unknown fields, such as `role` or `email` in `PATCH /me` | Ignored, without effect |

The client checks length itself, so a `VALIDATION_FAILED` for a password that passed there means "too common". No further code is needed, and the client still does not read texts.

### The seven new codes

| Code | Status | When exactly | Reveals | What the client does |
|---|---|---|---|---|
| `EMAIL_TAKEN` | 409 | Registration with an address that has an account, in any letter case | That the account exists (accepted, limited by RL-4) | Message at the field, link to login |
| `INVALID_CREDENTIALS` | 401 | Unknown address or wrong password, also for a locked account; password changed during the login | Nothing | Neutral message. Not `UNAUTHENTICATED`, which means "log in first" |
| `ACCOUNT_LOCKED` | 403 | Correct password, account locked. No session is created | Only to somebody who knows the password | Explain |
| `RESET_LINK_INVALID` | 400 | Token malformed, unknown, used, expired, replaced, or the account is locked | Nothing | Offer a new link |
| `CURRENT_PASSWORD_WRONG` | 400 | Password change of a logged-in user. Not 401, because the session is valid | — | Message at the field |
| `ADDRESS_LIMIT_REACHED` | 409 | The 21st address | — | Explain |
| `RATE_LIMITED` | 429 | Section 5, from nginx or the backend; always with `Retry-After` in seconds | Nothing | Show the waiting time |

```http
HTTP/1.1 429 Too Many Requests
Content-Type: application/problem+json
Retry-After: 720
X-Request-ID: 5f0c2c1e9a7b4d0f8e6a1b2c3d4e5f60

{ "type": "about:blank", "title": "Too Many Requests", "status": 429, "detail": "Too many attempts. Try again later.",
  "instance": "/api/v1/auth/login", "code": "RATE_LIMITED", "requestId": "5f0c2c1e9a7b4d0f8e6a1b2c3d4e5f60" }
```

nginx must send exactly this form too, with its own request ID; otherwise the client of M1 calls the answer invalid. The [error format](API_CONTRACT.md#errors) itself does not change.

### CSRF for the client

**Accepted 2026-12-27 (M2-03.1):** with a session, only the token stored in this session is valid. The cookie only carries it to JavaScript. A guest has no session, so there the header is compared with the cookie.

| Request with a change | Valid token |
|---|---|
| With a session | The one stored in this session. Not one from the time as a guest, from another session, or an invented pair |
| Without a session (registration, login) | Cookie and header are the same |
| Session without a stored token | None. `GET /auth/me` answers 401 and ends the session; the user logs in again |
| Database cannot be read | 500, never the rule for guests |

Only the header counts. A parameter in the address, a form or the body is no token.

Every `POST`, `PUT`, `PATCH` and `DELETE` needs the header `X-XSRF-TOKEN` with the value of the cookie, also the public ones. Tried: login **removes** the cookie and gives no new one, so the next change without step 3 gets 403. Logout does the same by design of Spring Security.

1. When the application starts: `GET /auth/me`. 401 is normal for a guest; the cookie is there now.
2. `POST /auth/login` with the header.
3. **Always** `GET /auth/me` afterwards. It gives the user and the new token.
4. `POST /auth/logout`, empty all cached data, then `GET /auth/me` again.
5. The same after `PUT /me/password`.
6. On `CSRF_TOKEN_INVALID`: `GET /auth/me`, then repeat the request **once**. The first try had no effect, because the check comes before everything else.
7. **One after the other:** login, logout, password change and the `GET /auth/me` after them never overlap with each other, also not between tabs.

Step 7 exists because a `Set-Cookie` names a cookie, not a session. Answers can arrive in the wrong order:

| Late answer of the old session, after a new login | Effect on the browser |
|---|---|
| `GET /auth/me` 200, token cookie was right | None |
| `GET /auth/me` 401, because the session was revoked | None: the server deletes only the row and sends no cookie |
| `GET /auth/me` 200, token cookie was missing | Token of the old session. Refused with 403, then repaired by step 6 |
| Logout 204 | The new session cookie is gone. The new session stays in the database until its 30 minutes end, and the user must log in again |

The server cannot prevent the last two. In no case does an old session work again.

**Acceptance criteria for the client** (owner, 2026-12-29), for M2-08 and, with the password change, M2-09:

- Login, logout, password change and the `GET /auth/me` that belongs to each run strictly one after the other, for all tabs of the browser together. A disabled button in one tab is not enough.
- Tested with two tabs: login, logout and password change started at the same time; a password change that overlaps a logout, with the answers in both orders.
- A late answer of an ended session brings back neither the user nor cached data that was removed.
- After a password change the client always asks `GET /auth/me`. 204 does not promise a session: without one, or with an empty one, the answer is 401 and the user logs in again.

After registration the page logs in with a second request, so only one place creates sessions.

**FR-ID-03 means the display name.** The email address is shown but cannot be changed in M2: without verification a typing mistake would lock the user out.

## 7. Audit and privacy

| | Audit log (database) | Technical log |
|---|---|---|
| Question | Who did what, and when? | What happens in the system? |
| M2 content | Password changed, password reset, first admin granted | Login success and failure, limits reached, denied access, email not sent |
| Written | In the same transaction as the action | Immediately |
| Person | Account ID, or "command". No IP address | Account ID if known; IP address for security events |
| Reader | Admin (M7) | Operator |

Never in either: passwords, hashes, reset tokens or links, session IDs, CSRF tokens, addresses, phone numbers, email addresses. `AuditApi` takes an action from a fixed list and refuses to run outside a transaction (`MANDATORY`), so an undone action leaves no entry.
A role that is added or removed and, from M7, a lock are recorded as well.

**Leak of email addresses through database errors.** Tried with a duplicate email:

| Setting | Response | Log of the backend | Log of PostgreSQL |
|---|---|---|---|
| Today | Clean | **Email** (Hibernate prints the detail of the error) | **Email** |
| Hibernate logger off | Clean | Clean, but all its warnings are gone | **Email** |
| Driver option `logServerErrorDetail=false` | Clean | Clean, constraint name still visible | **Email** |
| That, and `log_error_verbosity=terse` in PostgreSQL | Clean | Clean | Clean |

**Accepted (D2):** the last row, tried again in exactly this form:

```yaml
# backend/src/main/resources/application.yml
spring.datasource.hikari.data-source-properties:
  # The driver leaves out the parts of a database error that quote values.
  logServerErrorDetail: false
```

```bash
# infrastructure/postgres/start.sh, last line
exec docker-entrypoint.sh postgres -c log_error_verbosity=terse
```

| Setting | Removes | Keeps |
|---|---|---|
| `logServerErrorDetail=false` | Detail, hint and position from the text of the exception, for everybody who logs it | Main message, constraint name, SQLState; Hibernate's logger stays on |
| `log_error_verbosity=terse` | `DETAIL`, `HINT`, `CONTEXT` in the log of the server | Main message, and the statement with `$1` instead of values |

Seen in both logs: `duplicate key value violates unique constraint "user_account_email_key"`, and `SQLState 23505` in the backend. As an argument of the start, the second setting also reaches existing volumes when their container is replaced. No data changes.
[LoggableException](../backend/src/main/java/com/cun/ecommerce/common/LoggableException.java) stays as it is, and no logger is switched off.

Registration uses `ON CONFLICT`, so the usual duplicate causes no error at all. The settings are the second protection.

**What the two settings do not cover.** They remove the two leaks that were found. They do **not** prevent every leak of personal data. Tried on PostgreSQL 18.7 with `terse` and bound parameters, except where noted:

| Way into the log | Result | Protection in CUN |
|---|---|---|
| Duplicate, failed check, text too long | Value absent | The two settings |
| Value of the wrong type, `$1::uuid` or `$1::int` | **Value in the main message**, even with `terse` | Convert and validate in Java before SQL; review native SQL for casts of input |
| `RAISE` in a function that names a value | **Value in the main message** | No value in `RAISE` |
| Failing statement with the value written into the SQL text | **Whole statement in the log** | Bound parameters only; no SQL built from input |
| `log_statement = all`, value in the SQL text | **Whole statement in the log** | Stays `none`, the default; the same reason |
| Slow-query log (`log_min_duration_statement`) | Default verbosity: **parameters in the log**. With `terse` or `log_parameter_max_length = 0`: absent | Off by default. Whoever switches it on also sets `log_parameter_max_length = 0`, so that it does not depend on `terse` |
| `log_parameter_max_length_on_error` | 0 by default, no parameters | Stays 0 |

In effect in the server and checked by a test: `log_parameter_max_length = -1` (the default: complete parameters, but **only** in lines of statement or slow-query logging, which are both off) and `log_parameter_max_length_on_error = 0` (never with an error). So today neither writes a parameter. The first one stays at its default
on purpose; it becomes important only when somebody switches one of the two logs on.

In the backend, these loggers can print bound values by design. Tried in M2-01, one logger at a time, with the canaries of the tables. The normal levels are INFO, and a test checks them:

| Logger | Level | Found | Rule |
|---|---|---|---|
| `org.hibernate.orm.jdbc.bind` | TRACE | **Bound values** | Never outside a developer's computer with invented data |
| `org.springframework.jdbc.core` | TRACE; nothing at DEBUG | **Bound values** | Same |
| `org.postgresql` | TRACE; nothing at DEBUG | **Bound values** | Same |
| `org.springframework.web` | DEBUG and TRACE | **Bodies of requests** | Same |
| `org.hibernate.orm.jdbc.extract` | TRACE | Nothing, but the test reads no account; by design it prints results | Same |
| `org.springframework.security`, `org.springframework.session` | TRACE | No password, email, hash, session ID or CSRF token of a normal request. But Spring Security writes the **whole address with its parameters**, so a value that a client wrongly puts there is in the log | Off. The application itself logs only the path. Never put a secret into an address |
| `org.eclipse.angus.mail`, `jakarta.mail` | TRACE | **The whole email, so the address and the reset link** (M2-05) | Fixed at INFO in `application.yml`, so a lower level for everything does not include them |
| `org.hibernate.SQL`, `show_sql` | DEBUG | `?` instead of values | Off, because it floods the log |

A failed batch: the driver puts the statement with its values into its error text. With `logServerErrorDetail=false` they are absent, and a canary test keeps it so.

**Canary tests.** A canary is an invented value that exists nowhere else, such as `canary-<random>@example.test`, with another one for name, phone, street, password and token. Each task sends them through its flows; M2-07 repeats all together.

| Place | How it is searched | Proof that the search works |
|---|---|---|
| HTTP response | Status, all headers and body of real requests: duplicate, wrong type, too long, unexpected error. An answer may contain the user's own data only where the contract says so | The expected error code is present |
| Application log | Complete output of a separate process, JSON format | The line of this request ID is present |
| Hibernate and driver | Real violations of a unique, check and length rule, and a failed batch, without `ON CONFLICT` | Constraint name and SQLState are present |
| PostgreSQL log | Complete log of the disposable container, after the same violations | Constraint name is present |
| Effective settings | The test reads `log_error_verbosity`, `log_statement`, `log_min_duration_statement` and both `log_parameter_max_length*` from the running server, and the levels of the loggers above | Values are compared with this section |

Every search is also run once against a copy with the protection removed and must fail there. Casts and `RAISE` cannot be made safe by a setting, so a test shows for each endpoint that wrong types are refused **before** SQL.

**Diagnostics stay.** Error class, stack frames, constraint name, SQLState, statement with `$1`, account ID and request ID remain. No logger is switched off.

Work outside a request, such as sending email, uses `LoggableException` too, because messages of mail errors contain the recipient.

### Password reset

```mermaid
flowchart LR
    R[Request] --> C{IP limit} -->|over| X[429]
    C -->|ok| Q[Give to background worker] --> A[202, always the same]
    Q -.-> L{Active account<br/>and under 3 per hour?}
    L -->|no| N[Stop silently]
    L -->|yes| T[Transaction: end older tokens,<br/>store hash of new token] --> M[After commit: send email]
```

- The request does the same work for every address, so its time reveals nothing. A fixed number of workers (2) and a waiting line of 100 limit the load.
- **Failures.** SMTP waits at most 5 seconds. If sending fails, the line is full or the process ends, the email is lost, a log line without address is written, and the user asks again. When the application stops, all waiting requests are dropped at once (one log line with their number), and started emails get 5 seconds before the database closes. No retry and no queue: the [architecture](ARCHITECTURE.md#5-cross-cutting-concerns) accepts a lost message here.
  A mail server that is down is not visible to the user, because telling them would need to know that the account exists.
- **Use.** Check the token cheaply, then calculate bcrypt, then the transaction. Otherwise invalid tokens would cost server time.
- The page takes the token from the part after `#` and removes it from the address bar and history at once.
- Mailpit runs in the local Compose setup only. Its page shows reset links, so it listens on this computer only and never in production.

## 8. Delivery address

[Law 72/2025/QH15](https://xaydungchinhsach.chinhphu.vn/toan-van-luat-so-72-2025-qh15-to-chuc-chinh-quyen-dia-phuong-119250618161434371.htm) on the organisation of local government, full text on the portal of the Government
([official gazette 807+808](https://datafiles.chinhphu.vn/cpp/files/vbpq/2025/7/2025_807-808_72-2025-qh15..pdf)), read on 2026-12-26:

- **Article 1, clause 1:** two levels. Provinces and centrally run cities; communes, wards and special zones (xã, phường, đặc khu) that belong to them.
- **Article 51, clause 3:** the district level ended its work on 2025-07-01.

The names keep changing: Bắc Ninh became a centrally run city on 2026-09-20 according to [a press report](https://baoquocte.vn/tu-hom-nay-20-9-viet-nam-co-9-thanh-pho-truc-thuoc-trung-uong-446221.html). The design does not depend on that example.

| Field | Label | Rule |
|---|---|---|
| `recipient` | Người nhận | 1–100 |
| `phone` | Số điện thoại | Spaces, dots and `+84` accepted; stored as `0…`: mobile with 10 digits (03, 05, 07, 08, 09) or fixed line 02 with 11 |
| `province` | Tỉnh / Thành phố | Text, 1–100 |
| `ward` | Xã / Phường / Đặc khu | Text, 1–100 |
| `street` | Số nhà, đường, thôn | Text, 1–200. An old district name can be added here |

- **No district field and no built-in list.** No approved rule needs to know the unit: the shipping fee is flat. A list would be wrong after the next change. The price: misspelled names are possible, and nothing can be calculated from the province.
- **Extension.** When a carrier needs codes, add nullable columns for them. Orders keep their own copy, so old orders never change.
- **Default.** The first address becomes the default. Setting another one moves it. Deleting the default leaves **no** default, and the page asks for a new choice: a parcel to the wrong address costs more than one click.

## 9. Tasks

**Accepted (D1).** One branch and one pull request each; start only when the owner asks. Every task keeps all gates of M1, updates the owning documents, adds its `ID-*` tests from section 10 and is
rolled back by reverting its pull request. Migrations only add; after a revert their tables stay unused. A later migration removes them if needed.

```mermaid
flowchart LR
    T1[M2-01 Schema, safe logs] --> T2[M2-02 Register] --> T3[M2-03 Login, session] --> T4[M2-04 Roles, audit]
    T4 --> T5[M2-05 Password recovery, first admin] --> T7[M2-07 Privacy verification]
    T4 --> T6[M2-06 Profile, addresses] --> T7
    T3 --> T8[M2-08 Login screens]
    T5 --> T8 --> T9[M2-09 Account screens]
    T6 --> T9
    T7 --> T10[M2-10 Acceptance]
    T9 --> T10
```

| Task | Output | Acceptance beyond its tests | Traceability | Branch |
|---|---|---|---|---|
| M2-01 | **Only:** `user_account` and `user_role` with grants, both log settings with canary tests, entities and repositories in module `identity`, ERD. No endpoint, service for users, password rule or security change | No canary in any log, shown by a test that fails without each setting; diagnostics still present; the application cannot write more than its grants; Hibernate validation passes | FR-ID-01, NFR-06 | `feat/M2-01-account-schema` |
| M2-02 | Registration; password rules; `auth_throttle`; client IP; first OpenAPI document and its check in CI | Two parallel registrations give one account | FR-ID-01 | `feat/M2-02-registration` |
| M2-03 | Session tables; login, logout, `/auth/me`; limits in the database and nginx; cookies; account ID in logs | Existing protection of error format and nginx still passes; session changes at login | FR-ID-02, NFR-03 | `feat/M2-03-login-session` |
| M2-04 | Role rules; module `audit` with table; roles in tests come from the test data | A test walks through **all** registered endpoints and fails for one without a rule | NFR-03, roadmap | `feat/M2-04-authorization` |
| M2-05 | Reset request and use; worker; email text; Mailpit in local Compose; command for the first admin | Link from Mailpit works once in the complete system; the command works in a container with a terminal | FR-ID-05, BR-18, roadmap | `feat/M2-05-password-recovery` |
| M2-06 | Profile, password change, addresses | Address of another user gives 404 for read and write | FR-ID-03, FR-ID-04 | `feat/M2-06-profile-addresses` |
| M2-07 | One search for synthetic secrets through every flow and every log; review of grants | Each protection removed on a copy is noticed | NFR-03, NFR-06 | `test/M2-07-privacy-verification` |
| M2-07.2 | V8 (approved 2026-12-29): `cun_app` may UPDATE only `display_name`, `password_hash`, `status`, `security_version` and `updated_at` of `user_account`; SELECT and INSERT stay | Each column with SQLState 42501 or success; all present flows; the older JAR on the new schema | NFR-03 | `feat/M2-07.2-account-grants` |
| M2-08 | CSRF and error handling in the API client; login, logout and `GET /auth/me` one after the other, also between tabs; late answers of an ended session change neither the user nor cached data; route guard; SF-13 to SF-16; Content Security Policy in nginx | Keyboard check, axe, 360 / 768 / 1280 px | FR-ID-01, 02, 05, NFR-04, 05 | `feat/M2-08-auth-screens` |
| M2-09 | Account layout; SF-11, SF-12 | Same | FR-ID-03, 04, NFR-04, 05 | `feat/M2-09-account-screens` |
| M2-10 | Complete run from a fresh clone, report; a stop of the application while a worker for reset links waits for a lock in the database (left open by M2-05.1) | Every criterion of FR-ID in [REQUIREMENTS_TRACEABILITY.md](REQUIREMENTS_TRACEABILITY.md) has evidence | FR-ID-01 to 05 | `docs/M2-10-acceptance` |

Changes to the sequence of the brief: each endpoint gets its limits with itself, not later; the audit table comes before the first action that needs it; the log settings come before the first entity; the first admin comes in M2-05, after audit (M2-04) and together with email, because the command writes an audit entry and sends a code. M2-08 needs D12.

## 10. Tests

Backend tests use the disposable PostgreSQL with its [guard](TESTING_STRATEGY.md#postgresql-in-tests), and invented data only. C = real parallel requests.

| ID | Scenario | Expected | Task |
|---|---|---|---|
| ID-01 | Same email in other case; C: 10 at once | 409; exactly one account | 02 |
| ID-02 | Registration also sends `role`, `roles`, `status`, `id` | CUSTOMER, ACTIVE, own ID | 02 |
| ID-03 | Password with 14 and 15 code points (letters, Vietnamese in NFC and NFD, emoji), 72 and 73 bytes, in the blocklist, with spaces at the ends | Refused or accepted at the exact border, the same in Java and JavaScript; both forms log in; nothing is cut or trimmed | 02, 03 |
| ID-04 | Unknown email, wrong password, limit reached for both | Same body and status; the unknown email costs a bcrypt calculation too | 03 |
| ID-05 | Login with a prepared session cookie, and a second login | New ID; the old one gives 401 | 03 |
| ID-06 | Logout, 30 minutes idle, 12 hours, changed version, lock | Old cookie gives 401 | 03 |
| ID-07 | Every changing endpoint without, with an old and with a new CSRF token | 403 `CSRF_TOKEN_INVALID`; works after `GET /auth/me` | 03 |
| ID-08 | Each row RL-1 to RL-7: border, end of window, cleaning. C: 50 guesses at once; other letter case, spaces, forged `X-Forwarded-For`, restart of the backend | Never more than the limit; somebody stopped by RL-1 does not raise RL-2; a success is not counted | 02, 03, 05, 06 |
| ID-09 | Each endpoint as guest, customer, admin | 401, 403 or success, as in the contract | 04 |
| ID-10 | Admin command: twice, C, wrong password, wrong or old code, no terminal, password changed between the steps, normal start | One admin; otherwise refused and nothing changed; old sessions get 401; no secret in output, arguments or logs | 05 |
| ID-11 | Reset for known, unknown and locked email | Same 202; no email for the last two; the request thread does not touch the account | 05 |
| ID-12 | Token used, expired, replaced, changed; C: 10 uses at once | One success; otherwise `RESET_LINK_INVALID` | 05 |
| ID-13 | Reset ends all sessions; C, many rounds in both orders: login with the old password against reset, change and lock | No session of the old password can make a request afterwards | 05 |
| ID-14 | SMTP down, slow, line full; error during the reset transaction | 202; nothing half done; no address in the log | 05 |
| ID-15 | Password change: wrong current, two at once, other sessions | 400; one wins; others get 401, this one continues | 06 |
| ID-16 | Read, change, delete an address of another user, also as admin | 404 | 06 |
| ID-17 | C: 10 defaults at once; the 21st address; delete the default | One default; 409; none | 06 |
| ID-18 | Synthetic secrets through all flows | Not in backend, nginx or PostgreSQL logs, audit or session tables | 07 |
| ID-19 | Audit entry when the action is undone; UPDATE and DELETE on `audit_log` | No entry; refused by PostgreSQL | 04, 07 |
| ID-20 | Frontend: guard, return path, foreign return address, session ends in a form, logout | Only paths of CUN; private forms and cached data are removed when the session ends (changed by the owner in M2-09) | 08, 09 |
| ID-22 | Transaction of a password change is undone after the version was raised | Version and hash unchanged; all sessions continue | 03, 06 |
| ID-23 | Role is removed directly in the database, with and without a new version | The next request has no longer the right | 04 |
| ID-24 | Reading the account fails while the session exists | Error; the controller is not called; not treated as a guest | 03 |
| ID-25 | C: reset against password change, reset against lock, new link against use of the old one | As in section 4; the version rises once for each success; no deadlock | 05 |
| ID-26 | Deleting the session rows fails after the commit | The change stays; old sessions get 401 | 05 |
| ID-27 | C: 50 logins with invented addresses | Never more bcrypt calculations at once than RL-9 | 03 |
| ID-28 | C: password change commits, then a lock or reset commits **before** the session is renewed; the order is forced with a barrier | The session has the version returned by its own change; next request 401. The test fails if the code reads the current version instead | 06 |
| ID-29 | C: a sensitive operation passed the first check and waits; the revocation commits; the operation continues | Refused, nothing changed. In the other order the operation succeeds and the next request gets 401. No deadlock | 05, 06; from M3 for each required operation |
| ID-30 | Canaries through every flow, wrong types, violated constraints and a failed batch | As in section 7: absent in four places, diagnostics present, settings as documented | 01, 02, 03, 05, 06, 07 |
| ID-21 | Database stops and returns during a session | 503 or 500 without details, then the same session works | 10 |

Timing is not a pass or fail test, because it is unreliable in CI. ID-04 and ID-11 check the structure instead; M2-10 measures once by hand.

## 11. Risks and trade-offs

| Risk | Answer |
|---|---|
| Without verification, somebody can register the email of another person | The real owner takes the account over by a password reset, which ends all sessions. ADMIN needs two proofs. Gate PG-1 before production (R-19) |
| Registration reveals that an email exists | Accepted in [SECURITY.md](SECURITY.md#passwords); limited per IP |
| Own code for session values and limits | Small and covered by ID-04 to ID-08. The libraries for limits need another store or keep numbers in memory |
| One more query for each request with a login | Immediate effect of locks and roles; measured in M8 |
| bcrypt: OWASP prefers Argon2id for new systems | bcrypt is accepted and needs no further library; the stored prefix allows a change. Measured on the owner's laptop, median of 15 in M2-02: cost 10 = 61 ms, 12 = 230 ms, 13 = 461 ms; with 12 processors about 36 hashes per second at cost 12. The production host is not measured (PG-4) |
| 15 characters annoy some people | A phrase is easier than symbols; password managers work; the page explains it |
| Somebody with several IPs can stop new logins of a victim for an hour | Section 5; open sessions and password recovery continue |
| The first admin depends on working email | Mailpit locally; the provider is decided in M9 anyway (OQ-13) |
| Limits per IP hit people who share an address | Higher numbers there, `Retry-After`, configurable |
| Fixed session tables of a library | A new version can need a migration; read its release notes |

Sources for passwords and limits: [NIST SP 800-63B-4](https://pages.nist.gov/800-63-4/sp800-63b.html), OWASP cheat sheets for [authentication](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html),
[forgotten passwords](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html) and [password storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html);
[Spring Security: CSRF for single-page applications](https://docs.spring.io/spring-security/reference/7.2/servlet/exploits/csrf.html).

## 12. State

M2-01 is done, merged as `8334710`. What it added to the plan. The three checks in the database are **Accepted** (owner, 2026-12-26):

| Addition | Reason |
|---|---|
| Email must be printable ASCII without spaces, not only lower case | Section 3 asks for this form; only the check makes it true for every writer |
| ID must be version 7 | Keeps documents, code and data the same, also for scripts |
| `password_hash` must have the form `{name}value`, not `{noop}` | Stops ordinary plain text. A check of the format only: it does not know the encoder, its parameters, or whether the hash is correct or strong |
| Hibernate never updates hash, status, version and roles; the repository has `insert()` instead of `save()` | Found in review: saving another field from an older copy brought back an old hash, an ACTIVE status or, after its set of roles was changed or copied, a removed role |

**What M2-02 ensures for passwords**, because the database cannot:

- `PasswordEncoder` produces every stored value; no other code writes the column.
- An unknown or damaged encoding fails safely: the login is refused, with no 500 and no hint.
- A plain password never reaches the repository.
- The hash never appears in an answer or a log.

**What every later change of an account must follow:**

- Password, status, version and roles change through one SQL statement made for that purpose, with `security_version + 1` where V2 asks for it, and `updated_at`. Setting a field of the entity has no effect, and Hibernate reports no error.
- Objects that are already loaded do not notice such SQL. Do it before reading the account, or clear the persistence context afterwards (`@Modifying(flushAutomatically = true, clearAutomatically = true)`).

**M2-02 is done** (merged on 2026-12-27). What it proved, and what it left open:

| Scenario | Done | Open |
|---|---|---|
| ID-01 | Complete: other letter case and spaces, 10 parallel requests | — |
| ID-02 | Complete, also `security_version` and `passwordHash` | — |
| ID-03 | Borders of characters and bytes, NFC and NFD stored in one form, spaces, blocklist | Login with both forms (M2-03); the same count in JavaScript (M2-08) |
| ID-08 | RL-4a and RL-4b: border, end of window, cleaning, 50 parallel attempts, forged header, restart | All other rows; other letter case of an email as key |
| ID-27 | RL-9 with a blocked calculation instead of time | Through login |
| ID-30 | Registration, in the logs of all four programs | All later flows |

Additions to the plan, for the review:

| Addition | Reason |
|---|---|
| JSON bodies over 64 KiB get 413 (accepted) | Tomcat limits only forms; a large text would be read into memory before validation |
| Numbers and booleans are not accepted as text | Jackson converts them by default: `"password": 123456789012345.5` became a password |
| Only A to Z become lower case; other letters are refused | Java turns the Kelvin sign into "k": another address would pass as this one |
| The count of a refused attempt stops at limit + 1 | It cannot grow without end or overflow |
| `insert()` and `insertIfEmailIsFree()` refuse an account that already has an ID | `persist()` accepts a loaded account without a word and saves its changed fields |

**Decided by the owner on 2026-12-26 (M2-02.1):** the 64 KiB limit for JSON bodies with its [scope](API_CONTRACT.md#request-body), and registration without `Location`.

**M2-03 is done.** What is proven, and what is not:

| Scenario | Done | Open |
|---|---|---|
| ID-03 | Login with both forms, 72 and 73 bytes, spaces, a password shorter than the present rule | The same count in JavaScript (M2-08) |
| ID-04 | Same status, body and headers for an unknown address and a wrong password; exactly one calculation, also for a damaged hash | Time is not measured in CI |
| ID-05 | Invented and prepared session ID; second login; two browsers | After a password change (M2-06) |
| ID-06 | Logout, 30 minutes, 12 hours, changed version, lock; logout and second login against a running request | — |
| ID-07 | Token of guest, other session, ended session and an invented pair, each as a complete pair; only the header; restart; session without a token; late answers (`SessionCsrfTests`) | Repeating once, and one after the other, in the client (M2-08) |
| ID-08 | RL-1, RL-2, RL-3a, RL-3b: border, end of window, cleaning, 50 guesses at once, letter case, forged header, restart, late success | RL-5 to RL-7 (M2-05, M2-06) |
| ID-22 | A change that is undone ends no session | With the real password change and reset |
| ID-24 | `user_account`, `spring_session` or `auth_throttle` cannot be read: 500, no session, no guest | — |
| ID-27 | 50 logins at once never calculate more than there are processors | — |
| ID-30 | All outcomes of login, logout and `/auth/me` in the logs of backend, Hibernate, PostgreSQL and nginx | All later flows |

Differences from the plan above, for the review:

| Difference | Reason |
|---|---|
| `spring_session_attributes` has only INSERT, not UPDATE and DELETE | Nothing needs more now. M2-06 may need UPDATE for the renewal after a password change, with a migration |
| Login creates a **new session** instead of changing the ID | Spring Session finds the row by another key when it stores. A running request would write the old ID back |
| No transaction joins the last check of the account and the new session | Not needed: the session carries the version from before bcrypt (V7) |
| An attempt that is refused by RL-1, RL-2 or RL-9 stays counted in the counters before it | Only a correct password gives back. Nobody knows whether this one was correct |
| A correct password for a locked account gives the attempt back; a login that lost against a change does not | The first was no guess. The second may have used the old password |
| Error pages do not use the session, and Spring MVC sends no event after a request | Both read the account again; with a failed database the client got half an answer |
| Local setup uses the profile `local-http` | One place for the two settings of plain HTTP; the profile `dev` includes it |

**M2-03.1, after the independent review (2026-12-27):**

| Finding | Before | Now |
|---|---|---|
| CSRF token of another session | A complete old or invented pair was accepted with a session (204) | 403. The token is stored in the session |
| CSRF token as a parameter | The masked form of Spring was accepted, also in the address | 403. Only the header |
| Password over 72 bytes or with half a character | Reached bcrypt, although the result was then refused | A made-up password is calculated instead, so the time stays the same |
| Late 401 of a revoked session | Deleted the cookie of a newer session | Changes no cookie |

The review also approved the new session at login, the INSERT-only right on the attributes, and the counted attempts of earlier limits.

**M2-04 is in review.** What is proven, and what is not:

| Scenario | Done | Open |
|---|---|---|
| ID-09 | Every registered endpoint has exactly one rule or is closed for a named reason (`EndpointRulesTests`). Production endpoints as guest, each role and all roles; test endpoints for each kind of access with 7 combinations of roles (`RoleTests`). Overlapping paths, methods and media types, also without a rule (`EndpointAccessTests`) | Real endpoints with a role: with their milestone |
| ID-19 | Commit, two kinds of undoing, refused entry, missing table, caught exception, no transaction (`AuditTests`); UPDATE, DELETE, TRUNCATE, ALTER, DROP and backdating refused (`AccountSchemaTests`) | With the real actions in M2-05 and M2-06 |
| ID-23 | Role removed with a new version: 401. Without: 403 at the next request, other roles stay (`RoleTests`) | — |
| ID-30 | Made-up values through an audited action: absent in entries, answers and both logs; a phone number as request ID stays out of the database (`AuditPrivacyTests`) | All later flows, M2-07 |

Differences from the plan above, for the review:

| Difference | Reason |
|---|---|
| Events are types with their own values, not a name plus a map | A map would accept an email address. Here it does not compile, and a test refuses text fields |
| `ROLE_GRANTED` with the role covers "first admin granted"; the actor `COMMAND` tells it apart | One kind of event for the same change. `ROLE_REVOKED` comes with the first code that removes a role |
| `Role` moved from `identity` to `common` | Rules in `config` and entries in `audit` need the names, and `audit` must not know `identity`. Who has which role stays in `identity` |
| No public API for the current user yet | No other module needs it. It comes with the first that does, together with the check inside the transaction ([above](#requests-that-are-already-running)) |
| The test of grants also looks at single columns | `has_table_privilege` does not see them, so a right on one column would have been invisible |

M2-04.1, after the independent review of `73f8cd2`:

| Finding | Reproduced | Now |
|---|---|---|
| PUBLIC `/shops/{id}` opened `/shops/mine`, which had no rule | Yes, in a test, as guest and as customer. No endpoint of production was open: all five paths are fixed and have rules | 401 or 403, the controller does not run |
| Two endpoints with one path and different media types | Found while fixing. No order of the rules can solve it | Refused, if rule and controller differ |
| `?` accepted in a rule | Yes | Refused like `*` |
| Request ID of the client stored in `audit_log` | Yes | `correlation_id uuid`, made by the server. V5 was changed before its merge; it had never run on the development database |

M2-04.2, after the independent review of `ce9d54a`:

| Finding | Reproduced | Now |
|---|---|---|
| Two controller methods with one method and path, different `consumes` or `headers`, one PUBLIC rule | Yes, over HTTP: a guest reached the second one, and `EndpointRulesTests` reported nothing. No endpoint of production is like this | [UniqueEndpoints](../backend/src/main/java/com/cun/ecommerce/config/UniqueEndpoints.java) stops the start. `EndpointRulesTests` reports "Two handlers" |
| Text log of the profile `dev` without the correlation ID | Yes | Both IDs in every line; the way from an audit entry to the log is tested in both formats |

One exception: Actuator itself has two methods for its thread dump (JSON and text). They are not exposed, and without a rule they stay closed. A controller of CUN on a path of Actuator still stops the start.

Limits: `UniqueEndpoints` sees what is registered at the start, not an endpoint that code adds later. An endpoint that answers from a thread of its own (`Callable`) has neither ID in that thread, so an audited action must run in the thread of the request. The request ID in the technical log can still hold what a client writes.

**M2-05 is in review.** What is proven, and what is not:

| Scenario | Done | Open |
|---|---|---|
| ID-08 | RL-5b and RL-5c at the border, after the window and with 20 at once; other spellings of one address; forged header (`PasswordResetTests`); RL-5a and RL-6 (`test-stack.ps1`) | RL-7, M2-06 |
| ID-10 | Both proofs, 3 mistakes, late code, closed input, wrong confirmation, change between the steps, two at once (`FirstAdminCommandTests`); no terminal (`CommandLineTests`); never in the web application (`CommandTests`); with a real terminal in a container (`test-stack.ps1`) | — |
| ID-11 | Same answer; accounts locked against reading while both requests are answered (`PasswordResetTests`) | Time is not measured (M2-10) |
| ID-12, ID-13 | `PasswordResetTests`, `PasswordResetRaceTests` | — |
| ID-14, ID-19, ID-22, ID-26 | Mail server silent, refusing, failing at the end; full line (`ResetLinkWorkerTests`); stop with a full line, a slow mail server or nothing to do (`ResetLinkWorkerShutdownTests`, `PasswordResetShutdownTests`); audit entry refused; session row that cannot be deleted | Password change, M2-06 |
| ID-25, ID-29 | Reset against lock, password change and a new link, each order forced (`PasswordResetRaceTests`) | **The lock and the password change are SQL inside the test**, written as in section 4. Repeat with the real code in M2-06 and M7 |
| ID-30 | Made-up values through all outcomes (`PasswordResetPrivacyTests`, `test-stack.ps1`) | M2-07 |

Differences from the plan above. The owner accepted the first, the sixth and the last on 2026-12-28; the others are for the review:

| Difference | Reason |
|---|---|
| Open links of an account are deleted, not marked as used, when a new link, a reset or the grant ends them | `used_at` then means only "somebody used it". Used rows stay until they expire |
| No unique index for "one open link per account" | The lock of the account already guarantees it. An index would turn a race into an error instead of a wait |
| Index on `user_id` alone | RL-5c counts in `auth_throttle`, so nobody asks for the time of creation |
| The command ends after 3 mistakes in total, passwords and codes together | As RL-8 says. It counts one run, not the account: whoever can start the command has the server anyway |
| The command confirms the environment by the address of the database and the active profiles | There is no name of an environment yet (M9) |
| A failed deletion of a revoked session is only logged | Before, it turned the 401 into a 500. The session was refused either way |
| Own image for Mailpit | See [section 2](#2-technology) |

**M2-05.1, after the independent review of `891ebd3`.** On that commit, the line went on while the application stopped: Spring waited 5 seconds, closed the database, and 100 of 100 waiting requests then ran against it. Now nothing from the line starts after the stop has begun. `shutdownNow()` only asks the threads to end; it does not guarantee that they do. The 5 seconds limit how long the application **waits** for them, not how long they run. A thread that waits for a silent mail server cannot be interrupted and is left alone; it ends at the latest with the process. The tests prove this case. A thread that waits for a lock in the database at the stop has more left to do than an email and is **not tested** (M2-10).

Limits: an email that is lost is not sent again. Two workers and 5 seconds per step mean that a silent mail server stops all emails for a while, and requests beyond 100 waiting are lost; the user sees 202 all the same. The answer in the time of one request does not show whether an account exists, but somebody who can watch the load of the server or the mailbox can still learn it.
Whoever can start a command on the server can also change the database directly: the two proofs prevent mistakes and a takeover with an unverified address, not an operator with bad intentions.

**M2-06 is done.** What is proven, and what is not:

| Scenario | Done | Open |
|---|---|---|
| ID-05, ID-07 | New session and new token after a change, the old ones useless, late answers; token of a guest and of another session at all six endpoints (`PasswordChangeTests`, `ProfileTests`) | Client (M2-08) |
| ID-08 | RL-7: border, end of window, cleaning, restart, 50 at once, late success, reset (`PasswordChangeTests`) | — |
| ID-13, ID-25 | Login with the old password against the change; change against the real reset, each order forced | Lock with the real code (M7) |
| ID-15, ID-22, ID-28 | Two changes at once; refused audit entry; lock, reset or new version between commit and new session | — |
| ID-16, ID-17 | Foreign address as customer, seller and admin; 10 at once for the last place and for the default; every order of delete and set default (`AddressTests`) | — |
| ID-19 | One entry for each change, none for a change that is undone | — |
| ID-29 | Address and password changes that wait while the session is revoked | Each later operation |
| ID-30 | Made-up name, phone, address, passwords, hashes, session IDs and tokens in all logs and entries (`AccountPrivacyTests`, `test-stack.ps1`) | M2-07 |

Decided while building, **Accepted** by the owner on 2026-12-29:

| Decision | Reason |
|---|---|
| The new password is checked before RL-7 | Correcting it must not use up tries |
| A current password that is impossible (missing, over 72 bytes, invalid Unicode) is `VALIDATION_FAILED` and not counted | It cannot be a guess |
| The new session is written before the answer. If that fails and CUN notices it: 204, and the cookies are removed | An error would say that the password did not change |
| If only the values of the new session violate a constraint, Spring Session 4.2.0 ignores it, so CUN does not notice: 204 **with** the cookie of an empty session. CUN accepts this | The next request gets 401, so the client needs no third case; tested |
| A session that ends during the request gives 401 and touches no cookie | The browser may have a new one already |
| `true` and `false` must be JSON booleans; an address ID that is no UUID is 400 | Same strictness as for texts |
| No audit entry for name and addresses | [SECURITY.md](SECURITY.md#5-security-logging) does not list them, and they would only add personal data |
| nginx limits the body, but not the number of requests | RL-7 stops guesses, RL-9 the load |

Limits: somebody who knows the password can change it as often as they like, limited only by RL-9. The current password protects an open session that somebody else sits at, not against a program that reads what is typed.

M2-07 is done: [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md). The owner closed its three P2 findings about the evidence (hashes in the database, code in reports, reason of a refusal) and accepted the limits of the canary tests.

**M2-07.2** is done ([PR 27](https://github.com/Cowboiz/CUN-Ecommerce/pull/27)). The owner accepted what remains: V8 limits only `cun_app`, all modules share this role, and the application holds the password of `cun_migration`, the owner of the tables, to run Flyway. V8 changes only rights, no data and no Java code, because every statement of the application already names only the five columns. Checked with the JAR of M2-07 on one database: it creates V1 to V7, the new JAR adds V8, then the old one runs on V8 with registration, login, name, address and password change. So going back needs no change of the database. If a right is missing after all, the answer is a new migration that grants it, never a change of V8.

**M2-08 is done** ([PR 28](https://github.com/Cowboiz/CUN-Ecommerce/pull/28), and [PR 29](https://github.com/Cowboiz/CUN-Ecommerce/pull/29) for CVE-2026-162278: js-yaml 4.3.3 through `overrides`, no new exception). The journey from the registration to a new password also runs in a real browser against nginx, the backend, PostgreSQL and Mailpit (`system.spec.ts` in `scripts/test-stack.ps1`). How it works: [ARCHITECTURE.md](ARCHITECTURE.md#session-in-the-browser).

| Acceptance criterion for the client | Evidence | Open |
|---|---|---|
| One after the other, for all tabs | Two real tabs log in at the same time; a slow check during a logout; a tab closed during its login. The model reports every overlap (`tabs.spec.ts`, `coordinator.test.ts`) | [M2-09, P3-B](#m2-09-evidence) |
| Late answers bring nothing back | Late 200 and late 401 of an ended session, held back by the test | — |
| `GET /auth/me` after a password change | The coordinator with a model of the change | [M2-09, P3-A and P3-B](#m2-09-evidence) |
| ID-03: the same count in JavaScript | `password-vectors.json`, read by the tests of both sides | — |
| ID-07: repeat once | Refused once and refused always | — |

The owner approved the `overrides` for three dependencies of the type generator on 2026-12-30: its pinned versions have 1 critical and 5 high vulnerabilities, and the CI gate allows none without an exception.

Decided while building, **Accepted** by the owner on 2026-12-30:

| Decision | Reason |
|---|---|
| No `data:` in the policy. `/favicon.ico` is an empty 204 until there is a logo | The empty icon was the only use |
| Security headers also on errors of nginx itself for `/api` | They were missing when nginx found no backend (502) |
| Account data is removed from the cache unless a query is marked as public | Forgetting the mark is harmless. The mark is forbidden for data that depends on account, role or right |
| New token `max-w-form`, 400 px | Width of the approved drawings |

**M2-08.1** (review of PR 28) found three faults. All were reproduced on `adc9ee8` before the correction, and the tests for them fail with the old code:

| Finding | Reproduced | Cause | Correction |
|---|---|---|---|
| P2-A: a late result of reset link A removes link B, or leads away from it or from another page; the form of A can send the token of B | Yes, in jsdom and in Edge | One token for the whole tab, and callbacks that did not ask whether their page still exists | Each link is one unchangeable object; a result counts only while its link is the present one |
| P2-B: private data is read although nobody could confirm the session | Yes, when the lock is not free, at the second try after a failed `GET /auth/me`, and when neither cookie nor memory has a token | `refresh` hides failures, and `read` took its end for a confirmation | `read` needs a check that has succeeded, otherwise it fails |
| P2-C: a known code with a wrong status, such as 500 `CSRF_TOKEN_INVALID`, repeats a change or asks for the session | Yes. A difference between body and HTTP, or a wrong request ID, was already refused | The code alone decided | The client knows the only status of each code by which it decides |

The registration had the fault of P2-A too: a failed login after it led away from a page that was opened meanwhile. Corrected with it.

Two rules of M2-08.1 that the owner accepted with it: a query is never marked as public when its data depends on account, role or right, and a failed check of the session is never taken for a check.

### M2-09 evidence

**M2-09 is done**, merged as `aabb645` ([PR 30](https://github.com/Cowboiz/CUN-Ecommerce/pull/30)); CI on `main` passed. SF-11, SF-12 and the account menu are built. The two-tab journey has passed in Edge against nginx, the backend and PostgreSQL (`scripts/test-stack.ps1`, 73 checks). Twelve deliberate faults are all found ([list](TESTING_STRATEGY.md)); one of them, a private query past the coordinator, was found only after a missing test was added.

Two gaps in the coordinator had to be closed before the first page could use private data:

| Gap | Consequence | Correction |
|---|---|---|
| When the session changed, the cache was emptied, but an open page did not ask again | An empty or endlessly loading list after a password change in another tab | The number of the session is part of the key of private queries |
| The session can change between the click and the call, because a form is checked asynchronously | Work of account A would begin in the session of B | Work carries the ID of the account for which its page was drawn; if it is not the present one, nothing is sent |

Found by the tests of M2-09:

| Fault | Cause | Correction |
|---|---|---|
| A refused logout was told in a menu that was closed | The list was read again after the new session, and the saved card took the focus a second time, which closes the menu | The card takes the focus once; a failed logout opens the menu |
| The model of the backend deleted the cookie with a late 401 | The model was wrong. The real backend never does this (`SessionCsrfTests`) | Model corrected |

**P3-A, the session after a password change.** 204 says that the password is changed, not that there is a session. `GET /auth/me` follows inside the same lock:

| What the server did | Answers | What the person sees | Test |
|---|---|---|---|
| New session stored | 204, 200 | Success in the section, fields empty | `account.test.tsx`, `accounts.spec.ts` |
| Storing failed and was noticed: cookies removed | 204, 401 | Login page: "Đã đổi mật khẩu" | `account.test.tsx`, `coordinator.test.ts`; backend: `PasswordChangeTests` |
| Storing failed and Spring Session ignored it: cookie of an empty session | 204, 401 | The same. The client cannot and need not tell the two apart | As above |
| Not known | 204, then 500 or nothing | "Không kết nối được" with "Đã đổi mật khẩu", nothing private, a button to check again | `account.test.tsx`, `coordinator.test.ts` |
| Not known whether changed | No answer to the change | "Chưa rõ mật khẩu đã được đổi hay chưa"; advice to look at the login, log in again or use "Quên mật khẩu?"; never repeated, and no advice to repeat | As above |

**P3-B, one after the other for all tabs.** `accounts.spec.ts` plays these with real tabs. It has passed with the real backend and with the model.

| Order of events | Result | Step |
|---|---|---|
| Password change first, logout in another tab | The logout waits, is not sent and says so. The person is still logged in | 1 |
| Logout first, password change in another tab | The change is not sent, the password stays, both tabs show the login | 2 |
| Late answer of the session before | Never shown and never cached | 3 |
| Form of A, then login of B | Form and data disappear; nothing is sent for B, even by a tab that heard no message | 4 |
| Session changes while a list loads | The list of the new session is loaded | 5 |
| New session of the same account | Data is read again; a form that is being typed stays (the form: `account.test.tsx`) | 6 |
| New name | Other tabs show it; the session stays | 7 |
| Password change | A login in another browser ends | 8 |
| A change waits while another tab gets a new session of the same account | It is not sent, and the typed text stays. The next click is sent once | 9 |
| Logout and login of B while a change of A waits for its answer | The logout waits. Neither the result nor the data of A is ever on a page of B | 10 |

**Corrections of the review (M2-09.1).** P2-A, P2-B and P3 are **closed** (owner, 2026-12-31). The owner accepted the limits below and the lost update of addresses. Each finding was first reproduced on `b7ade5a`:

| Finding | Before | Now |
|---|---|---|
| Password change without an answer | The text advised to repeat, and concluded from a refused present password that the new one was valid. A wrong entry is refused in the same way | Neutral text. The tests read all of it, also after `CURRENT_PASSWORD_WRONG` |
| Step 4 looked for a typed value with `getByText` | A value in a field is no text content: with a form that stayed for the next account, the journey was still green | The field must have left the document. Text **and** values are read |
| Test of a late answer | The answer was let go before the list of B was there, which then wrote over it and hid the mistake | Let go afterwards; every state of the page and the whole cache are examined |
| `GET /auth/me` fails after a new name was saved | "Đã lưu tên hiển thị" beside the old name in the header | The alert says that the name is saved and the header is behind. Its button only reads. **Accepted**, owner, 2026-12-31 |

The journey with steps 9 and 10 has passed in Edge against nginx, the backend and PostgreSQL (`scripts/test-stack.ps1`, 73 checks). Four more deliberate faults are found by unit tests and by the journey.

What the evidence does and does not show:

| Shown | By |
|---|---|
| Nothing of A in text, fields or cache after a late answer, a late result or a change of the account | `account.test.tsx`: after every change of the document, and the cache at the end |
| Nothing of A on a page of B in steps 3, 4 and 10 | `accounts.spec.ts`: after every change of the document and before every frame |
| **Not shown:** the memory of the browser, its screen between two looks, other browsers and screen readers. The cache is examined only without a real browser, because the product has no hook for tests | — |

Decided while building, **Accepted** by the owner on 2026-12-31:

| Decision | Reason |
|---|---|
| A form stays while the same account gets a new session; it goes when the account changes or nobody is logged in | Nothing private reaches somebody else, and a password change in another tab costs no typing |
| Reading private data is never repeated automatically | The person sees the failure at once and decides |
| New token `color-overlay` behind dialogs | The design named a dialog, but no colour behind it |

### M2-10 evidence

**M2-10 is done and M2 accepted** (2027-01-01). Results, measurements and open items are in the [completion report](M2_COMPLETION_REPORT.md). ID-21 and the stop while a worker waits for a lock, which M2-05.1 left open, now have tests. Neither needed a change of the application. A request for a link that is lost at a stop still counts for RL-5c, because the count is committed before the worker waits for the lock.
