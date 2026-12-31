# Requirements Traceability

Every MVP requirement in [REQUIREMENTS.md](REQUIREMENTS.md) maps to one owning module, one milestone in
[ROADMAP.md](ROADMAP.md) and a testable acceptance criterion. Implementation status is tracked only in
[TASKS.md](TASKS.md).

| Requirement | Module | Milestone | Acceptance criterion |
|---|---|---|---|
| FR-ID-01 | identity | M2 | Valid data creates a Customer; a duplicate email (case-insensitive) returns 409; the password is stored only as a hash. Backend implemented in M2-02; screen SF-14 in M2-08 |
| FR-ID-02 | identity | M2 | Login changes the session ID; after logout the old session returns 401. Backend implemented in M2-03 (`LoginTests`, `SessionTests`, `FailedLoginLimitTests`); screen SF-13 in M2-08 (`coordinator.test.ts`, `tabs.spec.ts`) |
| FR-ID-03 | identity | M2 | Changing the password requires the current one and ends the user's other sessions. Backend implemented in M2-06 (`ProfileTests`, `PasswordChangeTests`); screen SF-11 in M2-09 (`account.test.tsx`, `accounts.spec.ts`) |
| FR-ID-04 | identity | M2 | At most one default address; another user's address returns 404. Backend implemented in M2-06 (`AddressTests`); screen SF-12 in M2-09 (`account.test.tsx`, `pages.spec.ts`) |
| FR-ID-05 | identity | M2 | Same response and similar timing for known and unknown emails; a link works once, expires, and ends all sessions when used; the database holds no usable token. Backend implemented in M2-05 (`PasswordResetTests`, `PasswordResetRaceTests`, `PasswordResetPrivacyTests`); screens in M2-08 |
| FR-SEL-01 | seller | M3 | A second application is refused with 409 while one is pending or a shop exists |
| FR-SEL-02 | seller | M3 | Only Admin may decide; approval grants Seller; invalid transitions return 409; after suspension the seller's next request to any seller operation returns 403 `SHOP_SUSPENDED` |
| FR-SEL-03 | seller | M3 | Active shop returns 200; pending or suspended shop returns 404 |
| FR-SEL-04 | catalog, inventory, order | M7 | Each count equals the number of rows in the list it links to |
| FR-CAT-01 | catalog | M3 | A fourth level is refused; a category that has products or children cannot be deleted |
| FR-CAT-02 | catalog | M3 | Seller A cannot read drafts of, or edit, Seller B's products (404) |
| FR-CAT-03 | catalog | M3 | Duplicate option combinations or duplicate SKUs in one shop are refused |
| FR-CAT-04 | catalog | M3 | Only JPEG, PNG and WebP within the size limit are accepted, based on content rather than file name |
| FR-CAT-05 | catalog, inventory | M3 (availability from M4) | A product that is not visible under BR-14 returns 404 to the public, and so do its images; an out-of-stock product returns 200 and is marked unavailable |
| FR-CAT-06 | catalog | M3 | Filters combine correctly; paging is stable; an unknown sort field returns 400 |
| FR-CAT-08 | catalog | M3 | Moderation scenarios MS-01 to MS-10 pass; every row of the change classification has a test; rejection requires a reason; every pair of states is tested; each action writes the required history |
| FR-CAT-09 | catalog | M3 | A missing required attribute or a value outside the allowed list blocks submission; a non-fashion category works without code changes |
| FR-INV-01 | inventory | M4 | An adjustment that would make stock lower than reserved is refused |
| FR-INV-02 | inventory | M4 (operations), M5 (used by orders) | 50 parallel reservations against 10 units give exactly 10 successes |
| FR-INV-03 | inventory | M4 | The sum of recorded changes equals on-hand and reserved quantities |
| FR-CART-01 | cart | M4 | Adding the same variant twice increases one line instead of creating two |
| FR-CART-02 | cart | M4 | A price change or loss of stock is visible the next time the cart is loaded |
| FR-ORD-01 | order | M5 | If any item is unavailable, nothing is created and the response names the items |
| FR-ORD-02 | order | M5 | Items from 3 shops give 1 customer order and 3 seller orders whose totals add up |
| FR-ORD-03 | order | M5 | 10 parallel requests with one key create 1 order and all successful responses return the same ID |
| FR-ORD-04 | order | M5 | A price change after the cart was viewed returns 409 `PRICE_CHANGED` and creates nothing |
| FR-ORD-05 | order | M5 | Editing or archiving a product does not alter past orders |
| FR-ORD-06 | order | M5 | Cancelling twice releases stock once |
| FR-ORD-07 | order | M5 | Every transition not listed in the state machine returns 409 |
| FR-SHP-01 | order | M5 | The fee is copied to each seller order; later configuration changes have no effect on it |
| FR-SHP-02 | order | M5 | Shipping without a carrier and tracking code is refused |
| FR-PAY-01 | order | M5 | A COD order starts in `PENDING_CONFIRMATION` and has no payment record |
| FR-PAY-02 | payment | M6 | The amount sent to VNPay equals the order total × 100 |
| FR-PAY-07 | order | M5 | Collection is refused before delivery, for VNPay orders and a second time; before it the order is shown as unpaid |
| FR-PAY-03 | payment | M6 | Invalid signature or amount changes nothing; the browser return never changes state; a repeated IPN has no further effect |
| FR-PAY-04 | payment | M6 | After expiry the order is cancelled and stock released once, even if an IPN arrives simultaneously |
| FR-PAY-05 | payment | M6 | A late or duplicate successful payment creates exactly one refund record |
| FR-SET-01 | order | M5 | Changing the rate does not alter existing orders |
| FR-SET-02 | settlement | M7 | The report matches a hand-calculated fixture mixing COD and VNPay orders; delivered COD orders without collection are listed as exceptions, not as settled |
| FR-ADM-01 | identity | M7 | A locked user is refused on their next request |
| FR-ADM-02 | catalog | M3 (cart check in M4, checkout in M5) | A suspended product disappears at once and cannot be bought, even if already in a cart; reinstating follows BR-20 (MS-01 to MS-03) |
| FR-ADM-03 | order, payment | M7 | A refund can be completed once and records who completed it |
| FR-ADM-04 | order | M7 | Only Admin; the change is audited; it applies to new orders only |
| FR-ADM-05 | audit | M7 (recording from M2) | Each action listed in SECURITY section 5 creates one entry with actor, target and time; entries cannot be edited through the application. Recording implemented in M2-04 (`AuditTests`), the first real actions in M2-05 (`PasswordResetTests`, `FirstAdminCommandTests`) |

Non-functional requirements: NFR-01 M5–M6; NFR-02 M8; NFR-03 every milestone; NFR-04 and NFR-05 every
UI milestone and M8; NFR-06 M1 and M8; NFR-07 M9; NFR-08 M1; NFR-09 every milestone.
For M2, NFR-03 and NFR-06 are checked together in [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md).

State at the end of M2 ([report](M2_COMPLETION_REPORT.md#17-traceability)):

| ID | State | Shown | Missing |
|---|---|---|---|
| NFR-04 | **PARTIAL** | `pages.spec.ts`: axe and keyboard on every login and account page. No certificate for WCAG 2.2 AA | Screen reader: M8 |
| NFR-05 | PASS in Edge and Chrome | `pages.spec.ts`: 1280 down to 320 px | Firefox and Safari **NOT TESTED**: M8 |
| NFR-06 | **PARTIAL** | Structured logs, request ID and health (`JsonLogTests`, `RequestIdTests`, `test-stack.ps1`) | Basic metrics: own task before the load test of M8 |
