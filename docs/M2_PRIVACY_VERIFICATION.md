# M2-07: Audit, Security and Privacy Verification

Status: done, accepted by the owner with its limits on 2026-12-29 ([PR 26](https://github.com/Cowboiz/CUN-Ecommerce/pull/26)). Sections 6 and 8 include the correction of the rights in M2-07.2. Baseline `7e8131a` (merge of [PR 25](https://github.com/Cowboiz/CUN-Ecommerce/pull/25)), CI green 8/8. Requirements NFR-03, NFR-06; scenarios ID-18, ID-19, ID-30 of [M2_PLAN.md](M2_PLAN.md#10-tests).

This task checks what M2-01 to M2-06 built. It adds no feature, changes no production code, no migration and no setting. The evidence was made stronger after the first review (M2-07.1, [section 11](#11-evidence-corrected-after-the-review)). The rules themselves are in [M2_PLAN.md, section 7](M2_PLAN.md#7-audit-and-privacy) and [SECURITY.md](SECURITY.md#5-security-logging).

## 1. How it is checked

Four kinds of test, named in the tables below:

| Kind | What is real | Where |
|---|---|---|
| **M** | Nothing outside the JVM; services are replaced | Fast tests |
| **DB** | PostgreSQL 18.7 with the image, roles and settings of the infrastructure folder | `mvnw verify` |
| **HTTP** | DB, and requests over a real connection to the running application. In the classes with "Privacy" or "InLogs" in their name it runs as a separate process with its real log format | `mvnw verify` |
| **Stack** | Packaged images: nginx, backend, PostgreSQL, Mailpit, terminal of the admin command | `scripts/test-stack.ps1` |

Every value is a canary: made up, new in each run. A finding is reported as kind and place, never as value ([Canaries](../backend/src/test/java/com/cun/fixture/Canaries.java)), because the log of CI is public. Every search has a proof that it can find something: an allowed place where the value must be, or a run with the protection removed.

Results on 2026-12-29:

| Suite | Passed | Before M2-07 |
|---|---|---|
| Fast backend tests | 513 | 511 |
| PostgreSQL tests, also in reverse order | 610 | 558 |
| Complete system | 71 checks | 69 |
| Faults of the infrastructure, database, its faults, workspaces | 13, 18, 10, 21 | Same |
| Frontend | 83 | Same |

## 2. Flows and evidence

| Flow | Outcomes sent | Sensitive values | Evidence before M2-07 | Added by M2-07 |
|---|---|---|---|---|
| Registration | Created, duplicate, bad values, bad JSON, failed SQL, limit, too large | Email, name, password, hash | `RegistrationPrivacyTests` (HTTP), Stack | Failure prints no value |
| Login | Accepted, wrong, unknown, locked, damaged hash, not stored, no table, limit | Password, session ID, CSRF token | `LoginPrivacyTests` (HTTP), Stack | — |
| Logout, `GET /auth/me` | Good, old and misplaced token, ended session, session without values | Session ID, CSRF token | `LoginPrivacyTests`, `SessionCsrfTests`, `PasswordChangeTests` (HTTP) | Unusable cookies (`WrongInputTests`) |
| Reset request | Sent, unknown; mail server refusing, failing late, slow, offline | Email, link | `PasswordResetPrivacyTests`, `ResetLinkWorkerTests`, `EmailSenderTests`, Stack | — |
| Reset completion | Done, used, bad token, bad password, refused audit entry | Token, passwords, hashes | `PasswordResetPrivacyTests` (HTTP), Stack | Token is in no table, its SHA-256 only in `password_reset_token`; a bad password leaves a working link as it was (`StoredValuesTests`, `WrongInputTests`) |
| First admin | Done, wrong proofs, no terminal, failed mail, refused audit entry | Password, code, email | `FirstAdminCommandTests` (DB), Stack: screen | Stack: **the code** in all logs and in the database |
| Profile, password change | Done, bad values, wrong password, limit, failed SQL | Name, passwords | `AccountPrivacyTests` (HTTP), Stack | — |
| Addresses | Created, replaced, deleted, foreign, bad values, failed SQL | Recipient, phone, address | `AccountPrivacyTests`, `AddressTests` (HTTP), Stack | — |
| Every body of the contract | Wrong type, NUL, half a character, too long, missing, no object | All of the above | Single endpoints | **All 8 bodies and all their fields**, from `openapi.json`, each with otherwise good values and the exact code (`WrongInputTests`) |
| Broken SQL | Unique, check, length, failed batch, cast | Email, name, hash | `PersonalDataInLogsTests` (HTTP) | — |
| Unexpected exception | Message, cause, suppressed, half an answer | Made-up secret | `LoggableExceptionTests`, `ExceptionLogTests`, `JsonLogTests` (M, HTTP) | — |
| Roles and audit | Allowed, denied, undone, no table | Request ID, name | `RoleTests`, `AuditTests`, `AuditPrivacyTests` (DB, HTTP) | — |

## 3. Where a value may be

| Value | Allowed | Forbidden, and searched |
|---|---|---|
| Email | `user_account.email`; own `/auth/me`, registration and login; recipient in Mailpit | Logs, audit, session, throttle, other answers |
| Name | `user_account.display_name`; own answers | Same |
| Recipient, phone, address | `address`; own answers | Same |
| Password | The request only | Everywhere else |
| Password hash | `user_account.password_hash`, only the present one | Logs, audit, answers, every other column; the hash of an old password everywhere |
| Session ID | `spring_session`, cookie of its owner | Logs, audit, bodies. After a reset the row of an old session is useless and stays until it is used again or expires |
| CSRF token | `spring_session_attributes`, cookie and header | Logs, audit; token of a guest also in the database |
| Reset link | Email in Mailpit; SHA-256 in `password_reset_token` | Raw token in database, logs, answers |
| Code for the first admin | Email in Mailpit | Screen, logs, database |
| Request ID of the client | Technical log, answer | Audit and every other table |
| Address of the client | Technical log for security events; as a hash in `auth_throttle` | Audit, every table as text |
| Database passwords | Files in `/run/secrets` | Logs, images, `docker inspect` |

Two tests search the whole database, and they do not prove the same:

- [StoredValuesTests](../backend/src/test/java/com/cun/ecommerce/identity/StoredValuesTests.java) searches every column of every table after all flows, also inside bytes, and expects exactly twelve places. A value in one more column is noticed. It knows the hashes too: that of each password while it is in use and after its end, and the SHA-256 of each link, calculated from the link in the email.
- `test-stack.ps1` searches the text of `pg_dump` of the complete system. It says whether a value exists, not where. So it proves that passwords, links, the code and ended sessions are nowhere, and that audit and counters have no personal value. **A second copy of a value that may be stored, such as an email in a wrong column, stays unseen there.**

The email in Mailpit is no leak: a mailbox is the place for it. The logs of Mailpit are searched like all others.

## 4. Log settings in effect

Read from the running programs, not from the files:

| Program | Setting | Value | Test |
|---|---|---|---|
| PostgreSQL | `log_error_verbosity` | `terse` | `DatabaseFoundationTests` (both ways to start the database), `PersonalDataInLogsTests` |
| | `log_statement`, `log_min_duration_statement` | `none`, `-1` | Same |
| | `log_parameter_max_length`, `…_on_error` | `-1` (used only by the two logs above, which are off), `0` | Same |
| Driver | `logServerErrorDetail` | `false` | Shown by its effect: `PersonalDataInLogsTests` |
| Backend | Hibernate bind, extract, SQL; Spring Web, JDBC, Security, Session; PostgreSQL driver; Angus and Jakarta Mail | Not below INFO | `PersonalDataInLogsTests` |
| nginx | Access log without query, header, cookie, body; error log at `alert` | | `test-stack.ps1` |

`cun_app` cannot change the settings of PostgreSQL that would bring values into the server log.

No logger is off. After each failure the tests also require the evidence: constraint name, SQLState, exception class, stack frame, request ID, correlation ID and the line of the business event.

## 5. Audit

| Rule | Evidence |
|---|---|
| Events: `PASSWORD_CHANGED`, `PASSWORD_RESET`, `ROLE_GRANTED`, the same list in Java and in the database | `AuditTests` |
| Real actions write exactly one entry with the right actor and target; COMMAND has no account | `PasswordChangeTests`, `PasswordResetTests`, `FirstAdminCommandTests`, Stack |
| Entry and action commit together or not at all; a refused entry undoes the action | `AuditTests`, and each of the three real actions |
| No entry for name and addresses | `StoredValuesTests` |
| No IP address, request ID, email or other personal data | `AuditPrivacyTests`, `StoredValuesTests`, Stack |
| Correlation ID comes from the server and leads to the lines of the technical log | `RequestIdFilterTests`, `AuditPrivacyTests` |

## 6. Rights in the database

Read from PostgreSQL and compared exactly, so an additional right fails the test as well: tables in `AccountSchemaTests`, everything else in [DatabaseRightsTests](../backend/src/test/java/com/cun/ecommerce/DatabaseRightsTests.java).

| Object | `cun_app` | `cun_migration` | PUBLIC |
|---|---|---|---|
| Databases `cun` / `postgres`, `template1` | CONNECT / nothing | CONNECT / nothing | Nothing |
| Schema `cun` / `public` | USAGE / nothing | Owner / nothing | Nothing |
| `user_account` | SELECT, INSERT; UPDATE without `id`, `email`, `created_at` (V8, M2-07.2) | Owner | Nothing |
| `user_role` | SELECT, INSERT | Owner | Nothing |
| `auth_throttle` | SELECT, INSERT, UPDATE, DELETE | Owner | Nothing |
| `spring_session` | SELECT, INSERT, UPDATE, DELETE | Owner | Nothing |
| `spring_session_attributes` | SELECT, INSERT; rows disappear only with their session | Owner | Nothing |
| `audit_log` | SELECT; INSERT without `id` and `created_at` | Owner | Nothing |
| `password_reset_token` | SELECT, DELETE; INSERT of account, hash, end; UPDATE of `used_at` | Owner | Nothing |
| `address` | SELECT, DELETE; INSERT without `id` and times; UPDATE without `id`, `user_id`, `created_at` | Owner | Nothing |
| `flyway_schema_history` | Nothing | Owner | Nothing |
| Future tables / functions | SELECT / nothing | Owner | Nothing |

`cun_admin` is a superuser and can do everything; the application never gets its password. No role is a member of another, and no right can be passed on. 77 statements must fail with SQLState 42501 as `cun_app`, 18 must work. For `user_account`, each column that the table has is also tried alone.

**"Append-only" is a promise about the application only.** `cun_migration` owns `audit_log`, and `cun_admin` may do everything: both can change entries.

## 7. Deliberate faults

Each on a copy with its own temporary database, with the smallest test that can notice it. The unchanged copy is green. A run counts only if the named assertion fails, not for a compile error, a timeout or missing memory.

| Fault | Noticed by |
|---|---|
| None (control, 85 tests) | All green |
| `logServerErrorDetail` is `true` | `PersonalDataInLogsTests`: canary in the application log |
| `log_error_verbosity` not set | `PersonalDataInLogsTests`: canary in the server log; `DatabaseFoundationTests` |
| Hibernate prints bound values | `AccountPrivacyTests` |
| Spring Web at DEBUG | `AccountPrivacyTests` |
| Mail library at TRACE | `PasswordResetPrivacyTests` |
| Exception logged as it is, without `LoggableException` | `ExceptionLogTests`, `JsonLogTests` |
| nginx logs the query | `test-stack.ps1`: a query string |
| Admin command logs its code at WARN and ends with an error | `test-stack.ps1`: the code on the screen and in the logs. The report prints the screen with `***` instead of the code. At INFO nothing appears, because the command logs from WARN on |
| Request ID of the client in the details of an entry | `AuditPrivacyTests` |
| Client decides the correlation ID | `AuditPrivacyTests`, `AuditTests` |
| `cun_app` may UPDATE `audit_log` | `AccountSchemaTests` |
| `cun_app` may DELETE from `audit_log` | `AccountSchemaTests` |
| `cun_app` may change the owner of an address | `AccountSchemaTests` |
| Entry in its own transaction | `AuditTests` |
| Output of a failed test program without masking | `CanariesTests` |
| PUBLIC may read `address` | `DatabaseRightsTests`. **The older comparison of the rights of `cun_app` did not see it** |
| `cun_app` may DELETE from future tables | `DatabaseRightsTests` |
| Names with control characters are accepted | `WrongInputTests`: 500 instead of `VALIDATION_FAILED` |
| Network address of the client in the session | `StoredValuesTests` |
| JSON types are not checked: a number becomes a text | `WrongInputTests`: all 8 bodies. **Before M2-07.1 only 5**: the reset, the request for a link and the password change stayed green, although a number was accepted as the new password |
| A trigger copies each new password hash to another table | `StoredValuesTests`: that column. **Not noticed before M2-07.1** |
| Stored hash of a link is not the SHA-256 of the link | `StoredValuesTests`. **Not noticed by it before M2-07.1**, only by `PasswordResetTests` |
| A bad new password ends the link | `WrongInputTests`: refused, but something has changed |

Four loggers are also switched on in every run of `AccountPrivacyTests`, one at a time, and each must leak: Hibernate bind, Spring JDBC and the PostgreSQL driver at TRACE, Spring Web at DEBUG. So the search for leaks proves itself in CI too.

## 8. Findings

No leak in production code was found. Severity: P0/P1 security hole or loss of data, P2 wrong behaviour, P3 does not block.

| # | Severity | Finding | State |
|---|---|---|---|
| 1 | P2, tests | A failing `RegistrationPrivacyTests` or `PersonalDataInLogsTests`, or a test program that ends with an error, printed the canaries and the complete log into the report. With invented data no harm, but the same pattern would hide a real leak in a public log | Corrected: kinds and places only, printed output is masked |
| 2 | P2, tests | The code for the first admin was searched on the screen of the command, but not in the logs or the database | Corrected in `test-stack.ps1` |
| 3 | P3 | `cun_app` may change `id`, `email` and `created_at` of an account, because V2 grants UPDATE on the whole table. No statement of the application does it | Corrected in M2-07.2 by V8: UPDATE only on `display_name`, `password_hash`, `status`, `security_version`, `updated_at` |
| 4 | P3 | PostgreSQL lets every role change its own password, so `cun_app` can lock itself out. There is no right that could be taken away | Accepted limit of PostgreSQL |
| 5 | P3 | A database that the administrator creates later is open for CONNECT to every role, the default of PostgreSQL. Today there is none besides `cun`, `postgres` and `template1`, all closed | Whoever creates one must revoke it |
| 6 | P2, tests | A failed check of the admin command could print the code: the script searched for it, but did not know it as a secret | Corrected in M2-07.1 |

`DatabaseRightsTests` shows finding 4 and fails when it no longer holds, so that this document stays true.

## 9. Limits

- The two settings do not protect every log. A value of a wrong type in SQL, `RAISE` with a value and SQL built from input still reach the log of PostgreSQL ([list](M2_PLAN.md#7-audit-and-privacy)). `WrongInputTests` shows that no present endpoint has the first way; the other two do not exist in CUN.
- A canary finds only what the test sends, in the forms it searches: text in any letter case and hexadecimal bytes. A value in Base64, encrypted or cut into parts stays unseen, for example only the salt of a password hash.
- The report of the scripts hides known secrets, hashes, cookies, links and every number with exactly eight digits. A secret of another form that the test has not read yet would be printed.
- The path is in the technical log and in `instance` of an error by contract. Whoever puts private data into a path or a request ID puts it into the log.
- Log levels below INFO are not safe, except that emails stay out.
- `docker logs` of the database is read by whoever may use Docker. Who may read which log in production, and for how long, is open (OQ-14, M9).
- Left to later tasks: a worker that waits for a database lock at shutdown (M2-10), locking an account through the real feature (M7).

## 10. Scenarios

| ID | Result | Evidence |
|---|---|---|
| ID-18 | Values of all flows are only in the places of section 3 | `StoredValuesTests`, `test-stack.ps1`, the five `…PrivacyTests` |
| ID-19 | An undone action has no entry; changing, deleting and emptying `audit_log` is refused | `AuditTests`, `AccountSchemaTests`, `DatabaseRightsTests` |
| ID-30 | Absent in answers and all four logs; diagnostics present; settings in effect as documented; wrong types stop before SQL | `PersonalDataInLogsTests`, `WrongInputTests`, `DatabaseFoundationTests`, the five `…PrivacyTests` |

## 11. Evidence corrected after the review

The first review of the pull request found no hole in the application, but three gaps in the evidence. Each was reproduced before the change; the faults ran with the old and the new version of the test.

| Gap | Before | After |
|---|---|---|
| Hashes in the database | The hash of a password was not searched. For the hash of a link only its length was checked, which the table enforces anyway | Both are canaries with an exact place. `searchFindsACopiedHash` copies them to four wrong columns in every run |
| Code of the admin command | Searched, but not hidden: a failed check printed the screen with it | Known as a secret as soon as it is read. A check of its own shows that the report hides it, also before that |
| Wrong input | Any 400 was enough. With an invented link the reset answered 400 whatever the password was | One bad value in an otherwise good request, compared with code and field of the contract. The same request without the bad value must work, and a refused one must change nothing |

Not every bad value has the same code: another JSON type is `MALFORMED_REQUEST`, a broken rule `VALIDATION_FAILED`, any text that is no link `RESET_LINK_INVALID`, and a password with NUL is simply another password.
