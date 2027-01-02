# Risks, Assumptions and Open Questions

## Open questions

None of these blocks the start of M1.

| ID | Question | Working assumption | Resolve before |
|---|---|---|---|
| OQ-19 | Which other decisions may an admin not make about their own shop: refunds, actions on orders, settings such as the commission, vocabularies used by the own products? E12 of M3 covers only approval, rejection and reinstatement; suspending the own shop or product is allowed (owner, 2027-01-01) | **Proposed, not decided.** Proposal: refuse refunds and actions on orders of the own shop in the milestone that builds them | M5 for orders, M7 for the rest |
| OQ-15 | Owner registers for the VNPay sandbox | Done by then; a local fake is used otherwise | M6 |
| OQ-12 | Real settlement policy: who handles COD cash, payout timing, cost of failed deliveries, tax | Simulation under BR-11, BR-12 and BR-17 | M7 |
| OQ-08 | Hosting provider, domain, budget | One small Linux host | M9 |
| OQ-13 | Email provider for the public site | Any SMTP service; none chosen | M9 |
| OQ-14 | How long is personal data kept? | Undefined | M9 |
| OQ-16 | Logo and licensed product photography | Text wordmark; images with a recorded licence. The home page needs none (E14 of M3) | M3-16 for sample images, M9 for logo |

## Resolved questions

| ID | Question | Owner decision, 2026-12-24 unless another date is named |
|---|---|---|
| OQ-01 | Requirement baseline | Accepted: multi-vendor marketplace with variants |
| OQ-02 | UI/UX | Visual direction accepted ([UI_UX_GUIDELINES.md](UI_UX_GUIDELINES.md)). Detailed screens are validated at the start of the milestone that builds them |
| OQ-03 | Commission | Configurable. The real commercial rate is **deferred** to M9; development uses an example value |
| OQ-04 | COD cash | Simulated in development; real handling moved to OQ-12 |
| OQ-05 | Shipping fee | Configurable flat rate, applied per seller order (BR-16) |
| OQ-06 | Password reset | In MVP |
| OQ-07 | Gateway | VNPay sandbox |
| OQ-18 | GitHub repository | Public at `Cowboiz/CUN-Ecommerce`; no licence at this stage |
| OQ-09 | What CUN sells | Fashion & Lifestyle first, extensible to others |
| OQ-10 | Product approval | Required before first publication |
| OQ-11 | Wording of FR-CAT-09, FR-SEL-04, FR-ADM-05 | Accepted unchanged, 2027-01-01 ([E1](M3_DECISIONS.md)) |
| OQ-17 | Review of shop name and description | Name yes, description no, 2027-01-01 ([E2](M3_DECISIONS.md)) |

## Risks

Likelihood and impact: L, M, H.

| ID | Risk | L | I | Mitigation | Trigger to act |
|---|---|---|---|---|---|
| R-01 | Long scope for one developer. The owner chose to keep it and control complexity by increments | H | M | Vertical slices; each milestone can be demonstrated alone; Post list is firm | Two milestones in a row miss their acceptance criteria |
| R-02 | Overselling or double release of stock | M | H | Atomic conditional update, check constraints, state guard, concurrency tests | Any integrity test failure |
| R-03 | Duplicate, late or forged payment notifications | H | H | Signature and amount checks, row locks, refund records | Any payment test failure |
| R-04 | One seller accesses another's data | M | H | Ownership in every query, automated cross-tenant tests | Endpoint without an ownership test |
| R-05 | Module boundaries erode | M | M | Automated boundary verification in the build | Verification is disabled or bypassed |
| R-06 | Recent major versions (Spring Boot 4, React Router 8, Zod 4) lack examples or library support | M | M | Use version-specific official docs; pin versions; compatibility check in M1 | A library blocks an upgrade |
| R-07 | AI-generated code is merged without being understood | H | H | Owner explains each change before merging; small pull requests; learning checkpoints | Owner cannot explain a merged change |
| R-08 | VNPay sandbox is unavailable or registration is refused | M | M | Gateway behind an interface; local fake for tests and demos | Registration not complete when M6 starts |
| R-13 | An IPN is lost for good: VNPay stops after 10 calls, 5 minutes apart | M | H | The application asks VNPay for missing results (ADR-0014) | Unresolved attempts appear |
| R-14 | Product review becomes a bottleneck, or sellers dislike being hidden after an edit | M | M | Warn before saving; oldest-first queue; admin-controlled variant values; published and draft revisions as a future enhancement | Edits wait more than a day |
| R-17 | A new editable field is added without classification and avoids review | M | H | Material by default (BR-19); a test fails for unclassified fields | That test fails |
| R-18 | A seller raises the price sharply after approval | M | M | Buyer sees and confirms the real total; admin can suspend | Complaints about a shop |
| R-15 | Password reset is abused for spam or account discovery | M | M | Neutral response, limits per account and IP, short single-use tokens | Unusual reset volume |
| R-19 | Somebody registers the email address of another person, because addresses are not verified in MVP | M | L | The owner of the address takes over by password reset, which ends all sessions. ADMIN needs password and email code (M2-05). Gate PG-1 of the [roadmap](ROADMAP.md#gates-before-production) | Complaint, or many unused accounts |
| R-20 | Limits per IP block people who share one address | M | M | Higher limits per IP, exact limits per account, `Retry-After`; configurable. In use for registration, login and password reset; the limit of the password change is per account | Many 429 answers from one address |
| R-21 | The only admin is lost or locked, or their password or mailbox is stolen | L | H | Gates PG-2 and PG-3 before production; until then only invented data | Admin cannot log in |
| R-16 | Images without a licence in a public portfolio | M | M | Record source and licence of each image | Image without a record |
| R-22 | Somebody uses the session ID of a customer and would become a seller with the approval of the shop | L | H | Built and tested on PostgreSQL in M3-01: seller rights only from a new login, tied to the ID of the grant ([M3_PLAN.md](M3_PLAN.md#6-seller-rights-and-sessions)). **Remaining risk, accepted by the owner on 2027-01-01:** a session stolen after that login has seller rights until it ends | Seller actions that the owner does not know |
| R-23 | A picture fills the memory or attacks the decoder | M | H | Designed, not built: size read before decoding, one at a time, always a new file ([M3_PLAN.md](M3_PLAN.md#11-images)). Memory is measured in M3-11 | Backend restarts after an upload |
| R-24 | Files and rows of images disagree after a crash, a rollback or a restored backup | M | M | Designed, not built: row decides, daily cleaning after 24 hours, backup of the database before the files | Pictures missing, or the volume grows without new products |
| R-27 | Two modules lock accounts, shops and products in different orders | L | H | Locks of accounts built and tested in M3-01, account before shop in M3-02, the others designed: one order for all, account first, and no lock is made stronger later ([DATABASE_DESIGN.md](DATABASE_DESIGN.md#lock-order)). The review of M3-00 found such an upgrade in the approval of a shop; corrected on paper. Parallel tests on PostgreSQL in M3-01, M3-03 and M3-10 | Deadlock errors in the log |
| R-28 | With a single admin, that person's shop can never be approved | M | L | Accepted (E12). A second admin | The owner wants to sell themselves |
| R-29 | Somebody holds a good slug with an application that is never approved, or applies with the name of a brand | M | L | Accepted (owner, 2027-01-02): one account holds at most one slug, and an admin sees the name before the shop is public. Nothing gives a slug back in the MVP | Complaint of the owner of a name |
| R-25 | Search by `LIKE` is too slow | M | M | Measured with 10,000 products in M3-14; `pg_trgm` as the next step | More than 100 ms |
| R-26 | An admin changes the meaning of a label, and approved products say something else | L | M | Designed, not built: warning on the page, audit entry, code cannot change | Complaint about a product that nobody changed |
| R-09 | IPN cannot reach a developer machine | H | L | Signed IPN fixtures locally; real callback tested on the deployed environment | — |
| R-10 | Secrets committed to git | M | H | Environment variables, secret scanning, `.gitignore` since the first commit | Scanner finding: rotate at once |
| R-11 | Uploaded images lost on redeploy | M | M | Persistent volume included in backups; storage behind an interface | Hosting has no persistent disk |
| R-12 | Used as a real business without legal review | L | H | Sandbox payments only; Vietnamese e-commerce and personal-data obligations need professional review first | Any plan to take real orders |

## Assumptions

| ID | Assumption |
|---|---|
| A-01 | One developer, assisted by AI agents |
| A-02 | One backend instance is enough for MVP |
| A-03 | VND only, Vietnamese UI only |
| A-04 | Documentation is in English; learning material is in Vietnamese |
| A-05 | Development happens on Windows with PowerShell; CI and deployment run on Linux |
| A-06 | Shipping and commission values used in development are examples, not policy |

## Maintenance backlog

"Accepted for M2" means that M2 may end with it, not that it is solved.

| Item | Severity | State | Reach | Plan |
|---|---|---|---|---|
| minimatch 11.0.23, CVE-2026-162207 (GHSA-p9q2-3w37-w9wr), corrected in 11.0.25 | Medium | Open | Development only: tools for code rules and types. Not in the built files or images | Next dependency maintenance; not part of M2-09. The CI gate stops at High and Critical |
| NFR-06 is PARTIAL: no endpoint for basic metrics ([M2 report](M2_COMPLETION_REPORT.md#20-findings-risk-and-debt), 1) | Low | Accepted for M2, open | Operation. Logs, request ID and health exist | Own task before the load test of M8 ([roadmap](ROADMAP.md#m8--integration-and-quality)). The owner approves design and access then. Never reachable from the Internet |
| While the database is away, a request can wait before it fails, 7 s when single requests were measured on the owner's computer. The time until a request fails, and until the system is back, differs between environments and between runs. The cause of the differences is not known. ([M2 report](M2_COMPLETION_REPORT.md#12-database-stops-and-returns-id-21)) | Low | Accepted for M2, open | Many at once could use up all threads. Not tried under load | Load test of M8 with the database stopped; find the cause before a setting is changed |
| While the database is away, health answers 500 instead of 503 to a browser with a session ([M2 report](M2_COMPLETION_REPORT.md#20-findings-risk-and-debt), 4) | Low | Accepted for M2, open | Only requests with a session cookie. Docker asks without one and gets 503 | M8, before monitoring is set up in M9 |
| No `lock_timeout`: a statement can wait in PostgreSQL after the application has ended ([M2 report](M2_COMPLETION_REPORT.md#13-stop-while-a-worker-waits-for-a-lock)) | Low | Accepted for M2, open | Only while another transaction holds the lock; it is undone afterwards | Decide in M4 with the lock order, for all modules |
| A reset link that is lost at a stop still counts for RL-5c ([M2 report](M2_COMPLETION_REPORT.md#13-stop-while-a-worker-waits-for-a-lock)) | Low | Found in M2-10.1, open | One of three tries in an hour, for at most the requests that had begun | Decide in M4 together with `lock_timeout` |
| NFR-04 is PARTIAL: no screen reader was tried ([M2 report](M2_COMPLETION_REPORT.md#8-screens)) | Medium | Accepted for M2, open | All pages. Axe and keyboard are checked, which is no certificate for WCAG 2.2 AA | M8, screen reader pass |
| Firefox and Safari are NOT TESTED ([M2 report](M2_COMPLETION_REPORT.md#8-screens)) | Medium | Accepted for M2, open | All pages. Support is not claimed | M8 |
| `test-stack-failures.ps1` failed once locally while an image was built: Docker missed the digest of the Mailpit image (M3-01, 2027-01-01). The next run passed 13 of 13, and CI passed | Low | Open | The test script only. Suspected, **not proven**: three cases run at once with the same image, and the cleanup of one removes it while another exports it. Nobody has reproduced it on purpose | Own infrastructure task. Reproduce it first, for example with two cases that only build and clean up; then give each case an image of its own, or build them one after another |
