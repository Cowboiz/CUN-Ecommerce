# Tasks

Only place where progress is recorded. Status: `TODO`, `IN PROGRESS`, `BLOCKED`, `IN REVIEW`, `DONE`.
Later milestones are divided into tasks when they become next; see [ROADMAP.md](ROADMAP.md).

## M0 — Planning

| ID | Task | Status | Note |
|---|---|---|---|
| M0-01 | Discover existing context | DONE | No earlier CUN material found |
| M0-02 | Requirements baseline | DONE | Accepted 2026-12-24; wording of 3 items accepted 2027-01-01 (OQ-11) |
| M0-03 | Architecture, data, API, security design | DONE | Direction accepted |
| M0-04 | Testing, workflow, roadmap | DONE | Direction accepted |
| M0-05 | ADRs | DONE | 0001–0012 Accepted; 0013 and 0014 were Proposed, not needed for M1 |
| M0-06 | UI/UX direction, screens, journeys | DONE | Direction accepted; detailed screens validated per milestone |
| M0-07 | Checkout and payment review | DONE | Design only; proven by tests in M4–M6 |
| M0-08 | Owner approves M0 closure | DONE | Approved 2026-12-24 |
| M0-09 | ADR-0012 final review | DONE | Accepted 2026-12-24 |
| M0-10 | Final audit, repository configuration, baseline commit | DONE | Documentation checks and secret scan passed before the commit |

**M0 is complete.** ADR-0013, OQ-11 and OQ-17 were decided on 2027-01-01 ([M3_DECISIONS.md](M3_DECISIONS.md)). Open for later: ADR-0014 before M6.

## M1 — Foundation (approved 2026-12-24; tasks start one at a time)

Details, acceptance criteria and commands: [M1_PLAN.md](M1_PLAN.md).

| ID | Task | Status | Depends on |
|---|---|---|---|
| M1-01 | Repository conventions | DONE | M0 |
| M1-02 | Isolated JDK 21 and Node.js 24, activation script; Docker Engine running | DONE | — |
| M1-03 | Spring Boot skeleton | DONE | M1-01, M1-02 |
| M1-04 | PostgreSQL and Flyway | DONE | M1-03 |
| M1-05 | Error format, request ID, health | DONE | M1-03 |
| M1-06 | Module boundary verification | DONE | M1-03 |
| M1-07 | React skeleton with design tokens | DONE | M1-01, M1-02 |
| M1-10 | Test infrastructure | DONE | M1-04, M1-07 |
| M1-11 | Containers and nginx | DONE | M1-05, M1-10 |
| M1-08 | CI | DONE | M1-06, M1-11 |
| M1-09 | Clean clone check and [M1 report](M1_COMPLETION_REPORT.md) | DONE | M1-08 |

M1-02 was merged on 2026-12-24 as `b34180d` (pull request 1), M1-01 as `8f8acc5` (pull request 2),
M1-03 as `29b3b9f` (pull request 3), M1-04 as `8d54494` (pull request 4), M1-05 on 2026-12-25 as `81043e8` (pull request 5), M1-06 as `2663a4f` (pull request 6),
M1-07 as `c96f461` (pull request 7), M1-10 as `db2a3e3` (pull request 8), M1-11 as `2a67f2c` (pull request 9), M1-08 on 2026-12-26 as `1af5d8f` (pull request 10),
M1-09 as `23896a3` (pull request 15). **M1 is complete**; CI on `main` passed for that merge.

## M2 — Identity

Details and decisions: [M2_PLAN.md](M2_PLAN.md). The order below and decisions D1 to D3 are accepted (2026-12-26), also D4 to D12.

| ID | Task | Status | Depends on |
|---|---|---|---|
| M2-00 | Design and plan | DONE. Merged as `1b2462e` ([PR 16](https://github.com/Cowboiz/CUN-Ecommerce/pull/16)) | M1 |
| M2-01 | Account schema, safe database logs | DONE. Merged as `8334710` ([PR 17](https://github.com/Cowboiz/CUN-Ecommerce/pull/17)) | M2-00 merged |
| M2-02 | Registration, password rules, limits, OpenAPI document | DONE. Merged as `e191891` ([PR 18](https://github.com/Cowboiz/CUN-Ecommerce/pull/18)) | M2-01 |
| M2-03 | Login and session | DONE. Merged as `e657802` ([PR 20](https://github.com/Cowboiz/CUN-Ecommerce/pull/20)) | M2-02 |
| M2-04 | Roles, audit | DONE. Merged as `8aa34b7` ([PR 21](https://github.com/Cowboiz/CUN-Ecommerce/pull/21)) | M2-03 |
| M2-05 | Password recovery, first admin | DONE. Merged as `cd4bd38` ([PR 24](https://github.com/Cowboiz/CUN-Ecommerce/pull/24)) | M2-04 |
| M2-06 | Profile, password change, addresses | DONE. Merged as `7e8131a` ([PR 25](https://github.com/Cowboiz/CUN-Ecommerce/pull/25)) | M2-04 |
| M2-07 | Audit and privacy verification, [report](M2_PRIVACY_VERIFICATION.md) | DONE | M2-05, M2-06 |
| M2-07.2 | V8: narrower UPDATE on `user_account`, [finding 3](M2_PRIVACY_VERIFICATION.md#8-findings) | DONE | M2-07 |
| M2-08 | Login screens | DONE. Merged as `c158b23` ([PR 28](https://github.com/Cowboiz/CUN-Ecommerce/pull/28)); js-yaml 4.3.3 as `0a0aa4e` ([PR 29](https://github.com/Cowboiz/CUN-Ecommerce/pull/29)) | M2-03, M2-05, screens approved |
| M2-09 | Account screens | DONE. Merged as `aabb645` ([PR 30](https://github.com/Cowboiz/CUN-Ecommerce/pull/30)) | M2-06, M2-08 |
| M2-10 | Acceptance, [report](M2_COMPLETION_REPORT.md) | DONE. Merged as `e40d954` ([PR 31](https://github.com/Cowboiz/CUN-Ecommerce/pull/31)) | M2-07, M2-09 |

**M2 is accepted** (owner, 2027-01-01) with [open limits](M2_COMPLETION_REPORT.md#23-decision): NFR-04 and NFR-06 PARTIAL; Firefox, Safari and screen readers NOT TESTED. CI on `main` passed for that merge ([run 53013370525](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53013370525)).

## M3 — Sellers and catalog

Design: [M3_PLAN.md](M3_PLAN.md), decisions: [M3_DECISIONS.md](M3_DECISIONS.md). The owner accepted E1 to E17 on 2027-01-01. Each task below starts only with its own brief; scope and evidence are in [section 16](M3_PLAN.md#16-tasks).

| ID | Task | Status | Depends on |
|---|---|---|---|
| M3-00 | Design review and plan, with M3-00.1 and the corrections of M3-00.2 | DONE. Merged as `36bb495` ([PR 32](https://github.com/Cowboiz/CUN-Ecommerce/pull/32)); CI on `main` passed, 8 of 8 jobs ([run 53141062072](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53141062072)) | M2 |
| — | Flaky test of `/test/stream` in `ExceptionLogTests` | DONE. Merged as `16badaa` ([PR 33](https://github.com/Cowboiz/CUN-Ecommerce/pull/33)); CI on `main` passed, 8 of 8 jobs ([run 53145175310](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53145175310)). Repairs the test only: [production](M3_PLAN.md#before-images-are-delivered) is checked in M3-11 | — |
| M3-01 | Public API of `identity`, grant ID, seller rights from a new login, lock order | DONE, with the corrections of M3-01.1 (finding P3-A closed). Merged as `7878edc` ([PR 34](https://github.com/Cowboiz/CUN-Ecommerce/pull/34)); CI on `main` passed, 8 of 8 jobs ([run 53262993528](https://github.com/Cowboiz/CUN-Ecommerce/actions/runs/53262993528)). [Results](M3_PLAN.md#results-of-m3-01), [accepted limits](M3_PLAN.md#accepted-limits-of-m3-01) | M3-00 merged |
| M3-02 | Table `shop`, application, own shop | IN REVIEW. Tested locally, [results](M3_PLAN.md#results-of-m3-02); the complete run of the last state is left to CI. Not merged | M3-01 |
| M3-03 | Decisions about shops, role, history, audit, suspended shops | TODO | M3-02 |
| M3-04 | Shop profile, review of names, public shop | TODO | M3-03 |
| M3-05 | SF-17, Seller Center frame, SC-02, SC-10 | TODO | M3-04, screens approved |
| M3-06 | Admin frame, AD-02 | TODO | M3-05, screen approved |
| M3-07 | Category tree, attributes, values | TODO | M3-03 |
| M3-08 | AD-04 | TODO | M3-06, M3-07, screen approved |
| M3-09 | Product, options, variants, classification, versions | TODO | M3-07 |
| M3-10 | Moderation, decisions, history, `shop_active` | TODO | M3-09 |
| M3-11 | Images: upload, storage, delivery, cleaning | TODO | M3-10 |
| M3-12 | SC-03, SC-04 | TODO | M3-05, M3-11, screens approved |
| M3-13 | AD-03 | TODO | M3-08, M3-11, screen approved |
| M3-14 | Public list, search, detail, measurement | TODO | M3-11 |
| M3-15 | SF-01 to SF-05 | TODO | M3-14, screens approved |
| M3-16 | Acceptance and report | TODO | All |
