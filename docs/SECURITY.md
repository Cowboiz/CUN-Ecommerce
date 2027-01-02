# Security Architecture

Status: session-based approach **Accepted** on 2026-12-24. What exists is in
[section 6](#6-implemented-baseline): registration, login, logout, sessions, rules for roles, audit, password reset, the command for the first admin, password change, display name and addresses.

## 1. Authentication

| Option | Strengths | Weaknesses here |
|---|---|---|
| **Server session, HttpOnly cookie** (chosen) | JavaScript cannot read it; logout and account locking take effect at once; well supported by Spring | Needs a server-side store and CSRF protection |
| Access token in `localStorage` | Simple to demonstrate | Any XSS can steal it; hard to revoke |
| Access and refresh tokens | Useful for mobile apps and several APIs | Rotation, reuse detection and revocation recreate a session store |
| JWT in HttpOnly cookie | Not readable by JavaScript | Still needs CSRF protection and still cannot be revoked immediately |

CUN has one browser client and one backend on one origin, so stateless tokens would add complexity without solving a
problem it has. Reconsider when a mobile app or third-party client is approved ([ADR-0006](adr/0006-session-authentication.md)).

### Session settings

- Cookie: `HttpOnly`, `Secure`, `SameSite=Lax`, path `/`. `Lax` still sends it when VNPay redirects the browser back.
- Stored through Spring Session JDBC. A new session at each login. It ends after 30 minutes without a request, and 12 hours after the login in any case (accepted 2026-12-27).
- Changing or resetting a password, or locking an account ends that user's sessions: a `security_version` on the account changes in the same transaction and every request compares it. Deleting the session rows is only cleaning ([rules](M2_PLAN.md#rules-for-security_version), accepted 2026-12-26).
- Requests that are already running are not stopped. Sensitive operations check the account again in their own transaction ([table](M2_PLAN.md#requests-that-are-already-running)).

### Passwords

- Spring `DelegatingPasswordEncoder` with bcrypt; the stored prefix allows a later algorithm change.
- 15 characters minimum (revised from 12, accepted 2026-12-26) and 72 **bytes** maximum, because bcrypt has a 72-byte input limit. No forced symbol rules, but a list of common passwords ([policy](M2_PLAN.md#password-policy)).
- Login gives the same message for an unknown email and a wrong password.
- Registration does reveal that an email is taken; without email verification this cannot be avoided, so it is rate limited.

### Password reset (FR-ID-05)

| Step | Protection |
|---|---|
| Request | Always 202 with the same text. The email is prepared outside the request, so timing does not reveal the account |
| Limits | 3 requests per account per hour, applied silently, plus a limit per IP |
| Token | 32 random bytes from `SecureRandom`; valid 30 minutes; only its SHA-256 hash is stored. A fast hash is suitable because the token is random, unlike a password |
| Link | `/reset-password#token=...`. The part after `#` is not sent to servers, so it stays out of access logs. The base URL comes from configuration, never from the `Host` header |
| Use | One atomic update consumes it, which prevents reuse even with parallel requests. All other tokens and sessions of the user end |
| After | A generic error for invalid, used and expired links. The user logs in with the new password; there is no automatic login |

A locked account receives no link. Mailpit captures email in development; nothing is sent to real addresses.

## 2. Authorization

Two separate questions, both answered on the server:

1. **Role**: may this kind of user call this endpoint? Deny by default in the filter chain.
   The roles are independent: an admin is not also a seller, and one user can have several. Each endpoint has one line in
   [EndpointRules](../backend/src/main/java/com/cun/ecommerce/config/EndpointRules.java); wildcards are refused, so a new endpoint stays closed, also for an admin, until somebody has decided.
   That one decision counts only for its own endpoint: [EndpointCheck](../backend/src/main/java/com/cun/ecommerce/config/EndpointCheck.java) runs after Spring MVC has chosen the controller and refuses the request if the rule belongs to another one, such as `/shops/{id}` for `/shops/mine`.
   A rule knows only method and path, so these belong to exactly one controller method. [UniqueEndpoints](../backend/src/main/java/com/cun/ecommerce/config/UniqueEndpoints.java) stops the start if two share them and differ only by a header, a parameter or a media type.
   The test in CI finds a forgotten rule early; this check protects the running application.
2. **Ownership**: is this particular record theirs? The owner is part of the query, such as
   `findByIdAndShopId(id, currentShopId)`. The shop ID comes from the session user, never from the request.

| Capability | Guest | Customer | Seller | Admin |
|---|---|---|---|---|
| Browse published products | ✓ | ✓ | ✓ | ✓ |
| Own profile, addresses, cart, orders | | ✓ | ✓ | ✓ |
| Apply for a shop | | ✓ | | |
| Own products, stock, shop orders, settlement | | | ✓ own shop, while active | |
| Approve shops and products, suspend them, lock users | | | | ✓ |
| Finish open orders of a suspended shop | | | | ✓ |
| View all orders and payments, complete refunds, settings | | | | ✓ |
| Edit a seller's product content or stock | | | ✓ own shop | |

**SELLER needs a new login (E4, since M3-01):** each granted role has a random ID, a session stores the one that its login saw, and it has SELLER only while the database has the same. So an open session never becomes a seller, and a role that was removed and granted again gives old sessions nothing ([rules](M3_PLAN.md#6-seller-rights-and-sessions)). The ID is in no answer and no log. Another module asks [IdentityApi](../backend/src/main/java/com/cun/ecommerce/identity/IdentityApi.java) inside its transaction, which locks the account until the end. Accepted remaining risk: a session stolen **after** that login has seller rights until it ends.
An admin cannot approve, reject or reinstate their own shop, its name or its products ([E12](M3_PLAN.md#own-shop-e12)). Suspending them is allowed. A seller reads the reason of a decision, never who the admin was.

A suspended seller loses **every** seller operation. The shop's status is read on each request instead of being trusted from
the session, so suspension works immediately. The user can still buy as a customer. An admin finishes open orders (BR-03).
The first admin is made by an interactive command with two proofs of ownership, password and mailbox ([M2_PLAN.md](M2_PLAN.md#first-admin); owner, 2026-12-28). There is no default password, no secret in an environment variable and no address on the web for it.

## 3. Threats and controls

| Threat | Control |
|---|---|
| CSRF | Token stored in the session, sent back in the header `X-XSRF-TOKEN`; for guests, header and cookie are compared. Only the IPN is outside the browser model; it is a GET verified by signature |
| CORS misuse | One origin, so CORS stays disabled. The Vite dev server proxies `/api` |
| SQL injection | Bound parameters only; sort fields from an allowlist |
| XSS | React escaping; no `dangerouslySetInnerHTML`; descriptions are plain text; [Content Security Policy](../infrastructure/nginx/nginx.conf) from nginx: only files of CUN itself, no inline script or style, no `eval` |
| Accessing others' data | Ownership in queries, 404 responses, cross-user and cross-shop tests |
| Mass assignment | Request DTOs contain only fields the user may set |
| Forged payment result | HMAC-SHA512 with constant-time comparison, amount and reference check; the browser return is ignored |
| Unreviewed content made public | Visibility is enforced on the server and by a database constraint (BR-14); an approval names one content revision (BR-21); every seller-written public field is material, including alt text; images of hidden products are not served publicly |
| Malicious upload | Size and pixel limits in the backend before decoding, one image decoded at a time, type from the content and never from name or header, new JPEG without metadata ([design](M3_PLAN.md#11-images)), generated file name, served as an image only |
| Password guessing | nginx rate limit by IP plus a failure limit by account |
| Scraping and abuse | nginx rate limits, maximum page size, request size limits |
| Clickjacking, sniffing, downgrade | `frame-ancestors 'none'`, `nosniff`, HSTS once HTTPS is stable |
| Vulnerable dependencies | Dependabot and Trivy in CI ([policy](TESTING_STRATEGY.md#vulnerabilities)) |
| Accepted vulnerabilities that stay forever, or cover a changed file | 34 temporary [exceptions](VULNERABILITY_EXCEPTIONS.md) with an end date, bound to package version and file checksum. For development only: all are assessed again before M9 |
| Changed CI tools or actions | Actions pinned to a commit, scanners to a checksum; the job token can only read the code; no repository secrets; no `pull_request_target` |

## 4. Secrets and sensitive data

- Secrets come from environment variables. `.env` and `.env.*` are ignored by git; the `.example` files hold names and safe placeholders.
- A leaked secret is **rotated first**, then removed.
- Separate database users for migrations and for the running application, the latter without schema rights
  ([DATABASE_DESIGN.md](DATABASE_DESIGN.md#8-roles-and-privileges)). Implemented in M1-04.
- No card data ever reaches CUN: customers enter it on VNPay's page.
- Address and phone are shown only to the customer, the seller fulfilling that order, and admins.
- API documentation and non-health Actuator endpoints are not public in production.

## 5. Security logging

Log login success and failure, lockout, password change and reset, denied access, shop and product decisions, account
locks, admin actions on orders, refund completion, setting changes (old and new value) and rejected IPNs, each with time, actor, target and correlation ID. Never log passwords,
session IDs, CSRF tokens, signatures or full addresses. The IP address is only in the application log, never in the audit log
(owner, 2026-12-27): audit entries cannot be deleted, and the retention of personal data is open (OQ-14). The correlation ID connects the two: the server creates it for each request, and it is never sent to the client.
The request ID is not in the audit log, because a client can put personal data into it (owner, 2026-12-28).

Two destinations: the **audit log** in the database holds completed business actions for admins to search (FR-ADM-05), and
**application logs** hold technical events, such as failed logins and rejected IPNs, that could arrive in large numbers.
Audit entries cover shop and product decisions (with the revision; the text of the reason is only in the history of the shop or product), changes to controlled vocabularies, account locks, password changes and resets, admin order actions, refund
completion and setting changes.

Since M2-04 the module `audit` writes the audit log ([table and rights](DATABASE_DESIGN.md#audit_log)). [AuditEvent](../backend/src/main/java/com/cun/ecommerce/audit/AuditEvent.java) lists what can be recorded.
Its values are only IDs and fixed names; a test refuses any other type. The reason of a shop or product decision is free text, so it is **not** here and in no technical log. It is in `shop_history` and `product_history`, written in the same transaction (owner, 2027-01-01, E6 of M3; [who may read and write it](M3_PLAN.md#reasons-and-history-e6)). Before, this section said "with reason".
"Append-only" is a promise about the application, not about people: the owner of the table and the database administrator can change every entry.

## 6. Implemented baseline

Since M1-03 the filter chain denies every request that is not listed in [SecurityConfiguration](../backend/src/main/java/com/cun/ecommerce/config/SecurityConfiguration.java).

| Now | Later |
|---|---|
| Open to everybody: `GET /api/actuator/health` (only the status), `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/password-reset-requests`, `POST /api/v1/auth/password-resets` | Public pages of the shop (M3) |
| With a login: `POST /api/v1/auth/logout`, `GET /api/v1/auth/me`, and below `/api/v1/me`: `PATCH` itself, `PUT /password`, `GET` and `POST /addresses`, `PUT` and `DELETE /addresses/{id}` | — |
| Only with the role CUSTOMER: `POST /api/v1/shop-applications`. With any login: `GET /api/v1/seller/shop`, which reads only the shop of the account in the session (M3-02) | — |
| Rules for seller and admin exist and are tested (M2-04), but no endpoint needs one yet | With each endpoint, first in M3-03 |
| Everything else is denied: 401 for a guest, 403 with a login | Stays |
| 401 and 403 use the [error format](API_CONTRACT.md#errors), without the reason for the denial | Stays |
| A change without a valid CSRF token gets 403 before the login is checked. Only the header counts | Stays |
| Both cookies are `Secure` unless the profile `local-http` is active | HTTPS in nginx (M9) |
| CORS is off | Stays off |

Since M1-05, for errors and logs:

- Responses never contain text from an exception. Details are fixed sentences; validation messages come from the rule, not from the value.
- Each request gives one log line with method, path, status and duration. Query string, headers and body are not logged, and path
  parameters such as `;jsessionid=` are removed. Tomcat's own message about unreadable requests is off, because it quotes the query string.
- A request ID from a client is accepted only in a narrow format, so it cannot forge log lines. It can still hold any text of that format, such as a phone number: it stays in the technical log, which expires, and never reaches the audit log.
- The log of an unexpected error contains the class and stack frames of the exception, its causes and suppressed exceptions, and the
  SQLState of a database error, but **no message**. [LoggableException](../backend/src/main/java/com/cun/ecommerce/common/LoggableException.java)
  makes this copy. It leaves messages out instead of searching them for secrets, because a search finds only the patterns that somebody thought of.
- The filter does not let exceptions pass to Tomcat, which would log them with their messages. The one kind that passes, a broken connection or
  request, is not logged by default.
- If a request fails after a part of the response is sent, the error is logged and the connection is closed, in controllers as in filters.
  Otherwise the client would take the part for a complete `200`. Two limits: data that is already complete cannot be taken back, and an
  HTTP/1.0 client without `Content-Length` cannot see the difference. The request log still says `200`, because that status was sent;
  the error line with the same request ID tells the truth. nginx passes the broken connection on, for short, chunked and large answers (`scripts/test-stack.ps1`).
- **Limits.** This protects unexpected errors of HTTP requests. It does not protect: other log statements in CUN's own code; messages that
  libraries log themselves; errors at startup and in threads outside a request; log levels below the default, such as `DEBUG`.

Since M2-01, for values in database errors:

- PostgreSQL quotes values in the details of an error (`Key (email)=(...) already exists`). Hibernate logs such errors itself, and the server has its own log. Two settings remove the details: `logServerErrorDetail: false` in
  [application.yml](../backend/src/main/resources/application.yml) and `log_error_verbosity=terse` in [start.sh](../infrastructure/postgres/start.sh). Constraint name, SQLState and request ID stay.
- [PersonalDataInLogsTests](../backend/src/test/java/com/cun/ecommerce/identity/PersonalDataInLogsTests.java) sends made-up values through a duplicate, broken rules, a text that is too long and a failed batch. They are in no answer and in neither log, while the errors are. With either
  setting removed, the same search finds them.
- **This does not prevent every leak.** A value of the wrong type (`CAST(? AS uuid)`) is quoted in the main message and reaches the log of PostgreSQL; a test shows it. So check types in Java before SQL. The same holds for `RAISE` with a value, SQL text built
  from input, statement logging and log levels below INFO: [complete list](M2_PLAN.md#7-audit-and-privacy).
- A database container from before M2-01 keeps the old setting until it is [replaced](../infrastructure/README.md#common-problems).
- The column `password_hash` accepts only the form `{name}value` and refuses `{noop}`. This stops ordinary plain text. It does **not** prove that the value is a hash: `{bcrypt}secret` would be accepted. Correct hashing is the duty of `PasswordHasher`.
- **An old copy of an account cannot undo a security change.** Hibernate writes password hash, status, security version and roles only when the account is created. Before this rule, a new display name saved from an older copy restored the old hash and turned LOCKED into ACTIVE, without an
  error. The repository has `insert()` and no `save()`. [StaleAccountTests](../backend/src/test/java/com/cun/ecommerce/identity/StaleAccountTests.java) forces the order of both transactions.
  Limits: SQL that is written wrongly can still overwrite these values; and an object that was read before a change still shows the old values in memory, so a sensitive operation must read again, under a lock ([rules](M2_PLAN.md#4-sessions-and-authorization)).
- `UserAccount` never leaves its module, and its `toString()` shows only the ID.

Since M2-02, for registration ([flow and limits](M2_PLAN.md#registration)):

- **Order of protection:** body size and flood limit in nginx, CSRF, body size again, JSON and its types, values, counter in PostgreSQL, processor limit, bcrypt, storing ([exact order](M2_PLAN.md#registration)). Only the last two are expensive.
- **Public does not mean without CSRF token.** A guest gets the cookie `XSRF-TOKEN` with the answer to any `GET`, also with a 401. Only the exact address and method are open. No session is created.
- **The client chooses nothing about its rights.** The request type has no field for role, status, ID or version. CUSTOMER is set in [RegistrationService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/RegistrationService.java).
- **Password:** checked and hashed in its NFC form, never trimmed or cut. [PasswordHasher](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordHasher.java) is the only way to bcrypt (cost 12). A damaged or unknown stored value, also with an impossible or excessive cost, never matches and gives no error. Validation messages never quote a value.
- **Address of the client.** Without a proxy (`spring-boot:run`) the backend ignores `X-Forwarded-For`. In the container setup it takes the address from nginx, which replaces the header. This is safe only while nothing else can reach the backend. One more proxy, such as a CDN, must be configured first; otherwise all visitors share one counter.
- **Without PostgreSQL there is no registration**, never one without counting.
- **Tested with made-up values** in the logs of backend, Hibernate, PostgreSQL and nginx: email, name, password and hash are in none of them.
- **Limits.** 409 reveals that an address has an account. A fixed window allows up to twice the number around its border. nginx counts each IPv6 address, while the backend counts /64 networks. The processor limit applies to one backend process. Many addresses together are limited only by it.
  Somebody can register the address of another person until email verification exists (PG-1), and bcrypt's 72 bytes remain (PG-4).

Since M2-03, for login and sessions ([design](M2_PLAN.md#4-sessions-and-authorization), [limits](M2_PLAN.md#5-limits)):

- **A session holds five plain values:** account ID, `security_version`, time of the login, CSRF token, and the grant of SELLER or `none`. The main guard against adding a grant to an open session is the application: `AccountSession.create` is the only writer and refuses a session that is not new. The database is the second: `cun_app` cannot change a stored value, but it **could** add a missing one. [AccountSession](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AccountSession.java) reads status, version and roles from the database in every request that needs a login. There is no cache. If the database fails, the request ends with 500: neither the old rights nor those of a guest.
- **The CSRF token belongs to the session** ([CsrfTokens](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/CsrfTokens.java)), the synchronizer token pattern of [OWASP](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html). Comparing only cookie and header would accept any pair that somebody has planted, and other hosts of the same domain can plant cookies; `SameSite` does not stop them. No signature and so no further secret is needed, because the session is on the server.
- **A revoked session is deleted in the database only.** The answer does not delete the cookie: it could arrive after a new login and delete the new one.
- **Login creates a new session and deletes the one of this browser.** Changing only the ID is not enough: a running request would write the old one back. Guests never have a session.
- **The session gets the version that belongs to the checked password.** Hash, status and version come from one query; after bcrypt they are read again. A change in between refuses the login; a change after it makes the session useless at its first request.
- **Unknown address, wrong password and damaged hash** give the same answer and cost exactly one bcrypt calculation. `ACCOUNT_LOCKED` appears only after the correct password.
- **A password over 72 bytes never matches**, not even when `PasswordHasher` is called directly.
- **Limits** count before bcrypt and in their own transaction. Only a correct password gives an attempt back, and only in the window in which it was counted.
- **Logs** name the account by its ID, taken from the verified login or the found account, never from the client. A failed login with an unknown address is logged without the address. Password, email, hash, session ID and CSRF token are in no log and no error answer ([LoginPrivacyTests](../backend/src/test/java/com/cun/ecommerce/identity/LoginPrivacyTests.java), `test-stack.ps1`).
- **Error pages do not touch the session** (`spring.session.servlet.filter-dispatcher-types`). Otherwise a failed database would fail again there, and the client would get half an answer.
- **Limits of this protection.** Spring Session stores the session ID as plain text, so whoever can read the database can take over open sessions. A guest's CSRF token is tied to nothing: whoever can write cookies for the domain, for example from another host of it, could make a guest register or log in. A late answer to a logout removes the cookie of a newer session ([order for the client](M2_PLAN.md#csrf-for-the-client)). Whoever copies a cookie can use it until the session ends; HTTPS (M9), `HttpOnly` and the time limits reduce this. Requests that are already running finish with their old rights. There is no list of open sessions for the user.

Since M2-05, for password reset and the first admin ([design](M2_PLAN.md#password-reset)):

- **The request says nothing.** Its thread counts the network address, puts the email address into a line and answers 202. Only [ResetLinkWorker](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/ResetLinkWorker.java) looks for the account, on two threads of its own. A full line loses the request; it never runs on the thread of the request, whose time would show it.
- **The database has only the SHA-256 of a token**, so a copy of it opens no account. The token itself is in the memory of one thread and in the email.
- **A token is checked twice:** cheaply before bcrypt, and again under the lock of the account together with the status. The second check decides. One transaction changes the password, raises `security_version`, ends all other links and writes the audit entry.
- **Sessions end through the version**, not by deleting rows. Not even the browser that did the reset is logged in afterwards.
- **The link has the address from `CUN_SITE_URL`.** The start fails for anything but HTTPS or this computer. No header of a client changes it.
- **Emails in logs.** Mail errors quote the recipient, so only class, stack frames and codes are logged ([LoggableException](../backend/src/main/java/com/cun/ecommerce/common/LoggableException.java)). The mail library prints whole emails at a lower level; its level is fixed ([PasswordResetPrivacyTests](../backend/src/test/java/com/cun/ecommerce/identity/PasswordResetPrivacyTests.java) shows both cases).
- **First admin.** Refuses without a terminal, because a file or a pipe would keep the password. Password, code and email address are not in its output, its arguments or its log. The code is in memory only, 8 digits, 10 minutes, 3 mistakes together with the password. A lock in the database lets only one of two commands succeed. The new role ends all sessions and open links of the account.
- **Mailpit shows every email to whoever opens its page.** It listens on this computer only, answers no foreign host name and no foreign page, and is not for a server.
- **Limits of this protection.** Whoever reads the mailbox can take the account, also that of the admin (PG-2). The email travels without encryption between backend and Mailpit; for a real provider TLS and login must be decided with OQ-13. An attacker can cause three emails per hour to one address and so also use up its limit.

Since M2-06, for profile, password change and addresses ([design](M2_PLAN.md#4-sessions-and-authorization)):

- **Ownership is part of each statement.** [Addresses](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/Addresses.java) has no method without the owner, and the owner comes from the session. An address of somebody else and a missing one give the same 404, for admins too.
- **Changing the password needs the current one**, counted by RL-7 before bcrypt. No database connection is held during the calculation. Then one transaction locks the account, compares status and version with the session, stores the hash, raises the version, ends open reset links and writes the audit entry.
- **Afterwards every session has ended**, and this browser gets a completely new one, with a new CSRF token, the version of exactly this change and the old time of the login. So neither a later lock nor the limit of 12 hours can be avoided by changing the password.
  If the new session cannot be stored, there are two cases. CUN notices the failure: 204, and the cookies are removed. A violated constraint on the values is ignored by Spring Session: 204 with the cookie of an empty session, which gets 401 at the next request. In both, the password has changed and nobody is logged in.
- **Address changes check again under the lock** that the session is still valid. The same lock makes the limit of 20 exact. The database itself refuses a second default.
- **The client can set only the fields of the contract.** The name is changed by a statement that names only this column; the database refuses a change of the owner of an address.
- **Logs and audit** contain neither name, phone number nor address ([AccountPrivacyTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountPrivacyTests.java)).
- **Limits of this protection.** Whoever sits at an open session can read and change name and addresses without the password. There is no email about a changed password yet.

Since M2-07, all of this together: which value may be where, who has which right in the database, and what the tests cannot see is in [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md).

Since M1-04, for the database:

- The development database listens only on this computer; since M1-09 so does the backend started with `spring-boot:run` (profile `dev`). Before, it listened on all network addresses. Every connection needs a password, also inside the container.
- Each copy of the repository has its own Compose project, passwords and volume (since M1-09). Without an identity Compose refuses. `reset-database.ps1` checks the project, the volume and the folder, and asks for the name.
  This prevents mistakes, not intent: whoever may use Docker can delete every volume. Known gap: with the variable `COMPOSE_PROJECT_NAME`, `docker compose down` acts on the named project without reading the files of CUN
  ([rules](../infrastructure/README.md#which-copy-owns-which-data)).
- The administrator password is in its own file, which only Compose and the scripts read. It never enters the Spring environment by default; a test checks
  this. This limits what the application can leak. It does not protect the file from other programs of the same user.
- The application does not start when a password is missing or wrong. It never tries another role.
- Health becomes 503 without a reason when the database is unreachable. The reason is only in the log, without passwords.
- Database tests contain statements that destroy data if a privilege is wrong. They run only on a database that carries the random
  identifier of the current run as a comment, which neither `cun_app` nor `cun_migration` can write. The check happens in the test
  classpath, before Flyway and the first test, and refuses when anything is missing or unclear. `mvnw verify` creates that database, its passwords and the
  identifier itself; variables of the shell cannot replace them. A second, unmarked database shows after each run that no test wrote elsewhere. It prevents accidents, not intent: someone
  with the administrator password can mark any database.
- Compose passes passwords as files, so `docker inspect` and `docker compose config` do not show them.

Since M1-11, for the containers:

- nginx is the only entrance. The backend has no port on the computer, and nginx cannot reach the database. All ports listen on this computer only.
- **Forwarded headers.** Anybody can send `X-Forwarded-For` and similar headers. nginx replaces or removes all of them, so only its own values reach the backend, and only nginx
  can reach the backend. The backend uses the address for limits since M2-02, and trusts exactly this one proxy. A further proxy in front of nginx changes this.
- Backend and nginx run without root and without Linux capabilities, cannot get new privileges, and cannot change their program files. The file system of nginx is read-only.
- The backend container receives two passwords as files, never the one of the administrator. No password is a build argument.
- **Where a secret could stay during a build:**

  | Place | Contains | Protection |
  |---|---|---|
  | Build context | Files that Docker receives | `.dockerignore` allows files by type and exact name, not folders. A second list blocks `.env*`, keys and local settings |
  | Build stage | The context, compiled files, build tools | Gets nothing beyond the context. It is not shipped, but multi-stage alone does **not** keep a secret out of it |
  | BuildKit cache | Every step of every stage, on the building computer or in CI | Same. Deleting an image does not empty the cache, so replace a secret that was ever sent |
  | Final image | JRE or nginx, and the application | Copies only results. Anything in `src/main/resources` is inside the JAR |
  | Running container | Passwords as files in `/run/secrets` | Given at the start by Compose, never part of an image |

- **Limits.** `.dockerignore` knows names, not contents: a password written into `application.yml`, `.npmrc` or a Java file passes. Searching the final image does not see the
  other places. Secret scanning ([workflow](DEVELOPMENT_WORKFLOW.md#secret-scanning)) finds known patterns in files, not every secret. Not writing secrets into sources remains the duty of the developer.
- Logs of nginx contain no query string, header, cookie or body. Its error log is limited to the level `alert`, because its messages quote the request line. The price: the reason of a
  502 is not logged, only the status.
- Everything that nginx answers itself, also its errors, has `nosniff`, may not be framed and has the Content Security Policy. `'self'` allows files of CUN, so a file that users upload must never be served as a script from this origin (M3: only as `image/jpeg` from the backend). The policy does not replace escaping. The API keeps the headers of Spring Security and is never cached by nginx.
- **Not yet:** HTTPS, `Secure` cookies, Content Security Policy, rate limits except for registration. Do not open this setup to a network.

Other Actuator endpoints are blocked twice: they are not exposed, and the filter chain denies them if a setting exposes them by mistake.

**Login in the browser (M2-08):**

- Passwords and the token of a reset link exist only in the memory of one tab, never in storage, history, address or query cache. The CSRF token is in its cookie. Session cookies cannot be read by JavaScript.
- The token of a reset link leaves the address before the router starts. Until then it is in the memory of the browser, and in the email. Extensions with access to all pages can read everything on a page.
- `next` is used only if it is certainly a page of CUN ([returnPath.ts](../frontend/src/features/auth/lib/returnPath.ts)). Everything doubtful leads to the account page.
- The page shows its own text for each error code. Texts of the backend are never shown.
- Each reset link is bound to the page that it opened. A late result of an older link cannot remove a newer one or lead away from it.
- Data of the user is read only with a session that the backend has just confirmed or whose token is unchanged. If that cannot be found out, nothing is sent or shown (fail closed). `meta: { public: true }` is **forbidden** for data that depends on
  account, role or right: such a query would survive the logout.
- An error code counts only with its status, a matching `status` in the body and a matching request ID. Only 403 `CSRF_TOKEN_INVALID` allows one repetition, and only 401 `UNAUTHENTICATED` means that nobody is logged in.
- Tabs are coordinated as described in [ARCHITECTURE.md](ARCHITECTURE.md#session-in-the-browser), with its limits. Without Web Locks nobody can log in; this includes plain HTTP under any name other than `localhost`.
- Name, address, phone number and passwords are in memory only: not in storage, history or messages between tabs. They go when the account changes or nobody is logged in (M2-09).
- A route guard is for convenience. The backend decides about every request.
