# M3 Decisions: Complete File

Status: **E1 to E17 Accepted** by the owner on 2027-01-01, E17 for the scope only. Accepted means approved, not built. Implemented so far: E4 and E5, verified in the scope of M3-01 only ([results](M3_PLAN.md#results-of-m3-01)). The design itself is in [M3_PLAN.md](M3_PLAN.md); this file keeps what was decided, what it replaced and why. Test IDs: [section 15](M3_PLAN.md#15-tests).

## What changes something that is accepted

| # | Accepted rule | Becomes |
|---|---|---|
| E4 | New SELLER role visible at the next request; session ID changed then; session with four values | Rights only from a new login; fifth value |
| E5 | Module table: `catalog` → `seller`, `audit` | One more arrow, to `identity` |
| E6 | Audit entry "with reason" | Reason only in the history |
| E7 | `version` of a product does not count changes of variants | It does |
| E8 | An option can be removed with a review | Not after the first approval |
| E9 | WebP accepted by content | Only through the page, converted |
| E12 | Any admin can decide | Not about the own shop |
| E13 | ARCHIVED is final for the listing | Final for content and decisions too |
| E14 | Home page with one editorial image | Without it for now |

The others fill open questions or details. The owning documents were changed with the approval.

## How it was decided

| Step | Result |
|---|---|
| M3-00, 2027-01-01 | First design. Withdrawn from it: rights by comparing times (E4), a fixed number of options (E8), "nothing accepted changes" |
| M3-00.1, 2027-01-01 | Clarified. Conditional go |
| Final design approval, 2027-01-01 | All accepted, with the conditions below |
| M3-00.2, 2027-01-01 | Corrections after the independent review, no new decision: the account of the owner is locked in its final mode (E5); the database does **not** prevent a grant in an old session, the application does (E4); attributes are saved in parts, quotas count after an exclusive lock (E15) |
| Final review, 2027-01-01 | Merged as `36bb495`. Accepted in it: at most 50 values of an attribute in one request (L25), `sellerGrant` = `none` in every new session of a customer, 409 `LAST_VALUE` |
| Review of M3-01, 2027-01-01 | Conditional go. Approved: V9 and the grant; `none`, also no right for sessions of M2; a password change keeps the old grant; the note in the transaction that `grantSeller` needs; lock modes and order of IDs; 64 KiB for all JSON; the changed tests of M2. [Conditions for later tasks](M3_PLAN.md#left-for-later-tasks) |
| Merge of M3-01, 2027-01-02 | Approved, merged as `7878edc`, finding P3-A closed. [Six limits accepted](M3_PLAN.md#accepted-limits-of-m3-01) |
| M3-02, 2027-01-02 | Rules for the slug of a shop, and S2 to S5 ([details](#details-of-m3-02)) |

| # | Chosen by the owner | Not chosen |
|---|---|---|
| E4 | ID of the grant in the session | Log everybody out with `security_version + 1` |
| E8 | Options can be added, not removed | Everything fixed after the approval |
| E9 | The browser converts WebP | A library for WebP as a new dependency |
| E12 | No approval of the own shop, also with a single admin | An exception for a single admin |

## Conditions of the approval

| # | Condition | Where |
|---|---|---|
| E4 | Adds to `security_version`; old sessions stay valid without SELLER; consistent login; no ID in answers or logs; no fallback; remaining risk is written down | [C1 to C11](M3_PLAN.md#conditions-of-the-approval-e4) |
| E5 | Only the public API; locks, deadlocks and races on real PostgreSQL in the task | [Public API](M3_PLAN.md#public-api-of-identity-e5), SE-04, MO-01 |
| E6 | The seller reads the reason, never who the admin was; limit of length; rights to read, write and change; same transaction | [Reasons and history](M3_PLAN.md#reasons-and-history-e6) |
| E7 | No way around `version`, also for a price; stock in M4 is no material change | [Section 9](M3_PLAN.md#9-product-moderation-and-changes), PR-03 |
| E8 | ID, SKU and price stay; adding is material; no ID used twice; M4 and M5 handle stock and cart; orders keep copies | [Section 9](M3_PLAN.md#9-product-moderation-and-changes), [roadmap](ROADMAP.md#m4--inventory-and-cart) |
| E9 | 5 MiB and 16 megapixels, in the backend; memory measured; Firefox and Safari not called supported | [Section 11](M3_PLAN.md#11-images), IM-01 to IM-05 |
| E10, E11 | Measure `LIKE`; BR-14 always holds; real SQL proves the column | PU-01 to PU-03, PR-06 |
| E12 | Application, name, review and reinstating are refused; suspending is allowed. Orders, refunds and settings stay open as OQ-19 | [Own shop](M3_PLAN.md#own-shop-e12) |
| E13 | No edit, approval or way back. An admin may still suspend; the listing stays ARCHIVED | PR-07 |
| E15 | Numbers accepted; 500 products of a shop, archived ones included, for the MVP and configurable; quotas hold with parallel requests; 64 KiB stays the limit of JSON | [Section 14](M3_PLAN.md#14-limits), [quotas](M3_PLAN.md#quotas-with-parallel-requests), LI-01 to LI-04 |
| E16 | Each task needs its own brief | [Section 16](M3_PLAN.md#16-tasks) |
| E17 | Each screen is approved before its task | [M3_SCREENS.md](design/M3_SCREENS.md) |

## E1 Wording of three requirements (OQ-11)

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No |
| Decision | FR-CAT-09, FR-SEL-04 and FR-ADM-05 keep their present text. FR-SEL-04 and FR-ADM-05 stay in M7 |
| Related | OQ-11; [REQUIREMENTS.md](REQUIREMENTS.md#4-functional-requirements); [text](M3_PLAN.md#3-oq-11-wording) |
| Old design | The same text, marked as derived and not confirmed |
| New design | The same text, confirmed |
| Why | Text, screens, API and criteria fit each other after one correction in the screen list of M7 |
| Alternatives | New wording; moving the two to M3 |
| Trade-off | None. M3 shows no dashboard and no audit search |
| Security | None |
| Effect on M4–M9 | M7 builds both. M3 only writes the audit entries that FR-ADM-05 will search |
| Accepted when, tests | The text in all documents is equal. CA-02 for FR-CAT-09 |

## E2 Change of shop name and description (OQ-17)

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No, the question was open |
| Decision | A new name waits for a review, the old one stays public. The description changes at once. The address never changes after the first approval |
| Related | OQ-17, BR-21, FR-SEL-01, FR-SEL-03; [section 5](M3_PLAN.md#5-change-of-the-shop-name-oq-17) |
| Old design | One name; review of a change undefined |
| New design | `proposed_name`, its state and reason, `review_revision` |
| Why | The name is what people trust. A shop could otherwise take the name of a known brand after the approval |
| Alternatives | No review; review of both; new application for each name |
| Trade-off | Bad text in a description is public until an admin suspends the shop. The address can show an old name |
| Security | An admin approves exactly the name they saw (revision). Two admins: one wins |
| Effect on M4–M9 | M5 copies the name into the order. M7 shows the waiting names in the admin overview |
| Accepted when, tests | Old name public until the approval, old revision 409, address unchanged. SH-04, SH-06 |

## E3 Attributes of categories (ADR-0013)

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No, the ADR was Proposed until now |
| Decision | Descriptive values in `product.attributes` (JSONB), checked by the backend; controlled values in their own table; codes never change; no inheritance between categories |
| Related | ADR-0013, FR-CAT-09, BR-13; [section 7](M3_PLAN.md#7-category-attributes-adr-0013) |
| Old design | `allowed_values` in one JSON column of the attribute |
| New design | Table `category_attribute_value` with code, label, retired |
| Why | A value can be retired and named by a foreign key. No search through all products to see whether it is used |
| Alternatives | Columns; EAV; a table for each category; JSON without checks |
| Trade-off | PostgreSQL does not check the JSON. Attributes used in several categories are defined several times |
| Security | Unknown keys and types are refused. Labels are escaped like all text |
| Effect on M4–M9 | M4 and M5 use variants, not attributes. Filtering by attribute stays after the MVP |
| Accepted when, tests | A new category such as books needs only rows. CA-02, PR-04 |

## E4 Seller rights only from a new login

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Implemented, and verified in the scope of M3-01 only. Shops and browser: [open](M3_PLAN.md#left-for-later-tasks) |
| Changes something accepted | **Yes**: M2_PLAN "New SELLER role", rule V6, "four plain values"; acceptance text of M3 in the ROADMAP |
| Decision | A session has SELLER only if it stores the ID of the present grant. Only a login after the approval can store it |
| Related | FR-SEL-02, ADR-0006; [section 6](M3_PLAN.md#6-seller-rights-and-sessions) |
| Old design | Role visible at the next request; M3 changes the session ID then |
| New design | `user_role.grant_id` (V9) and a fifth session value `sellerGrant` |
| Why | With a changed ID, whoever asks first becomes the seller. The comparison of times from M3-00 has no proven order |
| Alternatives | Change the ID; end all sessions; compare times; range of versions ([table](M3_PLAN.md#options)) |
| Trade-off | The owner enters the password once on each device. One more value in the session |
| Security | A learned customer session never becomes a seller session. A session stolen after the seller login stays a risk |
| Effect on M4–M9 | M7: removing a role must lock the account and raise the version. M9: no dependence on exact clocks. Rights of ADMIN are not changed |
| Accepted when, tests | All 19 cases and conditions C1 to C11 of section 6. SE-01 to SE-11 |

## E5 `catalog` may call `identity`

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Implemented, and verified in the scope of M3-01 only. Shops and browser: [open](M3_PLAN.md#left-for-later-tasks) |
| Changes something accepted | **Yes**: module table in ARCHITECTURE, read by the build |
| Decision | One new arrow, only to the public `IdentityApi` |
| Related | ADR-0002, ADR-0007, M2_PLAN "Requests that are already running"; [section 6](M3_PLAN.md#public-api-of-identity-e5) |
| Old design | `catalog` → `seller`, `audit` |
| New design | `catalog` → `identity`, `seller`, `audit` |
| Why | Decisions about products must check the admin again in their transaction. Only `identity` knows the account |
| Alternatives | Through `SellerApi`: the module for shops would answer questions about admins. Check only at the start of the request: breaks the rule of M2 |
| Trade-off | One more dependency |
| Security | A decision of an admin whose rights just ended is refused. Repositories stay hidden |
| Effect on M4–M9 | `order` has this arrow already. M7 can use the same check |
| Accepted when, tests | Graph without cycle, 19 arrows. MO-01, SE-04, SE-11 |

## E6 Text of a reason

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**, wording: SECURITY section 5 says audit entries "with reason" |
| Decision | The reason is stored in `shop_history` and `product_history`. The audit log has IDs, fixed names and the revision |
| Related | FR-ADM-05, OQ-14; [section 13](M3_PLAN.md#13-api) |
| Old design | Reason in the audit entry |
| New design | Reason once, in the history, which seller and admin read |
| Why | The audit log allows no free text, and nothing in it can be removed |
| Alternatives | Text in both; text only in the audit log |
| Trade-off | A search in M7 must join two sources |
| Security | A name or telephone number in a reason does not enter the audit log. Limits and permission as for other seller text |
| Effect on M4–M9 | M7 joins history and audit by the ID. M9 can set a time for keeping reasons |
| Accepted when, tests | No reason in audit or logs. AU-01 |

## E7 Old copies are refused by `version`

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**: PRODUCT_MODERATION section 3 does not count changes of variants; API_CONTRACT names both ways |
| Decision | `version` in the body. Every write of product, option, variant or image raises the one of the product |
| Related | BR-21, FR-CAT-02; [section 13](M3_PLAN.md#13-api) |
| Old design | `ETag` or `version`; own version for each variant |
| New design | One `version` for the whole product, no `ETag` |
| Why | An editor with old prices could overwrite new ones |
| Alternatives | `ETag` and `If-Match`; version for each variant; last one wins |
| Trade-off | More conflicts for one person with two tabs |
| Security | None directly. Approval still uses `content_revision`, so a new price does not disturb it |
| Effect on M4–M9 | M4: stock has its own rows and does not raise this version. Addresses of M2 stay without one |
| Accepted when, tests | Two tabs, price and content at once: nothing is lost, one gets 409. PR-03 |

## E8 Options after the first approval

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**: PRODUCT_MODERATION section 2 allows removing an option with a review |
| Decision | Add and rename with review. No removal. A variant keeps its values, except for a new option. Variants are switched off |
| Related | ADR-0012, FR-CAT-03, BR-15; [section 9](M3_PLAN.md#9-product-moderation-and-changes) |
| Old design | Add, rename, remove: all material |
| New design | As before, without removal; rules for existing variants |
| Why | Later stock, carts and orders refer to the variant ID. It must keep its meaning |
| Alternatives | Everything fixed (M3-00); everything allowed; new ID for each change |
| Trade-off | Wrong options after the approval need a new product with a new address |
| Security | An approved variant cannot silently become another article: change of text is reviewed |
| Effect on M4–M9 | M4: stock must be corrected after a new option, and the cart must decide about confirmation. M5: orders copy the text |
| Accepted when, tests | Every row of the table in section 9. PR-01, PR-05 |

## E9 Image formats

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**: criterion of FR-CAT-04 accepts WebP |
| Decision | Server takes JPEG and PNG, stores new JPEG. The browser converts WebP |
| Related | FR-CAT-04, FR-CAT-05, ADR-0009; [section 11](M3_PLAN.md#11-images) |
| Old design | JPEG, PNG and WebP at the server |
| New design | JPEG and PNG at the server; WebP only through the page |
| Why | Java cannot read WebP, and a library was not wanted |
| Alternatives | Library for WebP; storing files as they come; no WebP at all |
| Trade-off | Two conversions; transparency becomes white; other clients must convert themselves |
| Security | One less parser for hostile files. Nothing from outside is stored unchanged |
| Effect on M4–M9 | M8 measures size and time of pictures. M9: volume in the backup |
| Accepted when, tests | [New text of the criterion](M3_PLAN.md#what-the-api-answers). IM-01 to IM-05 |

## E10 Search without an extension first

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No |
| Decision | `LIKE` on `search_name` without accents. `pg_trgm` only as a later decision after a measurement |
| Related | FR-CAT-06, NFR-02, ADR-0005; [section 12](M3_PLAN.md#12-public-catalog-and-search) |
| Old design | Trigram index, to be validated in M3 |
| New design | Measurement first |
| Why | `cun_migration` may not create extensions, and the size may not need one |
| Alternatives | `pg_trgm` now; full-text search; Elasticsearch |
| Trade-off | No tolerance for typing errors |
| Security | No wider rights. Parameters and escaped wildcards |
| Effect on M4–M9 | M8 repeats the measurement with more data |
| Accepted when, tests | Under 100 ms with 10,000 products, plans recorded. PU-02, PU-03 |

## E11 Column `visible`

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No: same rule BR-14, another form |
| Decision | PostgreSQL calculates the four conditions. `published_at`, lowest and highest price are stored too |
| Related | BR-02, BR-14, FR-CAT-05; [section 8](M3_PLAN.md#the-column-visible) |
| Old design | One predicate in the code of `catalog` |
| New design | Stored calculated column, read through one class |
| Why | It cannot be written or forgotten, and small indexes can use it |
| Alternatives | Predicate in each query; a view |
| Trade-off | One more column; the expression can only change by migration |
| Security | Hidden products and pictures use the same value everywhere |
| Effect on M4–M9 | M4 and M5 ask `CatalogApi`, which uses it for cart and checkout |
| Accepted when, tests | All 16 combinations on every public read. PU-01, PR-06 |

## E12 Admin and own shop

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**, one more condition for accepted transitions |
| Decision | 409 `OWN_SHOP` for approving, rejecting and reinstating the own shop, its name and its products |
| Related | FR-SEL-02, FR-ADM-02, BR-21; [section 4](M3_PLAN.md#own-shop-e12) |
| Old design | Not mentioned |
| New design | Refused by the server |
| Why | Nobody should approve themselves |
| Alternatives | Allow with an audit entry; forbid admins to have a shop |
| Trade-off | With one admin, that person cannot run a shop |
| Security | Separates the two duties. Two people who agree are not stopped |
| Effect on M4–M9 | M4 to M7: refunds, order actions and settings are open (OQ-19). M9: gate for a second admin |
| Accepted when, tests | Every covered decision refused, also with a single admin; suspending still allowed. SH-02 |

## E13 Archived products

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**, one more condition: archived products could be edited, submitted and approved |
| Decision | ARCHIVED is final: no edit, submission, approval, rejection or reinstatement; not in the queue. Only suspending stays possible |
| Related | ADR-0012; [section 2](M3_PLAN.md#2-contradictions-and-gaps-found), X11 |
| Old design | Archive is final for the listing only |
| New design | Final for the content too |
| Why | Work on something that can never be sold again is useless and confusing |
| Alternatives | Allow to bring it back; leave it undefined |
| Trade-off | A mistake cannot be undone; the dialog must say so |
| Security | Less to review. The history stays |
| Effect on M4–M9 | M5 and M7 still find the product for old orders. Stock of it in M4 to be written off |
| Accepted when, tests | 409 `PRODUCT_ARCHIVED`; not in the queue. PR-07 |

## E14 Home page without the large picture

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | **Yes**: SCREEN_INVENTORY names one editorial image |
| Decision | Categories and newest products only, until a picture with a licence exists |
| Related | OQ-16, R-16; [SF-01](design/M3_SCREENS.md#sf-01-home-) |
| Old design | One editorial image, categories, newest products |
| New design | The same without the image |
| Why | No licensed picture exists, and a public portfolio needs a record |
| Alternatives | Free stock picture with recorded licence; generated picture |
| Trade-off | A plainer first page |
| Security | None |
| Effect on M4–M9 | Can be added at any time, at the latest in M9 with the logo |
| Accepted when, tests | Page is complete without a picture. UI-01 |

## E15 Limits

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No |
| Decision | Numbers of [section 14](M3_PLAN.md#14-limits), configurable |
| Related | NFR-02, SECURITY section 4 |
| Old design | Mostly undefined |
| New design | One table |
| Why | Without limits, one shop could fill table, memory or disk |
| Alternatives | No limits; higher ones |
| Trade-off | Large shops may need more: then a number changes, no code |
| Security | Against overload on purpose and by mistake |
| Effect on M4–M9 | M8 measures and corrects them. M9 sizes the disk by them |
| Accepted when, tests | Each limit has a test on and above it, in the task of its row. LI-01 |

## E16 Tasks M3-01 to M3-16

| | |
|---|---|
| State | **Accepted** (owner, 2027-01-01). Not implemented |
| Changes something accepted | No |
| Decision | 16 pull requests in three slices |
| Related | ROADMAP M3; [section 16](M3_PLAN.md#16-tasks) |
| Old design | Three slices without tasks |
| New design | Order, dependencies, evidence for each |
| Why | Each one can be reviewed and undone alone |
| Alternatives | Fewer large ones; backend first, then all screens |
| Trade-off | More reviews |
| Security | The session part comes first and alone |
| Effect on M4–M9 | M4 begins after M3-16 |
| Accepted when, tests | Each task needs its own start by the owner |

## E17 13 screens

| | |
|---|---|
| State | **Accepted** for the scope; details open (owner, 2027-01-01). Not implemented |
| Changes something accepted | No |
| Decision | Designs in [M3_SCREENS.md](design/M3_SCREENS.md) |
| Related | NFR-04, NFR-05, UI_UX_GUIDELINES |
| Old design | List of screens only |
| New design | Drawing, states and rules for each |
| Why | A screen may not be built before its design is validated |
| Alternatives | Design each slice later; a component library |
| Trade-off | Some details only show when built |
| Security | No page decides about rights. Pages of hidden things look like unknown ones |
| Effect on M4–M9 | M4 adds cart and stock, M5 orders, M7 the dashboards in the same frames |
| Accepted when, tests | UI-01, UI-02 for each screen. The owner approves each slice |

## Details of M3-02

| # | Question | Decision | State |
|---|---|---|---|
| S1 | How is the slug of a shop made, and what if it is taken? | The plain slug if it is free, otherwise a random ending. It stays from the first application on ([rules](M3_PLAN.md#slug-of-a-shop)) | **Accepted** (owner, 2027-01-02) |
| S2 | What happens to `decision_reason` when a rejected shop applies again? | It is cleared. The history keeps it | **Accepted** (owner, 2027-01-02) |
| S3 | Which action does another application get in the history? | `APPLIED`, as the first one; `from_status` shows the difference | **Accepted** (owner, 2027-01-02) |
| S4 | May the application change the slug in the table? | No. Narrower than the accepted design, which named only ID, owner and creation; it follows from S1 | **Accepted** (owner, 2027-01-02) |
| S5 | Which form does a missing value have in `OwnShop`? | The field is missing, never `null` | **Accepted** (owner, 2027-01-02) |

**Not chosen for S1:** numbers such as `-2` show how many shops have the name, and parallel applications compete for the same number. An ending for everybody makes every link longer. A new slug after a rejection would give a name back, but the owner prefers one rule without exception.
**Not chosen for S2:** keeping the reason would let the seller read it while the application waits, but a waiting shop with a reason for a rejection is misleading, and no constraint could check it.
**Not chosen for S3:** `REAPPLIED` would say the same thing in two columns.
