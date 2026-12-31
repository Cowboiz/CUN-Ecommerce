# Risks, Assumptions and Open Questions

## Open questions

None of these blocks the start of M1.

| ID | Question | Working assumption | Resolve before |
|---|---|---|---|
| OQ-11 | Is the wording of FR-CAT-09, FR-SEL-04 and FR-ADM-05 right? They were derived from the owner's directions | Yes | M3 |
| OQ-17 | Shop name and description are also seller-written public text. Should changing them after approval need review? | Proposed: yes for the name, no for the description | M3 |
| OQ-15 | Owner registers for the VNPay sandbox | Done by then; a local fake is used otherwise | M6 |
| OQ-12 | Real settlement policy: who handles COD cash, payout timing, cost of failed deliveries, tax | Simulation under BR-11, BR-12 and BR-17 | M7 |
| OQ-08 | Hosting provider, domain, budget | One small Linux host | M9 |
| OQ-13 | Email provider for the public site | Any SMTP service; none chosen | M9 |
| OQ-14 | How long is personal data kept? | Undefined | M9 |
| OQ-16 | Logo and licensed product photography | Text wordmark; images with a recorded licence | M3 for sample images, M9 for logo |

## Resolved questions

| ID | Question | Owner decision, 2026-12-24 |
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

| Item | Severity | Reach | Plan |
|---|---|---|---|
| minimatch 11.0.23, CVE-2026-162207 (GHSA-p9q2-3w37-w9wr), corrected in 11.0.25 | Medium | Development only: tools for code rules and types. Not in the built files or images | Next dependency maintenance; not part of M2-09. The CI gate stops at High and Critical |
| NFR-06: no endpoint for basic metrics ([M2 report](M2_COMPLETION_REPORT.md#20-findings-risk-and-debt)) | Low | Operation. Logs and health exist | The owner chooses the milestone, M8 at the latest. Reachable only from inside the network |
