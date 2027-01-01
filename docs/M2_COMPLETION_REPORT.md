# M2 Completion Report

**M2 is accepted by the owner since 2027-01-01, with the open limits of [section 23](#23-decision).** Everything here was run between 2026-12-31 and 2027-01-01 on the owner's computer, unless it says CI. The review of `5ece8ba` led to the corrections of M2-10.1, which are included.

## 1. Executive summary

- Accounts, sessions, password recovery, addresses, roles and the audit trail meet FR-ID-01 to FR-ID-05. No fault of level P0 to P2 was found in this acceptance, and no production code was changed.
- A new clone of `main` was built, tested and started by following the documents. It used the JDK, Docker, the build cache and Windows of the same computer, other ports, and for the development mode a limit for the heap. It was **not** an empty computer (section 9).
- The two cases that had no evidence now have it: the database stops during a session, and the application stops while its worker waits for a lock in the database.
- Two requirements are **PARTIAL**: NFR-06, because there is no endpoint for basic metrics, and NFR-04, because no screen reader was tried. Firefox and Safari are **NOT TESTED**. Section 20 lists the rest.

## 2. Baseline

| | |
|---|---|
| Commit | `aabb6456b9e186b158b616a4a19d2263339df359` on `main` |
| CI | [Run 52989759294](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/52989759294), 8 of 8 jobs passed |

## 3. Goals and scope

Goals: [ROADMAP.md](ROADMAP.md#m2--identity). Not in M2: verification of the email address, social login, a real email provider, screens for sellers and admins.

## 4. Tasks

[TASKS.md](TASKS.md#m2--identity) names each task with its merge commit and pull request: 16 to 21 and 24 to 30, without 22 and 23, which are open proposals of Dependabot.

## 5. Architecture

Module `identity` holds accounts, sessions, links and addresses. It writes to `audit` through `AuditApi`, in the same transaction. `config` holds the rules for endpoints, `common` the error format. `ModuleArchitectureTests` checks the borders. Decisions: [M2_PLAN.md](M2_PLAN.md), [SECURITY.md](SECURITY.md).

## 6. Database

| Migration | Content |
|---|---|
| V2 | Accounts and roles |
| V3 | Counters for limits |
| V4 | Sessions |
| V5 | Audit trail, only `INSERT` and `SELECT` for the application |
| V6 | Links for a new password, only the hash |
| V7 | Addresses, one default at most |
| V8 | Narrower `UPDATE` on `user_account` |

V1 comes from M1. All eight ran on the empty database of the clone, and again found nothing to do after a restart.

## 7. API

Ten paths under `/api/v1`: `auth/register`, `auth/login`, `auth/logout`, `auth/me`, `auth/password-reset-requests`, `auth/password-resets`, `me`, `me/password`, `me/addresses`, `me/addresses/{id}`. [openapi.json](openapi.json) is the contract, and the build compares it with the code.

## 8. Screens

SF-11 profile, SF-12 addresses, SF-13 login, SF-14 registration, SF-15 request for a link, SF-16 new password.

| Looked at | Result |
|---|---|
| Suites: 1280, 1024, 768, 360, 320 px; keyboard, focus, axe, waiting and error states, two tabs, two accounts | 41 of 41 with the model, both journeys with the real backend |
| By hand in Edge, clone with the real backend, 1280 px at 200 % zoom | Nothing wider than the window. Content Security Policy present, no complaint in the console |
| Password manager | `autocomplete` is `username`, `current-password` or `new-password` where it belongs. No real manager was tried |
| Session ended elsewhere | Next click leads to the login with a safe return path; "back" shows nothing private |
| Firefox, Safari, screen reader | **NOT TESTED**: not installed. Axe is no certificate for WCAG |

## 9. Fresh clone

`E:\CUN-M2-10-acceptance`, cloned from GitHub.

| Fresh | Used again |
|---|---|
| Repository, settings, passwords, Node.js, npm and Maven folders, Compose project, database, volume | JDK, `fnm`, Git, Docker Desktop with its base images and build cache, Windows |

So this proves that the **repository** is complete, not that the documents suffice on an empty computer.

| Step | Result |
|---|---|
| Activation without settings | Stops and names the file to copy |
| Node.js from `.node-version`, `init-workspace.ps1`, `npm ci` | 9 s, 1 s, 45 s. No value shared with the owner's copy |
| `up -d --build --wait` with other ports | 14 s, because the layers were in the build cache. Four services healthy, ports only on 127.0.0.1, `backend` has none |
| Data | Own volume. `cun_db-data` was never mounted. After `down` and `up`: same accounts, and the session still works |
| Development mode | `db` and `mail` in containers, `spring-boot:run` and `npm run dev` by hand: health 200 directly and through the page, and the account made in the complete system logs in. The first try was stopped at 1 GB of free memory; the second had a heap limit of 300 MB for each JVM, which the documents do not ask for |
| Git | No file changed by any step |

Five documents described an earlier state (section 20, number 2). None of that stopped the start.

## 10. Complete system

`test-stack.ps1` on the clone: 73 of 73. With the scenarios of M2-10: **77 of 77**, and 13 of 13 deliberate mistakes in its own test.

## 11. Sessions and requests at the same time

Rows ID-05 to ID-07, ID-12, ID-13, ID-15, ID-22 to ID-29. The races run against PostgreSQL with real transactions; the order of tabs runs in a real browser.

## 12. Database stops and returns (ID-21)

`test-stack.ps1`, packaged images. Only the container `db` stops. The backend and the volume stay.

| Round | Away | Private API, three requests | Health | After the start: health | Private API |
|---|---|---|---|---|---|
| 1 | 22.1 s | 500, 500, 500 | 503 | 8.2 s | 7.7 s |
| 2 | 22.0 s | 500, 500, 500 | 503 | 0.8 s | 1.0 s |
| 3 | 22.1 s | 500, 500, 500 | 503 | 2.7 s | 3.0 s |

The same test in CI ([run 53003416135](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53003416135), Linux):

| Round | Away | Private API, three requests | Health | After the start: health | Private API |
|---|---|---|---|---|---|
| 1 | 10.5 s | 500, 500, 500 | 503 | 4.9 s | 4.9 s |
| 2 | 0.4 s | 500, 500, 500 | 503 | 0.8 s | 0.8 s |
| 3 | 0.4 s | 500, 500, 500 | 503 | 1.1 s | 0.8 s |

"Away" is the time of a **whole round**: the stop of the container and all requests during the fault, one after another. It is not the time of one request. Later runs in CI:

| Run | Round 1 | Round 2 | Round 3 |
|---|---|---|---|
| [53007977009](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53007977009) | 15.7 s | 0.6 s | 10.7 s |
| [53013370525](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53013370525), `main` | 10.5 s | 0.5 s | 0.5 s |

**The time until a request fails, and until the system is back, differs between environments and between runs. The cause of the differences is not known.** A single request was only measured on the owner's computer, below.

All answers were complete and in the error format, without details and without `Set-Cookie`. No 401: nobody is taken for a guest. Afterwards the **same** session gave the same account and addresses, and the hash over accounts, addresses and session rows was unchanged.

**The time after the start varies.** That test asks one request after another. A second measurement, only on the owner's computer, started requests every 0.5 s, overlapping:

| | Round 1 | Round 2 | Round 3 |
|---|---|---|---|
| PostgreSQL accepts connections | 0.6 s | 0.6 s | 0.6 s |
| First 200, health and private API | 3.6 s | 2.4 s | 2.4 s |
| Requests that failed after the start | 0 | 0 | 0 |

In this measurement the backend was back 1.8 to 3.0 s after PostgreSQL, and each request during the fault took 7.0 s.

**Hypotheses, not proven:**

- The 8.2 s of round 1 can come from the way of asking: a request that already waits would hide a system that is back.
- 5 of the 7 s are the limit of the pool (`connection-timeout`). The other 2 s, and the delay after the start, can come from looking up the name `db`, which does not exist while its container is stopped. The log shows errors for that name.

No setting was changed.

## 13. Stop while a worker waits for a lock

Real PostgreSQL. Another transaction holds the rows of the accounts. `pg_blocking_pids` names the two waiting statements before the stop begins. Six more requests wait in the line. The times come from a copy of the test with a clock and a pause of 3 s added; that copy is not in the repository.

| Measured, lock held beyond the stop | After |
|---|---|
| Line emptied, both threads interrupted. Both statements still wait | 0.02 s |
| Pool closes: the application has stopped waiting | 5.02 s |
| `close()` has returned; both threads are still alive | 5.03 s |
| Both threads have ended, with an error for the closed connection | 5.04 s |
| Both statements **still wait in PostgreSQL** | 8.04 s |
| Lock released; no statement is left, no link is stored | 8.06 s |

| | Lock released during the stop | Lock held beyond the stop |
|---|---|---|
| The two that wait | Link stored, then the email sent. Both links work | No link, no email. **The request still counts** for the limit of the account |
| The six in the line | Never begin; counted in the log | The same |
| Next start | — | A new request brings a link that works |

**What stays although no email was sent.** The worker counts the request for the account (RL-5c, 3 in 1 hour) in a statement of its own, which is committed **before** it waits for the lock. So a person whose link was lost at a stop has one try less in that hour. The limit per address (RL-5b) has counted all eight requests. This follows from the order in `ResetLinkWorker` and `AttemptCounter`; no test looks at the counter after a stop.

**That the lock is still there** after the stop is asked from a second connection: `SELECT … FOR NO KEY UPDATE NOWAIT` is refused with SQLState `55P03`, and succeeds after the release.

What this shows, one by one:

- **Interrupt**: does not end a thread that waits for PostgreSQL.
- **5 seconds**: the time the application waits, not a promise that the worker has ended.
- **End of the thread**: comes from the pool that closes its connection, in this measurement 20 ms later.
- **Statement in PostgreSQL**: outlives the application until the lock is free, then is undone. There is no `lock_timeout`.
- **Process**: with the packaged image the container ended after 5.6 s with exit code 143. In CI it took 5.2 s. Docker did not have to kill it (137, after 35 s). One statement was left in PostgreSQL then, too.

## 14. Privacy, audit and rights

The suites of [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md) passed on the clone, with its table of allowed places. Session IDs and CSRF tokens **are** in the session tables, as designed. The new tests add their own values to the search through all logs.

## 15. Time of the answers

Backend of the clone, bcrypt cost 12, limits unchanged. Requests came from a container in the private network, one at a time, each with another invented client address. nginx was not measured. Intel i7-10750H, 12 threads, Docker with 7.7 GB. Per run and group: 10 to warm up, 30 counted, order shuffled. **No sample was left out, and no 429 came.** Milliseconds:

| Group | Run | Min | Median | p95 | Max |
|---|---|---|---|---|---|
| Login, existing account, wrong password | 1 | 245.6 | 254.1 | 270.0 | 271.8 |
|  | 2 | 242.3 | 249.1 | 268.6 | 277.3 |
|  | 3 | 239.3 | 253.0 | 300.6 | 335.8 |
| Login, unknown address | 1 | 244.6 | 255.4 | 273.1 | 278.0 |
|  | 2 | 239.5 | 248.4 | 266.2 | 273.0 |
|  | 3 | 242.4 | 252.5 | 310.5 | 339.4 |
| Reset request, existing account | 1 | 5.3 | 10.2 | 16.7 | 17.1 |
|  | 2 | 3.6 | 6.0 | 13.3 | 16.1 |
|  | 3 | 3.4 | 4.7 | 13.2 | 17.7 |
| Reset request, unknown address | 1 | 4.9 | 7.3 | 16.9 | 24.4 |
|  | 2 | 3.6 | 8.0 | 13.7 | 15.6 |
|  | 3 | 3.3 | 5.5 | 17.3 | 19.7 |
| Reset request, locked account | 1 | 4.2 | 6.6 | 20.4 | 21.5 |
|  | 2 | 3.6 | 5.9 | 14.7 | 17.7 |
|  | 3 | 3.2 | 4.3 | 13.1 | 33.1 |

- Login: the medians differ by at most 1.3 ms of about 250 ms.
- Reset: the order of the groups changes from run to run. In the first run the existing account was slowest by 2.9 ms, in the others the unknown one by 2.0 and 0.8 ms.
- With 30 samples p95 rests on the two slowest, so it is a rough number.
- This shows no large difference. It does **not** prove that no difference can be measured: many more samples find smaller ones. The limits make collecting them slow. Nothing was changed.

## 16. Test results

| Suite | Clone, `aabb645` | With M2-10 |
|---|---|---|
| Backend, fast | 533 | CI |
| Backend, PostgreSQL | 616 | 618 in CI; the changed class locally |
| Frontend | 355, and types, rules, format, contract | CI |
| Browser | 41 | CI |
| Database, and its failures | 18, 10 | CI |
| Workspaces | 21 | CI |
| Complete system, and its failures | 73, 13 | **77** locally; both in CI |

None failed or was skipped. One heavy suite at a time. Lowest free memory during a suite: 1.2 GB, during the measurements 1.1 GB; lowest space on C: 6.9 GB, 5.9 GB in M2-10.1. The guard at 1 GB stopped one run, the first try of the development mode.

Deliberate faults, each in a copy, after the correct code had passed:

| Fault | Found by |
|---|---|
| Email before the link is stored | `PasswordResetShutdownTests`, both new tests |
| Application does not wait for its workers | The same, lock released |
| The line is worked off during the stop | The same, lock released |
| Session store hides a database error, so the person counts as a guest | `test-stack.ps1`: 401 in all three rounds |
| The test itself releases the lock before it looks (M2-10.1) | `PasswordResetShutdownTests`: `55P03` expected, `00000` found. The older check `isHeld()` stayed green |

In the run with the hidden database error **four** checks failed, but only one because of the fault: "somebody who is logged in gets a complete error". The other three, both journeys in the browser and the counter that depends on their registrations, failed because the copy had no `node_modules`. They prove nothing.
Two first tries were no faults at all, because another part of the code did the same work, and stayed green. They were rewritten and are not counted.

## 17. Traceability

States: PASS, FAIL, PARTIAL, NOT TESTED, DEFERRED, ACCEPTED LIMITATION. PASS covers the criterion only. A limit marked ACCEPTED LIMITATION is **not** part of it: that point is not shown, and the owner knows it. "CI" is the run of section 2, "clone" the run of section 9.

| ID | Criterion | Test case | Evidence | State | Limit | Next |
|---|---|---|---|---|---|---|
| FR-ID-01 | Valid data gives a CUSTOMER; same email 409; only a hash is stored | `RegistrationTests`, `RegistrationRequestTests`, `PasswordPolicyTests`, `test-stack.ps1` | CI, clone | PASS | Addresses are not verified (R-19) | PG-1 |
| FR-ID-02 | New session at login; old session 401 after logout | `LoginTests`, `SessionTests`, `SessionCsrfTests`, `tabs.spec.ts` | CI, clone | PASS | — | — |
| FR-ID-03 | Password change needs the present one and ends other sessions | `ProfileTests`, `PasswordChangeTests`, `account.test.tsx`, `accounts.spec.ts` | CI, clone | PASS | — | — |
| FR-ID-04 | One default at most; foreign address 404 | `AddressTests`, `account.test.tsx` | CI, clone | PASS | ACCEPTED LIMITATION: lost update of an address | — |
| FR-ID-05 | Same answer and similar time; link works once; sessions end | `PasswordResetTests`, `PasswordResetRaceTests`, `test-stack.ps1`; [time](#15-time-of-the-answers) | CI, clone, measurement | PASS | 30 samples find only a large difference | PG-4 |
| BR-18 | Link works once, 30 minutes, newer link ends older ones | `PasswordResetTests` | CI, clone | PASS | — | — |
| D9 | First admin only by command with password and email code | `FirstAdminCommandTests`, `CommandLineTests`, `test-stack.ps1` | CI, clone | PASS | Does not stop an operator with bad intentions | PG-2, PG-3 |
| Audit | Entry and change together or not at all; nobody edits entries | `AuditTests`, `AuditPrivacyTests`, `StoredValuesTests`, `DatabaseRightsTests` | CI, clone | PASS | Three kinds of event so far | M3, M7 |
| NFR-03 | Security baseline, ownership of each resource | Rows ID-02 to ID-30 | CI, clone | PASS | Resources of sellers do not exist yet | M3 |
| NFR-04 | WCAG 2.2 AA | `pages.spec.ts`: axe, keyboard | CI, clone | PARTIAL | Axe is no certificate. Screen reader NOT TESTED | M8 |
| NFR-05 | Usable from 360 px | `pages.spec.ts`: 1280 to 320 px | CI, clone | PASS | Firefox and Safari NOT TESTED | M8 |
| NFR-06 | Structured logs with request ID, health, **basic metrics** | `JsonLogTests`, `RequestIdTests`, `test-stack.ps1` | CI, clone | PARTIAL | **No metrics endpoint exists** | Own task before the load test of M8 |
| NFR-08 | Module boundaries checked in each build | `ModuleArchitectureTests` | CI, clone | PASS | — | — |
| NFR-09 | Vietnamese pages, codes without language | `auth.test.tsx`, `account.test.tsx`, `ApiErrorTests` | CI, clone | PASS | — | — |
| ID-01 | Same email, 10 at once | `RegistrationTests` | CI, clone | PASS | — | — |
| ID-02 | Client cannot choose role, status or ID | `RegistrationTests` | CI, clone | PASS | — | — |
| ID-03 | Borders of the password, the same in Java and JavaScript | `PasswordPolicyTests`, `LoginTests`, `newPassword.test.ts` | CI, clone | PASS | — | PG-4 |
| ID-04 | Unknown email and wrong password look the same | `LoginTests`; [time](#15-time-of-the-answers) | CI, clone, measurement | PASS | As FR-ID-05 | PG-4 |
| ID-05 | New session at each login | `LoginTests`, `SessionTests`, `PasswordChangeTests` | CI, clone | PASS | — | M3: SELLER |
| ID-06 | Logout, 30 minutes, 12 hours, version, lock | `SessionTests` | CI, clone | PASS | The lock is SQL in the test | M7 |
| ID-07 | CSRF on every change | `SessionCsrfTests`, `ProfileTests`, `coordinator.test.ts` | CI, clone | PASS | — | — |
| ID-08 | RL-1 to RL-7 | `FailedLoginLimitTests`, `RegistrationLimitTests`, `PasswordResetTests`, `PasswordChangeTests`, `test-stack.ps1` | CI, clone | PASS | Not compared with real traffic | PG-4 |
| ID-09 | One rule for each endpoint and role | `EndpointRulesTests`, `RoleTests`, `EndpointAccessTests` | CI, clone | PASS | Roles are proven with **test endpoints**. No real endpoint for sellers or admins exists | M3 |
| ID-10 | Command for the first admin | `FirstAdminCommandTests`, `CommandLineTests`, `CommandTests`, `test-stack.ps1` | CI, clone | PASS | — | — |
| ID-11 | Reset for known, unknown, locked | `PasswordResetTests`; [time](#15-time-of-the-answers) | CI, clone, measurement | PASS | As FR-ID-05 | PG-4 |
| ID-12, ID-13 | Link once; no session of the old password survives | `PasswordResetTests`, `PasswordResetRaceTests` | CI, clone | PASS | — | — |
| ID-14 | Mail server down, slow; line full; stop while a worker waits for the database | `ResetLinkWorkerTests`, `ResetLinkWorkerShutdownTests`, `PasswordResetShutdownTests`, `test-stack.ps1` | CI, clone; the lock: M2-10 | PASS | A link that was not sent is lost, and counts for the limit; the person asks again | [Backlog](RISK_REGISTER.md#maintenance-backlog) |
| ID-15 | Password change, two at once | `PasswordChangeTests` | CI, clone | PASS | — | — |
| ID-16, ID-17 | Foreign address; default and 20 at most | `AddressTests` | CI, clone | PASS | — | — |
| ID-18, ID-30 | Made-up secrets in no log, entry or wrong table | `M2_PRIVACY_VERIFICATION.md` lists all classes; `test-stack.ps1` | CI, clone | PASS | ACCEPTED LIMITATION: finds only the values that were sent, on the paths that ran | Each milestone |
| ID-19 | Audit follows the transaction and cannot be changed | `AuditTests`, `AccountSchemaTests` | CI, clone | PASS | — | — |
| ID-20 | Guard, return path, private data at the end | `auth.test.tsx`, `account.test.tsx`, `accounts.spec.ts` | CI, clone | PASS | ACCEPTED LIMITATION: cache is examined without a real browser | — |
| ID-21 | Database stops and returns during a session | `test-stack.ps1`, three rounds | M2-10, CI | PASS | The time until a failure differs between environments and runs ([section 12](#12-database-stops-and-returns-id-21)) | M8 |
| ID-22 | Undone change keeps version and sessions | `SessionTests`, `PasswordChangeTests`, `PasswordResetTests` | CI, clone | PASS | — | — |
| ID-23 | Removed role counts at the next request | `RoleTests` | CI, clone | PASS | Removed with SQL | M3, M7 |
| ID-24 | Account cannot be read: error, never a guest | `SessionTests`, `test-stack.ps1` (ID-21) | CI, clone, M2-10 | PASS | — | — |
| ID-25, ID-29 | Reset, change, lock and new link at once | `PasswordResetRaceTests`, `PasswordChangeTests`, `AddressTests` | CI, clone | PASS | ACCEPTED LIMITATION: **lock is SQL in the test** | M7 |
| ID-26 | Session rows cannot be deleted | `PasswordResetTests` | CI, clone | PASS | — | — |
| ID-27 | Never more bcrypt than processors | `PasswordHasherTests`, `LoginTests` | CI, clone | PASS | — | M8 |
| ID-28 | Lock or reset before the session is renewed | `PasswordChangeTests` | CI, clone | PASS | — | — |
| D1 to D8, D10 to D12 | As accepted in [M2_PLAN.md](M2_PLAN.md#1-decisions-for-the-owner) | Rows above | CI, clone | PASS | Decisions were not changed | — |
| FR-ID-06, FR-ID-07 | Social login, verification of the address | — | — | DEFERRED | Not in the MVP | PG-1 |

The names of the tests come from the evidence tables of [M2_PLAN.md](M2_PLAN.md#12-state).

## 18. Exceptions for vulnerabilities

34, all from M1, none added or extended: 31 for the PostgreSQL image, 3 for libraries of the tests. **One, CVE-2026-124747, ends on 2027-01-31**, the others on 2027-03-31. Reviewed on 2027-01-01: all 34 are still needed. CI refuses an entry from 00:00 UTC **of** its end date. Evidence and the plan for January: [VULNERABILITY_EXCEPTIONS.md](VULNERABILITY_EXCEPTIONS.md#review).

## 19. Known limitations

| Limitation | State |
|---|---|
| An address changed in two places at once: the last one wins | Accepted, 2026-12-31 |
| The cache of the frontend is examined only without a real browser | Accepted, 2026-12-31 |
| An account is locked with SQL in the tests; roles are proven with test endpoints | Until M7 and M3 |
| A link that waits at a stop is lost | Accepted design; the person asks again. That the request still counts was found in M2-10.1 |
| Addresses of email are not verified | PG-1 |

## 20. Findings, risk and debt

| # | Level | Finding | State |
|---|---|---|---|
| 1 | P3 | NFR-06 asks for basic metrics, but no endpoint exists. The M1 report did not say so | Open, task before the load test of M8 |
| 2 | P3 | README, ROADMAP, API_CONTRACT and two more READMEs described an earlier state | Corrected in M2-10 |
| 3 | P3 | While the database is away, each request with a session holds a thread, on the owner's computer for about 7 s. Many at once could use up all threads, and then health is late too. Not tried under load | Open for M8 |
| 4 | P3 | While the database is away, health answers 503 without a cookie, as Docker asks, but 500 to a browser with a session, because the session is read first | Open; the state "not healthy" is right in both cases |
| 5 | P3 | No `lock_timeout`: a statement can outlive the application until the lock is free | Open; decide with the lock order of M4 |
| 6 | P3 | A link lost at a stop still counts for RL-5c | Open; decide together with 5 |
| 7 | P3 | No screen reader, Firefox or Safari was tried | Open for M8 |

State and plan of the open ones: [backlog](RISK_REGISTER.md#maintenance-backlog).

## 21. Rollback

M2-10 changes tests and documents only: revert the commit. For M2 itself, containers go back to an earlier image, but migrations are not undone. V2 to V7 only add. V8 takes rights away; the version before it was run on V8 in M2-07.2. Sessions and links are lost if the tables go, accounts must not.

## 22. Before M3

| Item | State |
|---|---|
| M2 accepted | Yes, with the limits of section 23 |
| OQ-11: wording of FR-CAT-09, FR-SEL-04, FR-ADM-05 | Open, owner. Accepted on 2027-01-01 ([M3](M3_DECISIONS.md)) |
| OQ-17: review of the shop name and description | Open, owner. Accepted on 2027-01-01 ([M3](M3_DECISIONS.md)) |
| ADR-0013: storage of attributes | **Proposed**, owner. Accepted on 2027-01-01 ([M3](M3_DECISIONS.md)) |
| Screens to review | SF-01 to SF-05, SF-17, SC-02 to SC-04, SC-10, AD-02 to AD-04 |
| New session ID when somebody becomes SELLER, and parallel requests with the old one | [Requirement](M2_PLAN.md#new-seller-role-requirement-for-m3); M3 designs it. Replaced on 2027-01-01 by rights that only a new login gives ([E4](M3_DECISIONS.md)) |
| Data of another shop; checking rights again in the transaction; lock order with tests for deadlocks | Rules exist in [M2_PLAN.md](M2_PLAN.md#requests-that-are-already-running) and [DATABASE_DESIGN.md](DATABASE_DESIGN.md#lock-order) |
| PG-1 to PG-4 | Not needed for M3; needed before production ([ROADMAP.md](ROADMAP.md#gates-before-production)) |

## 23. Decision

| | |
|---|---|
| Decision of the owner, 2027-01-01 | M2 is accepted with these open limits: NFR-06 PARTIAL, NFR-04 PARTIAL, Firefox and Safari NOT TESTED, and the open findings of section 20 |
| Last independent review, 2027-01-01 | PASS. All ten findings of the review of `5ece8ba` are closed |
| Accepted limits | A stop of the worker can use up one request for a link without an email. Time, privacy in the browser and the cache are proven only as far as sections 12 to 15 and 19 say. The fresh clone ran on the same computer, with its tools and build cache |
| Merge | [PR 31](https://github.com/Cowboiz/CUN-Ecommerce/pull/31), reviewed head `dccfd6c`, merge commit `e40d954ba56914c3bc1496a69eacda16adb5b96e` |
| CI on `main` | [Run 53013370525](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53013370525), 8 of 8 jobs |
| State of M2-10 | **DONE** |
