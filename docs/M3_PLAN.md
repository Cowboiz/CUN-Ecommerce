# M3 Plan: Sellers and Catalog

Status: design **Accepted** by the owner on 2027-01-01 (E1 to E17, [section 1](#1-decisions-for-the-owner)), corrected after the independent review (M3-00.2). Still open: the detailed design of each screen. Accepted means approved, not built. **[Section 6](#what-exists-since-m3-01) and the limit L23 are built and [tested](#results-of-m3-01) without a shop (M3-01). The application for a shop is built and [tested](#results-of-m3-02) (M3-02, in review).** All other SQL below has not run.
Screens: [design/M3_SCREENS.md](design/M3_SCREENS.md).

| State | What |
|---|---|
| **Accepted** earlier, not repeated here | [ADR-0012](adr/0012-product-moderation.md) and [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md), business rules BR-01 to BR-22, module style, conventions of [DATABASE_DESIGN.md](DATABASE_DESIGN.md#1-conventions) and [API_CONTRACT.md](API_CONTRACT.md#1-standards), the three slices of the [roadmap](ROADMAP.md#m3--sellers-and-catalog) |
| **Implemented** in M2 and used here | Session with version check, CSRF token in the session, one rule for each endpoint, `AuditApi`, session coordinator, narrow database rights |
| **Accepted** with this plan | E1 to E17, ADR-0013, OQ-11, OQ-17 |
| **Proposed** | The details of [M3_SCREENS.md](design/M3_SCREENS.md), and OQ-19 |

The documents that own a rule were changed with this approval and name what was replaced. This file holds the details until a task builds them; then the owning document describes what exists.

## 1. Decisions for the owner

Complete file of each decision, with old and new design, alternatives, security, later milestones and tests: **[M3_DECISIONS.md](M3_DECISIONS.md)**.

Accepted by the owner on 2027-01-01. "Conditions" are in the section named.

| # | Decision | Accepted | Replaces an older accepted rule? | Needed for |
|---|---|---|---|---|
| E1 | OQ-11: wording of three requirements unchanged ([section 3](#3-oq-11-wording)) | Yes | No | M3-02 |
| E2 | OQ-17: a new shop name is reviewed, the old one stays public; the description changes at once ([section 5](#5-change-of-the-shop-name-oq-17)) | Yes | No | M3-02 |
| E3 | ADR-0013: attributes as JSONB, controlled values in their own table ([section 7](#7-category-attributes-adr-0013)) | Yes | No | M3-07 |
| E4 | Seller rights only from a new login that stores the ID of the grant; nobody is logged out by the approval ([section 6](#6-seller-rights-and-sessions)) | Yes, [conditions](#conditions-of-the-approval-e4) | **Yes** | M3-01 |
| E5 | `catalog` may call the public API of `identity` ([section 6](#public-api-of-identity-e5)) | Yes | **Yes** | M3-01 |
| E6 | The text of a reason is in the history of shop and product, not in the audit log ([rules](#reasons-and-history-e6)) | Yes | **Yes**, wording | M3-02 |
| E7 | One `version` for product, options, variants and images, sent in the body ([section 9](#9-product-moderation-and-changes)) | Yes | **Yes** | M3-04 |
| E8 | After the first approval options can be added and renamed with a review, never removed; variants are switched off ([section 9](#9-product-moderation-and-changes)) | Yes | **Yes** | M3-09 |
| E9 | The server takes JPEG and PNG and stores JPEG; the browser converts WebP ([section 11](#11-images)) | Yes, with 5 MiB and 16 megapixels | **Yes**, FR-CAT-04 | M3-11 |
| E10 | `LIKE` first, `pg_trgm` only after a measurement ([section 12](#12-public-catalog-and-search)) | Yes | No | M3-14 |
| E11 | `visible` is calculated by PostgreSQL | Yes | No, another form of BR-14 | M3-09 |
| E12 | An admin does not approve their own shop ([scope](#own-shop-e12)) | Yes, also with a single admin | **Yes**, one more condition | M3-03 |
| E13 | Archived products: no edit, approval or way back | Yes | **Yes**, one more condition | M3-10 |
| E14 | Home page without the editorial image (OQ-16) | Yes | **Yes**, screen list | M3-15 |
| E15 | Limits on numbers and sizes ([section 14](#14-limits)) | Yes, with the numbers. 500 products can be configured | No | Task of each row |
| E16 | Tasks M3-01 to M3-16 ([section 16](#16-tasks)) | Yes. Each one starts only with its own brief | No | M3-01 |
| E17 | 13 screens ([M3_SCREENS.md](design/M3_SCREENS.md)) | **Scope only.** The details of a screen are approved before the task that builds it | No | M3-05, 06, 08, 12, 13, 15 |

## 2. Contradictions and gaps found

Compared: requirements, architecture, database, API, moderation, security, tests, screens, journeys, ADRs and the code of `e40d954`.

| # | Contradiction or gap | Where | Solution |
|---|---|---|---|
| X1 | M2 says that a new SELLER role is visible at the next request (V6) and that M3 changes the session ID. A changed ID alone hands the new session to **whoever asks first**, so the aim, "a learned ID must not become a seller session", is not reached | [M2_PLAN.md](M2_PLAN.md#new-seller-role-requirement-for-m3) | E4 |
| X2 | Admin decisions must lock and check the account through `identity`, but `catalog` may not call it | M2_PLAN "Requests that are already running", ARCHITECTURE section 3 | E5 |
| X3 | The lock order does not contain the account and the category | DATABASE_DESIGN section 5 | [Section 10](#10-transactions-and-locks) |
| X4 | Audit entries "with reason", but also "never text from a request" | SECURITY section 5, DATABASE_DESIGN `audit_log` | E6 |
| X5 | `shop` keeps only the last reason; the review screen shows "earlier decisions" | DATABASE_DESIGN, USER_JOURNEYS section 5 | Table `shop_history` |
| X6 | `ETag` and `If-Match` "as for products in M3" in one place, `version` and `contentRevision` in the body in another | API_CONTRACT section 2 (M2) and section 3 | E7 |
| X7 | `product_variant` has its own `version`; a price changed there does not change `product.version`. An editor with old prices could then overwrite new ones | DATABASE_DESIGN, PRODUCT_MODERATION section 3 | E7: every write of a seller locks the product and adds 1 to its version. No version on the variant |
| X8 | Controlled values have a copied `label`, but only admins may edit vocabulary labels. Nobody says whether the copy changes | DATABASE_DESIGN, PRODUCT_MODERATION section 2 | The product stores the code only; the label is read from the vocabulary |
| X9 | "A value in use can be retired but not deleted": with values in one JSON column, "in use" means a search through all products | DATABASE_DESIGN `allowed_values` | Own table; never delete, only retire |
| X10 | Whether child categories inherit attributes, and at which level a product may be, is nowhere defined | REQUIREMENTS, DATABASE_DESIGN | No inheritance; any level |
| X11 | What an ARCHIVED product still allows is not defined. Editing and approving would be possible | PRODUCT_MODERATION section 4 | E13 |
| X12 | "Remove an option" is allowed as a material change, but existing variants then point to nothing and could become equal | PRODUCT_MODERATION section 2 | E8 |
| X13 | "Delete only cart lines and addresses", but images can be removed and drafts rebuilt | DATABASE_DESIGN section 1 | Exception: rows of images, and options and variants before the first approval |
| X14 | WebP is accepted, and uploads are decoded and encoded again. Java cannot read WebP without a new library | REQUIREMENTS_TRACEABILITY FR-CAT-04, SECURITY section 3 | E9 |
| X15 | nginx limits JSON bodies by exact address. M3 adds about 25 of them; a forgotten one gets 1 MiB and an answer in a wrong format. **Solved in M3-01** | API_CONTRACT "Request body", `nginx.conf` | 64 KiB for all of `/api`; only the upload gets its own rule |
| X16 | The client gives up after 10 seconds and holds a lock for all tabs during a change. A large upload on a slow line would fail and block the logout | ARCHITECTURE section 6 | Shrink before sending; own time limit; see [section 11](#11-images) |
| X17 | "Apply for a shop" is for customers only in SECURITY, for any login in API_CONTRACT | SECURITY section 2, API_CONTRACT M3 | Role CUSTOMER, which every account gets at registration |
| X18 | Missing endpoints: detail of a shop for the admin, decisions about a name. `POST .../variants` duplicates the `PUT` of the product | API_CONTRACT M3 | [Section 13](#13-api) |
| X19 | "Next request to **any** seller operation returns 403", but the suspended owner must read the reason | REQUIREMENTS_TRACEABILITY FR-SEL-02, API_CONTRACT | `GET /seller/shop` is the one exception |
| X20 | SC-01 names only rejected products; FR-SEL-04 also those in review | SCREEN_INVENTORY | Correct the screen list in M7. No effect on M3 |
| X21 | The home page is planned for M3 with an editorial image, but no licensed one exists | SCREEN_INVENTORY SF-01, OQ-16 | E14 |
| X22 | `created_at` orders the catalog, but it is the time of the draft. A product approved after a month would never be "new" | DATABASE_DESIGN section 4 | `published_at` |
| X23 | `AuditEvent` allows only IDs and fixed names; a test refuses a revision number | `AuditEvent.java`, `AuditEventTests` | Allow whole numbers for revisions |

ADR-0012 and its transitions stay. Three rules of [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md) changed: an option cannot be removed after the first approval (E8), `version` also counts changes of variants (E7), and archived products and the own shop of an admin are refused (E12, E13). M3-00 said that nothing accepted there changes; that was wrong.

## 3. OQ-11: wording

Final text, **identical** to [REQUIREMENTS.md](REQUIREMENTS.md#4-functional-requirements):

| ID | Text | Milestone | Fits screens, API and criterion? |
|---|---|---|---|
| FR-CAT-09 | An admin can define attributes for a category (such as material) and controlled values for variants (such as standard sizes); sellers use them in their products | **M3** | Yes: AD-04, SC-04, SF-04. Filtering by attribute is not part of it |
| FR-SEL-04 | A seller sees a dashboard of work to do: orders to confirm and ship, low stock, products rejected or in review | **M7** | Yes, after X20 |
| FR-ADM-05 | An admin can search an audit trail of sensitive actions | **M7** | Yes. M3 only adds entries |

Accepting the two texts of M7 now does **not** allow building them in M3.

## 4. Shop lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING: customer applies
    PENDING --> ACTIVE: admin approves
    PENDING --> REJECTED: admin rejects, reason
    REJECTED --> PENDING: customer applies again
    ACTIVE --> SUSPENDED: admin suspends, reason
    SUSPENDED --> ACTIVE: admin reinstates, reason
```

Every other transition is 409 `INVALID_TRANSITION`. One account has at most one shop: unique owner in the database.

| Transition | Who | Conditions, checked in the transaction | Role and session | Entries |
|---|---|---|---|---|
| Apply | CUSTOMER | Account active and version unchanged; no shop, or REJECTED. Otherwise 409 `SHOP_EXISTS` | None | History |
| Approve | ADMIN | `reviewRevision` is the present one, else 409 `REVISION_CONFLICT`; owner active, else 409 `OWNER_LOCKED`; not the own shop (E12) | **SELLER granted.** New grant ID, `security_version` unchanged. Open sessions stay customer sessions (E4) | History; audit `SHOP_APPROVED` and `ROLE_GRANTED` |
| Reject | ADMIN | `reviewRevision` as above; not the own shop; a reason | None | History; audit `SHOP_REJECTED` |
| Suspend | ADMIN | ACTIVE, reason. Also the own shop, see below. No revision: it must work on what is public now | Role stays. Access ends with the **state of the shop**, at the next request of every device | History; audit `SHOP_SUSPENDED`; `shop_active = false` on all products |
| Reinstate | ADMIN | SUSPENDED, reason; not the own shop | None: the old seller sessions work again | History; audit `SHOP_REINSTATED`; `shop_active = true` |

- **One transaction each.** Status, role, products, history and audit commit together or not at all. The database starts nothing that could be half done after a restart.
- **`review_revision`** counts what an admin has to look at: +1 for each application and each proposed name. Without it, an admin could approve an application that was rejected by somebody else and sent again with another text.
- **Two admins at once:** each decision is one conditional `UPDATE`; the second finds no row and gets 409. Two approvals meet at the account of the owner, other decisions at the shop, and neither holds what the other still needs ([locks](#account-locks-and-modes)).
- **The role stays after a suspension.** Taking it away would change the version, log the person out as a buyer too, and need a new right on `user_role`.
- **No email** is sent (section 9 of the requirements). The owner sees the result on SF-17.

### Own shop (E12)

An admin who owns a shop cannot decide in its favour. The server compares the owner of the shop with the account of the session, inside the transaction, and answers 409 `OWN_SHOP`. This also holds when there is only one admin: that person cannot run a shop until there is a second one.

| Covered: 409 `OWN_SHOP` | Endpoints |
|---|---|
| Application of the own shop | `/admin/shops/{id}/approve`, `/reject` |
| New name of the own shop | `/admin/shops/{id}/name-review/approve`, `/reject` |
| Review of an own product | `/admin/products/{id}/approve`, `/reject` |
| Reinstating the own shop or an own product | `/admin/shops/{id}/reinstate`, `/admin/products/{id}/reinstate` |

**Allowed (owner, 2027-01-01):** an admin may suspend their own shop or product; that only takes away. Another admin has to reinstate it.

**Not decided:** refunds, actions on orders and admin settings of later milestones are open as OQ-19 in the [risk register](RISK_REGISTER.md#open-questions).

### Reasons and history (E6)

| | `shop_history`, `product_history` | `audit_log` |
|---|---|---|
| Holds | Action, states, revision, actor ID, **reason** | Action, target and actor IDs, revision. Never free text |
| Reason | 10 to 500 characters after trimming, plain text, CHECK in the database too | Not there, and in no technical log |
| Written by | Only the use case of the decision, in the **same transaction** as the decision and its audit entry. If one of the three fails, none remains | The same |
| Read by | Admins: everything. Seller: reasons about the own shop and products, **never who the admin was** (owner, 2027-01-01). Nobody else | Admins, from M7 |
| Changed or deleted by | Nobody through the application: `cun_app` gets SELECT and INSERT only | The same |

The columns `shop.decision_reason` and `name_review_reason` are copies of the last reason, for the page of the seller. How long reasons are kept is part of OQ-14.

```mermaid
sequenceDiagram
    actor A as Admin
    participant S as seller
    participant I as identity
    participant K as catalog
    participant P as PostgreSQL
    A->>S: POST /admin/shops/{id}/approve, reviewRevision 3
    S->>P: Begin
    S->>P: Read the owner ID of the shop, which never changes
    S->>I: Lock for a grant: is this admin still valid, is the owner active?
    I->>P: Lower ID first: admin FOR SHARE, owner FOR NO KEY UPDATE
    S->>P: Lock shop FOR NO KEY UPDATE
    S->>P: UPDATE shop where PENDING and revision is 3
    alt No row
        S-->>A: 409, nothing changed
    else One row
        S->>I: Grant SELLER to the owner
        S->>K: ShopStatusChanged, same transaction
        S->>P: History, two audit entries, commit
        S-->>A: 200
    end
```

## 5. Change of the shop name (OQ-17)

| Option | For | Against |
|---|---|---|
| No review of either | Least work | An approved shop can take the name of a known brand at once |
| **Name reviewed, description not** (E2) | Stops the largest risk; the shop stays open meanwhile | Bad text in a description is public until somebody suspends the shop |
| Both reviewed | Safest | More work for admins, for a text with little effect |

Model: the row of the shop keeps `name` (public) and one proposal: `proposed_name`, `name_review` (PENDING, REJECTED), `name_review_reason`. No table of requests, because at most one proposal is open.

```mermaid
stateDiagram-v2
    state "No proposal" as N
    [*] --> N
    N --> PENDING: seller proposes, revision + 1
    PENDING --> PENDING: seller proposes another, revision + 1
    PENDING --> N: seller goes back to the present name
    PENDING --> N: admin approves this revision, name replaced
    PENDING --> REJECTED: admin rejects this revision, reason
    REJECTED --> PENDING: seller proposes again
    REJECTED --> N: seller goes back to the present name
```

| Situation | Result |
|---|---|
| Seller proposes several times | Only the last one counts; each has its own revision. The queue cannot grow |
| Admin approves an older proposal | 409 `REVISION_CONFLICT` with the present revision; nothing changes |
| Admin rejects | Old name stays public; the seller sees reason and proposal |
| Shop is suspended with an open proposal | It stays stored, leaves the queue, and cannot be decided until the shop is active again |
| Two admins at once | One conditional `UPDATE` wins, the other gets 409 |
| Two tabs of the seller | `version`: the second gets 409 `VERSION_CONFLICT` |
| Slug and links | **Never changes after the first application** ([rules](#slug-of-a-shop)), so links keep working. It can show an old name |
| Old name | Stays in the history. Orders will keep the name at the time of the order (BR-07, M5). Products show the present approved name |
| Same name as another shop | Allowed. The admin sees shops with the same name (without accents) before deciding |
| Description | Public at once, plain text. The history records that it changed, not the old text. An admin can only suspend |

While the first application waits, nothing can be edited. After a rejection, a new application replaces name and description.

### Slug of a shop

**Accepted** (owner, 2027-01-02). Code: [Slug](../backend/src/main/java/com/cun/ecommerce/seller/internal/domain/Slug.java), `OwnShopService`.

1. From the first name: lower case, without accents, `đ` becomes `d`. Every other run of characters than `a-z` and `0-9` becomes one `-`; none at the beginning or the end.
2. At most 60 characters, the ending included.
3. If it is free, it is used as it is: `tiem-may-an`.
4. If it is taken, it gets an ending of 6 random characters from `a-z0-9`: `tiem-may-an-k7m2qx`.
5. If nothing is left of the name, such as with emoji or Chinese characters only: `shop-` and an ending.
6. The unique key decides, not a question before. `INSERT … ON CONFLICT DO NOTHING` waits for somebody who is just storing the same slug and then returns no row, without an error that would end the transaction. At most 6 attempts, then 500 and nothing is stored.
7. Nothing else goes into it: no email address, account ID or other personal data. Only the name, which is public anyway, and chance.
8. It stays from the first application on, also after a rejection with another name. A shop that waits or was rejected keeps its slug; nothing gives it back in the MVP.

Price of rule 8: somebody can hold a good slug with an application that is never approved. One account holds at most one.

## 6. Seller rights and sessions

### Threat

Somebody (T) learned the session ID of a customer **before** the admin approved the shop.

| Question | Answer |
|---|---|
| Can T send the first request after the approval? | Yes. Nothing prevents it; timing is free to choose |
| What does an automatic change of the ID do then? | T receives the new session **with** seller rights, and the owner keeps a dead one. It helps only against somebody who uses the ID later, not first |
| Does a change of the ID solve a stolen session? | **No.** It ends the use of an old ID. It proves nothing about who receives the new one |

So an open session never gains seller rights. They come only with a new login, which needs the password.

### Why not a comparison of times

The first version of this plan (M3-00) compared the time of the login with the time of the grant. **That is withdrawn: it cannot be proven.**

| Problem | Consequence |
|---|---|
| Two clocks: `loginTime` is from Java (`Instant.now()`), the grant from PostgreSQL | No defined order between them |
| Different precision: milliseconds and microseconds | Equal or reversed times need a rule that is only a guess |
| A clock can be set back | A session from before the grant can carry a later time |
| The time of the grant is taken before the commit | A session that starts between the two would gain rights at the commit, **although it existed before the shop was approved** |

### The rule: a grant has an identity (E4)

- V9 adds `user_role.grant_id`, a random `uuid` that PostgreSQL makes for each granted role.
- A login reads account, roles and grant IDs in **one** query, after the password was checked. If the account has the role SELLER there, the new session stores that ID as `sellerGrant`.
- In every request: **the session has SELLER only if the role exists now and its `grant_id` equals `sellerGrant`.** Missing, different, not readable: customer, or an error if the database fails.

| Step in PostgreSQL (READ COMMITTED) | Result |
|---|---|
| The query of the login starts **before** the approval commits | It cannot see the grant. The session stores nothing and stays a customer for its whole life |
| The query starts **after** the commit | It sees role and ID together. The password was checked in this login |
| Anything in between | Does not exist: one query sees one state |

No clock is part of this.

**Who prevents that a grant reaches an old session?** Until M3-00.2 this file said that the database does. That was wrong: `cun_app` may INSERT into `spring_session_attributes`, and Spring Session 4.2.0 adds a new value to a stored session with exactly such an `INSERT`. Only changing a value that exists is refused.

| Layer | Prevents | Does not prevent |
|---|---|---|
| **Application (the real guard)** | `sellerGrant` is written in one private method that creates a session, and it refuses a session that is not new. Only a login passes a grant that was read from the database | A program error that writes it elsewhere. Tests SE-09 and SE-10 look for it |
| Database, right | UPDATE and DELETE of an attribute that exists | INSERT of an attribute that is missing |
| Database, primary key (session, name) | A second `sellerGrant` in a session that has one. So a new session **always** stores the attribute, with the text `none` for somebody without the role | Sessions of M2, which have no such attribute. They end at most 12 hours after the login |

The value `none` needs no trigger, right, migration or dependency. It is a second line behind the application: code that can create sessions can always create a wrong one.

**Every way in which a session comes into being or is stored**

| Way | Today (M2) | Rule for the grant |
|---|---|---|
| `start`, login | Old session ended, new one created | The grant of the one query of this login, or `none` |
| `renew`, password change | Old session ended, new one created with the old login time | **Copies the value of the old session**, never one from the database. No value or `none` stays `none`, also if the shop was approved meanwhile |
| Password reset, lock, removed role | No session is created; all end by the version | Nothing |
| `loadContext`, every request | Reads; deletes the row of a useless session | Only compares. Never writes, never repairs |
| `GET /auth/me`, CSRF token | A guest has no session; with one, the token is read | Only reads |
| Spring Session at the end of a request | Stores the last access; attributes only if changed | The code changes none |
| Two requests with the same session | Each has its own copy and writes only what it changed | Nothing to write |
| Late request after the session was deleted | Attributes refer to the row by a foreign key | Cannot bring the session back |

**Password change and approval together:** both take the account of the owner `FOR NO KEY UPDATE`, so one waits. In both orders the renewed session has what the old one had: no grant. If the copied grant is no longer the present one, the session is a customer.

The password belongs to the same state: M2 reads the hash with the version before the check, and the query after it must find the **same** `security_version`, otherwise the login fails. So hash, version, roles and grant ID all describe one account state.

**What this replaced in accepted rules:** the session gets a fifth value, always present in new sessions (accepted were four), the role SELLER is no longer visible at the next request (rule V6 of M2), and "the session ID changes when a user becomes SELLER" becomes "rights only after a new login". Sessions from M2 have no such value and are customers.

### Options

| | A. Change the ID at the next request | B. `security_version + 1`, all log in again | C. Compare times | **D. Grant ID in the session (E4)** | E. Valid range of versions |
|---|---|---|---|---|---|
| T asks first | **T becomes a seller** | T gets 401 | T stays a customer, if the clocks agree | T stays a customer | T stays a customer |
| Order proven | — | Yes | **No** | **Yes** | Yes |
| Owner | Notices nothing, or loses the session | Logged out on every device | Password once for each device | As C | As C |
| Cost | Rule for old IDs | One line | One comparison | One column, one session value | Changes the check that protects password change, reset and lock |
| Against accepted rules | Misses the aim | V2 "nobody is logged out for opening a shop" | V6 | V6, four values | V4 and V6 |

B is the honest alternative if a fifth value is not wanted: simpler, but everybody is logged out as a buyer too.

### Sequences

```mermaid
sequenceDiagram
    actor T as Somebody with the old ID
    actor O as Owner
    participant B as Backend
    participant P as PostgreSQL
    Note over P: Approval commits: SELLER with grant G1
    T->>B: Seller request, old session without a grant
    B->>P: Session, account, roles
    B-->>T: 403 ACCESS_DENIED, customer rights only
    O->>B: GET /auth/me, same old session
    B-->>O: roles CUSTOMER
    O->>B: GET /seller/shop
    B-->>O: 200 ACTIVE, so the page asks for the password
    O->>B: POST /auth/login with the password
    B->>P: Check password, read account with grant G1
    B->>P: Delete the old session, insert a new one with G1
    B-->>O: 200, new cookie, no old CSRF token
    O->>B: GET /auth/me
    B-->>O: roles CUSTOMER and SELLER, new CSRF token
    T->>B: Any request with the old ID
    B-->>T: 401
```

Login and approval at the same time:

```mermaid
sequenceDiagram
    participant L as Login
    participant P as PostgreSQL
    participant A as Approval
    A->>P: Begin, lock accounts and shop
    L->>P: Check the password
    A->>P: Insert SELLER with G1, not committed
    L->>P: Read account, roles, grants
    P-->>L: CUSTOMER only
    A->>P: Commit
    L->>P: Insert session without a grant
    Note over L,P: Stays a customer. The page asks once more for the password
```

### Expected behaviour

| # | Case | Behaviour |
|---|---|---|
| 1 | Clock | Only `loginTime`, from Java, and only for the limit of 12 hours. Never for rights |
| 2 | Two equal times | Cannot matter: IDs are compared, not times |
| 3 | Login and approval together | Customer or seller, by what the one query saw. Never a change afterwards |
| 4 | Several devices | Each open session stays a customer until its own new login. Others are not logged out |
| 5 | Shop suspended, then reinstated | Role and grant stay. While suspended: 403 `SHOP_SUSPENDED` everywhere. Afterwards the seller sessions work again **without** a password, because no right was added |
| 6 | Login while suspended | Stores the grant; still 403 until the shop is active |
| 7 | Role removed, granted again (M7 at the earliest) | Removal changes `security_version`: all sessions end. The new grant has another ID, so nothing old fits, even if the version was forgotten |
| 8 | Password entered again | The normal `POST /auth/login`: completely new session, ID and CSRF token |
| 9 | Old session ID and CSRF token of this browser | The row is deleted, its values go with it (CASCADE). Old ID: 401 for a login endpoint. Old token: 403, because it is compared with the new session |
| 10 | Limit of 12 hours | Starts again, as with every login, because the password was proven. The old session is not extended. A password change copies `loginTime` **and** the grant of the old session, also if that is none, so it neither extends nor elevates |
| 11 | `GET /auth/me` | `roles` are the rights of **this session**, never the list in the database. No field contains or hints at the grant ID |
| 12 | Page | Shop ACTIVE and no SELLER in `roles`: SF-17 asks for the password. A seller address opened directly leads there too. Wrong password and limits as SF-13 |
| 13 | Two tabs | The login runs alone in the coordinator of M2; the other tabs then read `/auth/me` again and show the seller pages |
| 14 | Requests that run during the login | They finish with the rights they started with: customer. They cannot store the deleted session again |
| 15 | Late answer of the old session | 401 or a normal answer, but never a change of cookies: M2 deletes only the row |
| 16 | Write that began before the suspension | Takes the shop `FOR SHARE` in its transaction. It commits before the suspension, or it sees SUSPENDED and is refused |
| 17 | Read that began before the suspension | May finish with the state of that moment. The next one is refused |
| 18 | Upload that began before the suspension | The rights are checked again in the transaction after the picture was processed. Refused, files deleted |
| 19 | Database fails | 500. Never a guess, neither seller nor guest |

### Conditions of the approval (E4)

The grant ID **adds** to `security_version` and never replaces it: a request needs the right version first, then the grant.

| # | Condition | Where it is met | Test |
|---|---|---|---|
| C1 | A session from before V9, without a grant ID, still works and never becomes a seller | A missing value means customer; nothing is filled in later | SE-01 |
| C2 | Seller operations need all of: account active, version equal, role present, grant equal, shop ACTIVE and owned | `identity` checks the first four, `seller` the shop, in the same transaction | SE-01, SE-07, SH-05 |
| C3 | Login reads hash, role, grant and version consistently | Same version before and after the check of the password, last three in one query | SE-05 |
| C4 | Login together with a grant or a removal never gives more than was granted | One snapshot; a removal raises the version, so a session from before it is refused | SE-05, SE-06 |
| C5 | Role removed and granted again: a new grant ID | New row, new random value | SE-06 |
| C6 | New login: new session ID and CSRF token | Normal login | SE-02 |
| C7 | The grant of an open session is never changed or added | Application: one method, new sessions only. Database: no UPDATE; no second INSERT where the attribute exists | SE-07, SE-09, SE-10 |
| C8 | A late answer of the old session does not delete the new one | M2 deletes only the row of the old session and leaves cookies alone | SE-02 |
| C9 | SELLER is never shown as effective for a session that does not fulfil this | `roles` of `/auth/me` and the authorities come from one place | SE-07 |
| C10 | The grant ID is in no answer, document of the API, or technical log | Not in any DTO; `toString` of `CurrentUser` leaves it out | SE-08 |
| C11 | A database failure never ends in seller rights | Error 500, no fallback | SE-03 |

Accepted too: after suspending and reinstating a shop, a valid seller session works again, as long as neither role nor session ended in between. The 12 hours start again only when the password was really entered.

### What remains

- **T keeps customer rights** with a stolen ID until logout, 30 minutes without use, or 12 hours, as today. If T has the ID of the browser in which the owner logs in again, it ends then.
- **Accepted remaining risk (R-22): a session stolen after the seller login has seller rights** until logout, 30 minutes without use, 12 hours, or a change of the password, also after a suspension and reinstatement. Protection is that of M2: HttpOnly, Secure, SameSite, Content Security Policy, short life.
- Somebody who knows the password is not stopped.
- **Proven in M3-01** with real PostgreSQL, but with a test in the place of the shop: [results](#results-of-m3-01).

### What exists since M3-01

| Part | Place |
|---|---|
| `user_role.grant_id` | [V9](../backend/src/main/resources/db/migration/V9__identify_role_grants.sql) |
| Which roles a session has: one method for `/auth/me` and the access rules | `AccountDetails.of` |
| Grant of the login: part of the query that loads the account | `UserAccount.sellerGrant`, `LoginService.login` |
| Session with five values, written by one method that refuses an open session | `AccountSession.create` |
| `CurrentUser` as a parameter of any controller that needs a login | `common`, `CurrentUserParameter` |
| Checks and locks for other modules | [IdentityApi](../backend/src/main/java/com/cun/ecommerce/identity/IdentityApi.java), `AccountRights` |

Until M3-02 no production code called `IdentityApi`; now `seller` calls `requireCustomer`. Tests stand for the approval of a shop. **Left for M3-03:** everything with a shop (suspended, reinstated, 409 `OWN_SHOP`, `SHOP_SUSPENDED`). **Left for M3-05:** SE-02 in a real browser with two tabs.

Details that this plan did not name:

- **`grantSeller` proves its condition.** `lockForGrant` leaves a note in the transaction of Spring, which ends with it. Without that note for the same account, `grantSeller` throws. So a caller that forgets the lock fails in its first test, not in a rare race.
- **`lockForGrant` with one account for both roles throws.** The module `seller` compares first and answers 409 `OWN_SHOP`; nothing is locked.
- **Refusals are exceptions of Spring Security**, so 401 and 403 look the same as from the access rules, whichever module the controller belongs to.
- **Writing a second SELLER role fails at the primary key.** That two admins get one 200 and one 409 is decided by the state of the shop (M3-03).
- `cun_app` may still name a `grant_id` in an INSERT, because V2 granted INSERT on the table. The application never does, and no request contains one.
- **A caught refusal still ends the transaction.** An exception of `IdentityApi` marks it for rollback, so a caller cannot ignore it and commit.

### Results of M3-01

On 2027-01-01, on the machine of the owner, with PostgreSQL 18.7.

| ID | Proven | Open |
|---|---|---|
| SE-01, SE-10 | Session from before the approval, of M2 and of M3, 50 requests at once during it: always a customer, no value added. `cun_app`: UPDATE and DELETE refused; INSERT refused in a new session, **accepted** in one of M2 | — |
| SE-02 | New ID, new CSRF token, seller; the copied old session gets 401 | Two tabs in a browser: M3-05 |
| SE-03 | Table or column cannot be read: 500, never a guess | — |
| SE-04 | Reset and password change against a check, in both orders; role removed while the check waits | Real actions of a seller: M3-03 on |
| SE-05 | Approval before, during and after the query of the login; undone approval leaves nothing | — |
| SE-06 | Same role granted again: the old session stays a customer | — |
| SE-07 | Password change, reset and logout | Suspended and reinstated shop: M3-03 |
| SE-08 | Grant in no answer, OpenAPI document, log line or `toString()` | — |
| SE-09 | One method writes the grant and refuses an open session; password change before, during and after an approval | — |
| SE-11 | Modes and order read from a second connection; two admins for one owner and for each other; no `40P01`. A strengthened lock does give `40P01` | 409 for the second admin: M3-03 |
| MO-01 | `catalog` may use `IdentityApi`, not `identity.internal` | — |

**Deliberate faults:** 15 of 15 found, each alone on a copy ([list](TESTING_STRATEGY.md#break-it-on-purpose)).

**Rollback, with both JARs on one database:** V9 changed no account, session, role or version. The JAR of M2 then ran on V9: health, login, name, address, password change, registration, and the INSERT of the first admin as `cun_app`. The limit is real: after SELLER was granted, an open **customer** session was a seller under the JAR of M2, and a customer again under the new one. So the **database** is compatible, the **rights are not**: [steps for going back](DEVELOPMENT_WORKFLOW.md#back-to-a-version-before-m3-01).

### Accepted limits of M3-01

Owner, 2027-01-02, with the approval of the merge. E4 and E5 are implemented and verified **in the scope of M3-01**; what depends on a shop or a browser is [left for later tasks](#left-for-later-tasks).

1. A session that is stolen after the login of a seller has the rights of a seller (R-22).
2. `cun_app` can INSERT the missing attribute into a session of M2. The application is the main guard.
3. The JAR of M2 works on V9 in the functions that were tried, but does not keep E4.
4. Going back to M2 after the first SELLER role: stop the traffic, stop the backends, end all sessions, never mix versions ([steps](DEVELOPMENT_WORKFLOW.md#back-to-a-version-before-m3-01)).
5. The procedure that ends all sessions is **open**. It must be approved and tried before the first shop is approved outside of development.
6. The one failure of `test-stack-failures.ps1` with the Mailpit image is in the [backlog](RISK_REGISTER.md#maintenance-backlog). Its cause is not proven.

### Left for later tasks

Required by the owner after the review of M3-01. None of it is proven yet.

**M3-03, decisions about shops**

- Approving the shop and granting SELLER happen in one transaction. Role, shop, history and audit entry are committed together or not at all.
- Two admins approve one shop: one succeeds, the other gets 409.
- No deadlock because a lock is made stronger later.
- The approval does **not** call `requireAdmin` before `lockForGrant`. That would lock the admin first, whatever the order of the IDs, and two admins who approve each other could wait in a circle. `lockForGrant` checks the admin itself.
- Nothing is granted if the admin has lost the role or the owner is not ACTIVE.
- Nobody approves their own shop.
- Suspending and reinstating follow E4: no open session gains a right by it.

**M3-05, in a real browser**

- A session from before the approval stays a customer.
- The login afterwards gives a new session ID and a new CSRF token.
- Two tabs never send an action with the wrong session or account.
- No private data of one session appears in another.

**M3-11:** the [checks before images are delivered](#before-images-are-delivered).

### Public API of `identity` (E5)

```mermaid
flowchart LR
    subgraph Before
        c1[catalog] --> s1[seller] --> i1[identity] --> a1[audit]
        c1 --> a1
        s1 --> a1
    end
    subgraph After
        c2[catalog] --> s2[seller] --> i2[identity] --> a2[audit]
        c2 --> a2
        s2 --> a2
        c2 -- new --> i2
    end
```

The complete graph is in [diagrams/architecture.md](diagrams/architecture.md): 18 arrows before, 19 after. Nothing else changes.

**No cycle, as a proof:** `catalog` already reaches `identity` through `seller`. A cycle with the new arrow would need a way from `identity` back to `catalog`; together with the old way through `seller` that would already be a cycle today, and there is none. One possible order: `audit`, `identity`, `seller`, `catalog`, `inventory`, `cart`, `payment`, `order`, `settlement`. `identity` must never call `seller` or `catalog`.

Sketch, not code of the project:

```java
/** Who is logged in, from the session. In common, without rules. */
record CurrentUser(UUID accountId, int securityVersion, UUID sellerGrant) {}

/** identity. Every method needs a transaction of the caller (MANDATORY). */
interface IdentityApi {
    void requireCustomer(CurrentUser user);
    void requireSeller(CurrentUser user);
    void requireAdmin(CurrentUser admin);
    /** Before the shop is locked. Lower ID first: admin FOR SHARE, owner FOR NO KEY UPDATE. False if the owner is not active. */
    boolean lockForGrant(CurrentUser admin, UUID ownerId);
    /** Only after lockForGrant in the same transaction. Takes no new lock on the account. */
    void grantSeller(UUID ownerId);
    Map<UUID, String> displayNames(Set<UUID> accountIds);
}
```

| | |
|---|---|
| Responsible for | Is this account active, is the version that of the session, does the role exist now, does the grant fit |
| Not responsible for | Shops and products. Whether a product belongs to somebody is decided by `seller` and `catalog` |
| Never returns | Email address, hash, version, entities |
| Users | `seller`: all methods. `catalog`: only `requireAdmin`. A seller's write in `catalog` calls `SellerApi`, which checks account and shop together |
| Refusals | Version or status: 401. Role or grant: 403 |

**How a race is prevented.** `require…` locks the row of the account `FOR SHARE` until the end of the transaction. Every change of password, status, version or role first takes the same row `FOR NO KEY UPDATE` (M2). The two exclude each other.

#### Account locks and modes

**Rule: each row is locked once in a transaction, at its place in the order, in the strongest mode that the transaction will need. Never `FOR SHARE` first and stronger later.**

| Operation | Account of the caller | Other account |
|---|---|---|
| Approve a shop (grants SELLER) | Admin `FOR SHARE` | **Owner `FOR NO KEY UPDATE`** |
| Reject, suspend, reinstate, decide on a name | Admin `FOR SHARE` | None: no account changes |
| Decide on a product, change categories | Admin `FOR SHARE` | None |
| Every write of a seller, application for a shop | Seller `FOR SHARE` | None |
| Password change, addresses (M2) | `FOR NO KEY UPDATE` | None |
| Reset, lock, unlock, role removed or given (M2, M7) | Admin, if there is one, `FOR SHARE` | **The account that changes `FOR NO KEY UPDATE`** |

Two accounts are locked one after the other, lower ID first, **each in its own mode**. The ID of the owner is read from the shop before, without a lock: `cun_app` has no right to change that column. IDs are compared as PostgreSQL does it, without a sign; `UUID.compareTo` in Java gives another order. If both accounts are the same, the answer is 409 `OWN_SHOP` and nothing is locked twice.

**What was wrong until M3-00.2.** The approval locked both accounts `FOR SHARE`, then the shop, and then needed `FOR NO KEY UPDATE` on the owner for the role:

| Step | Admin 1 | Admin 2 |
|---|---|---|
| 1 | Owner `FOR SHARE` | Owner `FOR SHARE`, allowed together |
| 2 | Shop locked | Waits for the shop |
| 3 | Needs the owner `FOR NO KEY UPDATE`: waits for admin 2 | Still waits for admin 1 |

PostgreSQL would end one of them with error `40P01`. Now admin 2 waits at the account of the owner and holds nothing that admin 1 needs. Evidence so far: a small model of row locks, outside this repository, tried every order of steps. It finds the deadlock in the old design. In the new one it finds none in all 1,520 combinations of two and three out of 19 operations. **A model is not PostgreSQL**: SE-11 and SH-08 must show it.

Reads of both sides:

| First | Second | Result |
|---|---|---|
| Decision of an admin has the lock | Reset of that admin's password | The reset waits. The decision is complete, then the sessions end |
| Reset has the lock | Decision | The decision waits, sees the new version: 401, nothing written |

`user_role` itself is not locked. This works only because **every** change of a role takes the account first; that is a rule for M7 too. Complete lock order: [section 10](#10-transactions-and-locks).

**Checked by the build:** `ModuleArchitectureTests` reads the module table, so the arrow needs the line in [ARCHITECTURE.md](ARCHITECTURE.md#3-backend-modules) in the same change. Spring Modulith refuses cycles and access to `identity.internal`, where the repositories are. Negative tests in M3-01: a class in another module that uses a repository of `identity` must fail, and an arrow that is not in the table must fail.

## 7. Category attributes (ADR-0013)

[ADR-0013](adr/0013-category-attributes.md) is **Accepted** (E3) with these details.

| Topic | Rule |
|---|---|
| Types | TEXT (1–100 characters), NUMBER (0 to 999,999,999.999, at most 3 decimals; the unit is in the label), BOOLEAN, SELECT (one code) |
| Controlled values | Own table `category_attribute_value`: `code`, `label`, `position`, `retired` |
| Fixed after creation | `code` and `type` of an attribute, `code` of a value. Another type is a new attribute |
| Changeable | Label, position, required, retired |
| Removing | Attributes and values are retired, never deleted. No search through products is needed. A SELECT attribute that is in use keeps at least one active value (409 `LAST_VALUE`), otherwise nobody could fill it in |
| Saving | One attribute, or up to 50 of its values, in one request. What is not named stays as it is ([API](#attributes-in-parts)) |
| Inheritance | None: each category has its own list. So moving a category never changes a product. Price: "Chất liệu" is defined again in several categories; AD-04 can fill the form from an attribute of another category |
| Variant vocabulary | A SELECT attribute with `variant_option = true` is offered for product options, not as a descriptive field |

**When values are checked**

| Case | Saving a draft | Submitting |
|---|---|---|
| Unknown code, wrong type, value outside the list | 400 | — |
| Missing, or `null` (the same: not set) | Allowed | Required: 409 `PRODUCT_INCOMPLETE` with the fields |
| Value that was retired | Allowed if it was there before; refused as a new one | Refused |
| Definition changed since the last save | — | Checked against the definition of **now** |

**What happens to existing products**

| Change by an admin | Approved product |
|---|---|
| New required attribute, retired value, retired attribute | Stays public and unchanged (ADR-0013). The rule applies at its next submission |
| Label renamed | The new label appears at once everywhere, without review: an admin wrote it, and it is audited. AD-04 warns that the **meaning** must stay the same |
| Seller changes the category | Material. The request brings the complete values for the new category. The editor keeps values with the same code and type and shows what is lost before saving. An option with a vocabulary is linked to one of the new category or becomes free text |

**Three categories, no change of the schema**

| | Áo khoác | Tai nghe | Nồi chảo |
|---|---|---|---|
| Descriptive | `material` SELECT, required; `lining` BOOLEAN | `connection` SELECT, required; `battery_hours` NUMBER "Thời lượng pin (giờ)" | `diameter_cm` NUMBER, required; `induction` BOOLEAN "Dùng được bếp từ" |
| Vocabulary for options | `size`: S, M, L, XL | None | None |
| Options of a product | Màu (free text), Size (vocabulary) | Màu (free text) | None: one variant |
| `product.attributes` | `{"material": "wool", "lining": true}` | `{"connection": "bluetooth", "battery_hours": 30}` | `{"diameter_cm": 28, "induction": true}` |

A fourth one, such as books with `pages` and `author`, is again only rows. The test for FR-CAT-09 creates exactly such a category through the API.

**Limits of JSONB.** The database checks only that the value is an object. A wrong key or type is possible if a program error passes the one validator; there is no foreign key to the definition. Reading one product costs nothing extra; the labels come from one query for each category. Filtering would need a GIN index and a rule for each type.
**Look at the ADR again** when filtering or reports by attribute are required, an attribute needs several values, or wrong values are found in the data.

## 8. Domain and tables

### Model

| Aggregate root | Entities inside | Changed as a whole under | Refers to |
|---|---|---|---|
| `Shop` (`seller`) | History | Row of the shop | Owner: account ID |
| `Category` (`catalog`) | Attributes, their values | Row of the category | Parent: category ID |
| `Product` (`catalog`) | Options, values, variants, images, history | Row of the product | Shop ID, category ID |

Value objects: `Money` (`common`), `Slug`, `Sku`, `AttributeValues`. Between modules only IDs; a foreign key in the database is allowed.

```mermaid
erDiagram
    user_account ||--o| shop : owns
    user_account ||--o{ user_role : has
    shop ||--o{ shop_history : records
    shop ||--o{ product : sells
    category |o--o{ category : contains
    category ||--o{ category_attribute : defines
    category_attribute ||--o{ category_attribute_value : allows
    category ||--o{ product : classifies
    product ||--o{ product_option : has
    category_attribute |o--o{ product_option : controls
    product_option ||--o{ product_option_value : lists
    category_attribute_value |o--o{ product_option_value : names
    product ||--o{ product_variant : offers
    product_option_value |o--o{ product_variant : "option 1"
    product_option_value |o--o{ product_variant : "option 2"
    product ||--o{ product_image : shows
    product_option_value |o--o{ product_image : pictured_by
    product ||--o{ product_history : records

    user_role {
        uuid user_id PK, FK
        text role PK
        uuid grant_id UK "new in V9"
    }
    shop {
        uuid id PK
        uuid owner_user_id FK, UK
        text slug UK
        text name
        text description
        text status
        text decision_reason "null"
        text proposed_name "null"
        text name_review "null"
        text name_review_reason "null"
        int review_revision
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    shop_history {
        uuid id PK
        uuid shop_id FK
        text action
        text from_status "null"
        text to_status
        int review_revision
        text name "null"
        text reason "null"
        uuid actor_id FK
        timestamptz created_at
    }
    category {
        uuid id PK
        uuid parent_id FK "null at level 1"
        smallint parent_level FK "null at level 1"
        smallint level "1 to 3"
        text name
        text slug UK
        int position
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    category_attribute {
        uuid id PK
        uuid category_id FK
        text code "unique in category"
        text label
        text type
        boolean required
        boolean variant_option
        int position
        boolean retired
        timestamptz created_at
    }
    category_attribute_value {
        uuid category_attribute_id PK, FK
        text code PK
        text label
        int position
        boolean retired
        timestamptz created_at
    }
    product {
        uuid id PK
        uuid shop_id FK
        uuid category_id FK
        text name
        text search_name
        text slug UK
        text description
        jsonb attributes
        text moderation_status
        text listing_status
        boolean shop_active
        int content_revision
        int approved_content_revision "null"
        boolean visible "calculated"
        bigint min_price_vnd "null"
        bigint max_price_vnd "null"
        timestamptz submitted_at "null"
        timestamptz published_at "null"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    product_option {
        uuid product_id PK, FK
        smallint position PK "1 or 2"
        text name
        uuid category_attribute_id FK "null"
        timestamptz created_at
    }
    product_option_value {
        uuid id PK
        uuid product_id FK
        smallint option_position FK
        uuid category_attribute_id FK "null"
        text code FK "null"
        text label "null"
        int position
        timestamptz created_at
    }
    product_variant {
        uuid id PK
        uuid product_id FK
        uuid shop_id FK
        smallint option1_position FK "always 1"
        uuid option1_value_id FK "null"
        smallint option2_position FK "always 2"
        uuid option2_value_id FK "null"
        text sku "unique in shop"
        bigint price_vnd
        boolean active
        int position
        timestamptz created_at
        timestamptz updated_at
    }
    product_image {
        uuid id PK
        uuid product_id FK
        uuid option_value_id FK "null"
        text storage_key UK
        int width
        int height
        text alt_text
        int position
        timestamptz created_at
    }
    product_history {
        uuid id PK
        uuid product_id FK
        text action
        text from_status "null"
        text to_status "null"
        int content_revision
        text reason "null"
        uuid actor_id FK
        timestamptz created_at
    }
```

These are **11 new tables** (the report of M3-00 said 10 by mistake) and one new column in `user_role`. "At least one variant" and "at least one value" are rules of the service, so the lines allow zero.

### Tables

All: `id uuid` version 7 unless a natural key is named, `created_at` not null, columns not null unless "null" is written. "Rights" are those of `cun_app` besides reading.

| Table | Columns, constraints, indexes | Rights and life |
|---|---|---|
| `user_role` (M2) | New: `grant_id` not null, UQ, default random. Existing rows and the code of M2, which does not know the column, get one by themselves | Unchanged |
| `shop` | `owner_user_id` FK, **UQ**; `slug` UQ; `name` 3–60; `description` 0–1000; `status` CHECK of 4; `decision_reason` null; `proposed_name` null; `name_review` null or PENDING, REJECTED; `name_review_reason` null; `review_revision` ≥ 1; `version` ≥ 0; `updated_at`. CHECK: proposal and its state exist together. Index `(status, created_at)`; partial index where a name is PENDING | INSERT of owner, slug, name, description; UPDATE without `id`, `owner_user_id`, `slug`, `created_at`. Never deleted |
| `shop_history` | `shop_id` FK; `action`; `from_status`, `to_status`; `review_revision`; `name` null; `reason` null; `actor_id`. Index `(shop_id, created_at)` | INSERT only |
| `category` | `parent_id`, `parent_level` null; `level` 1–3; UQ `(id, level)`; `name` 1–60; `slug` UQ, fixed; `position`; `version`. UQ `(parent_id, lower(name))` with NULLS NOT DISTINCT | INSERT, UPDATE of changeable columns, DELETE. Deleted only without children and products: the foreign keys refuse |
| `category_attribute` | `category_id` FK; `code` 1–40 `a-z0-9_`; `label` 1–60; `type`; `required`; `variant_option` only with SELECT; `position`; `retired`. UQ `(category_id, code)` | INSERT, UPDATE of 4 columns. Falls with its category (CASCADE) |
| `category_attribute_value` | PK `(category_attribute_id, code)`; `label` 1–40; `position`; `retired` | As above |
| `product` | `shop_id`, `category_id` FK; `name` 3–120; `search_name`; `slug` UQ; `description` 0–4000; `attributes` jsonb, CHECK object; states and revisions with the two CHECKs of [DATABASE_DESIGN.md](DATABASE_DESIGN.md#2-tables); `shop_active`; `visible` generated; `min_price_vnd`, `max_price_vnd` null without an active variant; `submitted_at`, `published_at` null; `version`; `updated_at`. Indexes: [section 12](#12-public-catalog-and-search), `(shop_id, updated_at)`, `(submitted_at)` where PENDING_REVIEW, `(category_id)` | INSERT; UPDATE without `id`, `shop_id`, `created_at`, `visible`. Never deleted, only ARCHIVED |
| `product_option` | PK `(product_id, position)`, position 1–2; `name` 1–30; `category_attribute_id` null, FK | INSERT, UPDATE; DELETE for drafts (E8) |
| `product_option_value` | FK `(product_id, option_position)`; `code` and `category_attribute_id` null, FK together to the vocabulary; `label` null; CHECK either code and attribute, or label; `position`. UQ `(product_id, option_position, id)`; UQ on the code and on `lower(label)` for each option | INSERT, UPDATE; DELETE for drafts |
| `product_variant` | FK `(product_id, shop_id)`; positions 1 and 2; `option1_value_id`, `option2_value_id` null; `sku` 1–40; `price_vnd` 1 to 1,000,000,000; `active`; `position`. **UQ `(shop_id, sku)`**; **UQ NULLS NOT DISTINCT `(product_id, option1_value_id, option2_value_id)`** | INSERT, UPDATE of SKU, price, active, position, the two values (new option only); DELETE for drafts |
| `product_image` | `product_id` FK; `option_value_id` null; `storage_key` UQ; `width`, `height`; `alt_text` 0–200; `position`. UQ `(product_id, position)`, checked at the end of the transaction | INSERT, UPDATE of 3 columns, DELETE |
| `product_history` | As `product_status_history` in DATABASE_DESIGN: `action`, states, `content_revision`, `actor_id`, `reason` null. Index `(product_id, created_at)` | INSERT only |

### Who guarantees what

| Invariant | Database | Service | API |
|---|---|---|---|
| One shop for each account | UQ owner | — | 409 `SHOP_EXISTS` |
| Three levels, no circle | `level` 1–3 and a foreign key `(parent_id, parent_level)` to `(id, level)`, with `parent_level = level - 1`. A parent is always exactly one level higher, so a circle cannot exist | Moves a whole subtree in **one** `UPDATE`; one move at a time (advisory lock) | 409 `CATEGORY_DEPTH` |
| Product belongs to one shop | Not null, no right to change it | Shop ID from the session user | 404 for others |
| 0–2 options | Position 1–2 in the key | — | 400 |
| At least one variant | Not possible in a constraint | A new product gets one; the last one cannot be removed | 409 `PRODUCT_INCOMPLETE` at submission |
| No equal combination | UQ NULLS NOT DISTINCT | Same check before, for a good message | 400 |
| Value belongs to this product and to the right option | Foreign key `(product_id, position, value id)` | Same check | 400 |
| All variants use all options | — | Checked with every save | 400 |
| SKU unique in the shop | UQ | — | 409 `SKU_TAKEN` |
| Money | `bigint`, CHECK | `Money` | Integer |
| Public only under BR-14 | `visible` and the CHECK on revisions | Conditional updates | 404 |
| History for later milestones | No right to delete products | E8 | — |

Two of these rules use foreign keys with helper columns, below. Nothing of it was run.

### How product, option, value and variant fit together

| | Example "Áo khoác" |
|---|---|
| Product | One row, two options |
| Options | Position 1 "Màu" (free text), position 2 "Size" (vocabulary) |
| Values | Màu: Đen, Be. Size: code `s`, code `m` |
| Variants | (Đen, S), (Đen, M), (Be, S), (Be, M), each with SKU, price and on/off. The ID of a variant never changes and is what cart, stock and orders will use |
| Without options | One variant, both values empty |

### Foreign keys with a helper column

They are ordinary foreign keys with several columns. The helper columns let the database compare what a simple key cannot. M3-00 wanted calculated columns for them; the PostgreSQL documentation that was searched does not say whether a foreign key may start there. Now they are **ordinary columns with a CHECK**, which needs no special feature.

| | Category and its parent | Variant and its values |
|---|---|---|
| Helper | `parent_level` | `option1_position` is always 1, `option2_position` always 2 |
| CHECK | `(parent_id IS NULL AND parent_level IS NULL AND level = 1) OR (parent_id IS NOT NULL AND parent_level IS NOT NULL AND parent_level = level - 1)` | `option1_position = 1`, `option2_position = 2`, both not null |
| Foreign key | `(parent_id, parent_level)` → `category (id, level)` | `(product_id, option1_position, option1_value_id)` → `product_option_value (product_id, option_position, id)`, and the same for 2 |
| Refuses | A parent on the wrong level, a fourth level, and so every circle: levels would have to fall all the way round | A value of another product, or a size in the place of the colour |
| Empty value | Top category: not checked | No option: not checked (`MATCH SIMPLE`) |
| **Not proven** | Moving a whole branch in one `UPDATE`: the key must be checked only after the statement | Nothing unusual, but not run |
| If it fails | Branches cannot be moved in the MVP; single categories can | The service checks under the lock of the product |

### The column `visible`

- PostgreSQL calculates it at every INSERT and UPDATE of the row, in the same statement, and stores it. The application has no way to write it, so it cannot be forgotten or wrong for three of the four conditions.
- It is as right as `shop_active`, the copied condition. That changes only through `ShopStatusChanged`, in the transaction that changes the shop, under its lock. A new product reads the state of the shop under the same lock.
- A test compares all products with the real state of their shops after parallel suspensions, and expects no difference.
- It must be declared `STORED`: in PostgreSQL 18 a calculated column is otherwise only virtual and cannot carry an index.
- **Not proven:** the expression was not run. If it is refused, the same four conditions stay as one SQL text in one class of `catalog`, with an index on them.

### Separation between shops

| Level | Protection |
|---|---|
| Table | `product.shop_id` and `product_variant.shop_id` have no right to UPDATE. `(product_id, shop_id)` of a variant refers to `product (id, shop_id)`, so the SKU rule always counts the right shop. Options, values, images and history belong to a product, so to its shop |
| Query | Product by ID **and** shop ID; children through the product that was found |
| Request | No shop ID is accepted; it comes from the account of the session |
| Limit | PostgreSQL does not know who is logged in. A query without the shop ID would read foreign rows; only PR-02 finds that. Row-level security was not chosen: one database user for all, and a second place for rules |

### What M3-02 adds

| Part | Place |
|---|---|
| Tables, constraints, rights, names for the audit log | [V10](../backend/src/main/resources/db/migration/V10__create_shops.sql), [explained](DATABASE_DESIGN.md#shop-and-shop_history) |
| Application, also after a rejection; own shop | `OwnShopService` and `Shops` in `seller` |
| `POST /shop-applications`, `GET /seller/shop` | `OwnShopController`, [contract](API_CONTRACT.md#apply-for-a-shop) |

Details that this plan did not name, accepted by the owner on 2027-01-02 ([list](M3_DECISIONS.md#details-of-m3-02)):

- **History of an application:** one action `APPLIED`. `from_status` is empty for the first one and `REJECTED` for another one.
- **Applying again clears `decision_reason`.** So a waiting shop has no reason, a rejected or suspended one always has one, and a constraint checks it. The old reason stays in `shop_history`.
- **The application cannot change the slug either**, not only ID, owner and creation. And it can only insert a shop that waits: it has no right to insert a state, revision or version.
- **V10 knows the actions of M3-03 and M3-04** with their transitions, because no other migration for shops is planned.
- **Fields without a value are missing** in the answer instead of `null`.
- There is no public `SellerApi` yet. The first module that needs one is `catalog`.

**Two applications at once.** The account is locked only `FOR SHARE`, so both pass the check. Both see that there is no shop: a row that does not exist cannot be locked. The unique key of the owner decides at the `INSERT`; the second one waits there, gets no row, finds the shop of the first and answers 409. An application after a rejection locks the row that exists, so the second one sees `PENDING`.

**For M3-03:** another application keeps `created_at`. With the queue of [section 13](#13-api) "oldest first", a shop that applies again comes before shops that applied meanwhile. Decide there whether that is wanted.

### Results of M3-02

On 2027-01-02, on the machine of the owner, with PostgreSQL 18.7. One complete run passed with 614 fast tests and 893 with PostgreSQL, none skipped. Afterwards only two test classes changed, now 895; both passed on their own. **The complete run with all 895 was stopped for lack of memory**, so CI has to show it.

| ID | Proven | Open |
|---|---|---|
| SH-01 | 10 applications of one account at once, 20 rounds with a new account each: one 201, nine 409, one shop, one history entry, no 500. Also with all ten held at their `INSERT` by a row that is not committed, which is then kept or undone. The constraint alone, with plain SQL in all four states | — |
| DB-01 | Exact list of rights; 23 statements refused with `42501`; each rule of both tables refuses a row that is accepted without it; V9 to V10 changes no row of M2 or M3-01 | — |
| Applying again | 10 at once for a rejected shop, 10 rounds: one 201, one new revision, old history unchanged | The rejection itself was written with SQL: M3-03 |
| Same name | 10 accounts at once, 5 rounds: ten 201, ten slugs. Endings that are taken, also at the same moment; six attempts, then nothing is stored | — |
| With an account that changes | Lock, new version or removed role before the check in the transaction: refused, nothing stored. Application first: complete, and a reset or password change waits for it. 10 rounds without a fixed order: no deadlock | — |
| Who | Guest, ended login, wrong role, missing CSRF token, foreign shop, also for an admin: refused or 404 | — |
| Privacy | Name, description and reason only in the two tables; not in logs, also at DEBUG, or in `audit_log` | — |

**What the parallel tests do not prove:** they start together, but nobody forces every possible order. Without the constraint they fail here; on another machine they might pass. That is why the constraint has its own test.

**Deliberate faults:** 15 of 15 found, each alone on a copy, the control passed ([list](TESTING_STRATEGY.md#break-it-on-purpose)). One of them first failed only by a timeout, because a filter hides the missing check in every simple request. The test that seemed to cover it was empty; it now calls the service directly.

**Rollback, with three JARs on one database:** V10 changed no row of the seven tables with accounts, roles, addresses, links, audit entries and sessions. Then a shop was created with the new JAR. The JARs of M3-01 and of M2 both ran on V10: health, login, logout, name, address, password change, registration. They answer 403 for the addresses of shops. Shop and history stayed the same, and the new JAR found them again. An account that was made with the JAR of M2 could then apply, with an ending because the slug was taken. **Not tried:** password reset and the command for the first admin. The [limit of M2](#accepted-limits-of-m3-01) for sellers stays.

### Migrations

| Version | Content | Task |
|---|---|---|
| V9 | `user_role.grant_id` | M3-01 |
| V10 | `shop`, `shop_history`, names for the audit log | M3-02 |
| V11 | `category`, `category_attribute`, `category_attribute_value`, audit names | M3-07 |
| V12 | `product`, options, values, variants, `product_history`, audit names | M3-09 |
| V13 | `product_image` | M3-11 |
| V14 | Indexes for the public catalog, chosen from measured plans | M3-14 |

- **Order:** each step needs only earlier ones: the grant before shops, shops and categories before products, products before images, indexes last because they are chosen from measurements. M3-00 planned V9 to V13; the grant now has its own migration, because it is merged before the shops.
- V1 to V8 are not touched. All of M3 only adds; no row of M2 is changed. Existing accounts stay customers without a shop.
- The application of M2 must start on V9 to V14: tested as in `AccountSchemaTests`. After such a step back, M2 ignores the grant, so somebody with the role SELLER has it in every session, but M2 has no endpoint for sellers.
- First categories are entered by an admin. Demo data stays apart from migrations.

## 9. Product, moderation and changes

The state machine is in [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md#4-state-machine) and not repeated. Six values that are easily confused:

| Value | Question | Written by |
|---|---|---|
| `moderation_status` | Is this content allowed? | Submit, withdraw, admin, system |
| `listing_status` | Does the seller want to sell it? | Seller |
| Shop status, copied to `shop_active` | May this shop trade? | Admin, through the event |
| `version` | Is my copy of the product current? | **Every** write, also of variants and images (E7) |
| `content_revision` | Which content is it? | Material change only |
| `approved_content_revision` | Which content did an admin approve? | Approval only |

`version` covers the whole aggregate: **no** write goes around it, also not the quick change of one price, which sends and raises the same number. Changing stock in M4 is another aggregate in `inventory`: it changes neither `version` nor `content_revision`, so it is never a material change.

**Archived products (E13).** ARCHIVED is the end. No edit, listing, submission, approval, rejection or reinstatement: 409 `PRODUCT_ARCHIVED`. There is no address that brings a product back, and it is not in the queue. An admin can still suspend an approved one (owner, 2027-01-01): it becomes SUSPENDED, `listing_status` stays ARCHIVED, and there is no way back, because reinstating is refused.

**Material or operational.** The complete table is in [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md#2-change-classification). Fields that M3 adds:

| Field | Class |
|---|---|
| `position` of a variant or option value | Operational: the order of buttons, no new text |
| Category attribute behind an option | Material |
| First upload, alt text, link to a value, order of an image | Material |
| `search_name`, slug, lowest price, `published_at` | Not editable; calculated |

**Options and variants (E8).** The classification of M0 allowed to add, rename and remove an option, each with a review. E8 keeps the first two and **refuses the removal after the first approval**. M3-00 also wanted to refuse adding; that is withdrawn, because a seller who starts with one colour must be able to offer a second.

"First approval" means `approved_content_revision` is not null.

| Change | Before the first approval | Afterwards | Accepted rule |
|---|---|---|---|
| Add an option (0 → 1, 1 → 2) | Yes | **Yes, material.** The request must give every existing variant, also switched off ones, a value of the new option. Otherwise 400 | Unchanged |
| Remove an option | Yes | **No: 409 `OPTIONS_FIXED`.** Two variants could become the same, and their history would point to nothing | **Changed** |
| Rename an option | Yes | Material | Unchanged |
| Add a value | Yes | Free text: material. Vocabulary: operational | Unchanged |
| Rename a value | Yes | Material | Unchanged |
| Retire a value | Delete | Switch off all its variants: operational. The public page no longer offers it. No delete | Delete was not defined |
| Add a variant | Yes | Operational with existing or vocabulary values | Unchanged |
| Switch a variant off or on | Yes | Operational | Unchanged |
| Delete a variant | Yes | No | Was not defined |
| Give a variant another value | Yes | No, except the value of a new option: 409 `OPTIONS_FIXED`. "Đen / M" must never become "Be / M" under the same ID | Was not defined |

| Example | Variants before | In the request | Afterwards |
|---|---|---|---|
| 0 → 1 | V1, no option, SKU A | Option Màu: Đen, Be. V1 = Đen; new: Be | V1 (A) "Đen", V2 "Be" |
| 1 → 2 | V1 Đen, V2 Be | Option Size: S, M. V1 = Đen/M, V2 = Be/M; new: Đen/S, Be/S | 4 variants; V1 and V2 keep ID, SKU and price |

ID, SKU and price of a variant stay. The product becomes DRAFT and hidden until the review.

In the request, options, values and variants are lists in their order, and a variant names its values by their **place in the list**, not by ID. So a new value needs no ID yet, and the request is smaller.

The ID of a variant is never used again for another combination, also not after a deletion in a draft: each new variant gets a new ID.

| Later data | Rule for the milestone that adds it |
|---|---|
| Stock (M4) | Belongs to the variant ID. If V1 had 10 pieces of both colours, the seller must correct the stock; the editor says so |
| Cart line (M4) | Keeps the variant ID. While the product is hidden it cannot be bought. **M4 must decide** whether a buyer has to confirm a line whose option text changed; the revision at the time of adding would show it |
| Order (M5) | Keeps its own copy of name, options and price, so it never changes |
| Variant of a draft with stock or a cart line | The foreign key of the later table refuses the deletion: 409. `catalog` does not have to ask `inventory` |

**A new product instead** stays possible, and is the only way to remove an option. It costs a new address, a new review and, after the MVP, the customer reviews. The old one is unlisted or archived. There is no copy function in M3.

**Old prices cannot return.** One version for the whole product:

| Tab A | Tab B |
|---|---|
| Opens the editor, version 12, price 890,000 | — |
| — | Changes the price to 950,000: version 13 |
| Saves the description, sends version 12 and 890,000 | — |
| 409 `VERSION_CONFLICT`, nothing written, input stays | — |

Lock on the product, comparison, write and version + 1 happen in one transaction. Until E7, the accepted meaning of `version` did not count changes of variants.

**Price shown.** Lowest price of the active variants, with "Từ" if they differ. Without an active variant the product stays public (accepted), shows "Tạm ngừng bán" instead of a price, does not match a price filter, and comes last when sorted by price.

```mermaid
sequenceDiagram
    actor S as Seller
    actor A as Admin
    participant K as catalog
    participant P as PostgreSQL
    S->>K: PUT product, version 12
    K->>P: Lock account, shop and category FOR SHARE, product FOR UPDATE
    K->>K: Compare values, classify: material
    K->>P: Content, content_revision 7, version 13, commit
    S->>K: POST submit, version 13
    K->>P: Same locks, check completeness, PENDING_REVIEW, history
    A->>K: GET /admin/products/{id}
    K->>P: One REPEATABLE READ transaction: text, options, images, revision 7
    A->>K: POST approve, contentRevision 7
    K->>P: Lock admin account FOR SHARE
    K->>P: UPDATE where PENDING_REVIEW and revision is 7
    alt One row
        K->>P: History, audit PRODUCT_APPROVED with revision 7, commit
        K-->>A: 200, visible if listed and the shop is active
    else No row
        K-->>A: 409 REVISION_CONFLICT with the present revision
    end
```

## 10. Transactions and locks

New complete order. Every transaction takes what it needs in this order, never backwards:

1. `user_account`, ascending ID ([modes](#account-locks-and-modes), new)
2. `payment`, 3. `seller_order` (as designed)
4. `shop`
5. The tree of categories: one advisory lock (new)
6. `category` (new)
7. `product`, ascending ID
8. `inventory_item`

| Operation | `shop` | Tree | `category` | `product` |
|---|---|---|---|---|
| Decisions about a shop or its name; seller changes the shop | `FOR NO KEY UPDATE` | — | — | Suspend and reinstate: all, `FOR UPDATE` |
| **Create a product** | **`FOR NO KEY UPDATE`**, because it counts | — | `FOR SHARE` | New row |
| Edit, submit, price, images of a product | `FOR SHARE` | — | `FOR SHARE`, if attributes are read | `FOR UPDATE` |
| Decide on a product | — | — | — | `FOR NO KEY UPDATE`, by the conditional `UPDATE` |
| Create, change, move a category | — | Yes | `FOR NO KEY UPDATE` | — |
| Delete a category | — | Yes | `FOR UPDATE` | The foreign key refuses |
| Change attributes or values | — | — | `FOR NO KEY UPDATE` | — |

### Quotas with parallel requests

**Counting and then inserting is only safe if nobody else can do the same in between.** `FOR SHARE` does not give that: two requests hold it together, both count 499, and both insert. So each quota has one row, or one advisory lock, that is taken **exclusively before** counting. The count is a statement of its own **after** the lock: at READ COMMITTED it then sees what the one before has committed.

| Quota | Exclusive lock | Counted | Refusal |
|---|---|---|---|
| Products of a shop, 500 | `shop` `FOR NO KEY UPDATE` | All rows, archived ones too | 409 `LIMIT_REACHED` |
| Categories, 300 | Tree lock: there is no common row | All rows | The same |
| Attributes of a category, 30 | `category` `FOR NO KEY UPDATE` | Retired ones too | The same |
| Values of an attribute, 100 | The same row of the category | Retired ones too | The same |
| Options of a product, 2 | `product` `FOR UPDATE`, and the key allows only places 1 and 2 | The list of the request | 400 |
| Values of an option, 30; variants, 100 | `product` `FOR UPDATE` | The complete list after the change, switched off ones too | 400 |
| Images of a product, 8 | `product` `FOR UPDATE` | Rows, after the picture was processed | 409 `LIMIT_REACHED`, files deleted |
| Uploads of an account, 100 in an hour | Counter in one atomic statement, as in M2 | Attempts | 429 |
| Shops of an account, 1 | Unique key | — | 409 `SHOP_EXISTS` |

- Attributes, values, variants and images also send a `version`, so a parallel request usually loses with 409 `VERSION_CONFLICT` before it reaches the quota. The quota does not rely on that.
- A check before the lock, such as for images before decoding, only saves work. It decides nothing.
- Lowering a configured limit below what exists deletes nothing: the existing rows stay, new ones are refused.
- **Cost:** while a product is created, other writes of the same shop wait for that short transaction.

| Operation | Checks again in the transaction | Why |
|---|---|---|
| Decisions of admins | Account active, version, role ADMIN | Required by M2 |
| **All writes of sellers** | Account and role; shop ACTIVE and owned; product by ID **and** shop ID | A thief who was logged out by a password reset, or a suspended shop, must not finish a write. Costs two short reads |
| Reads of sellers | Shop ACTIVE, without lock | A read that began earlier may end |

| Race | Result |
|---|---|
| Create a product, suspend the shop | Creation holds the shop `FOR NO KEY UPDATE`. The suspension waits and then finds the product, or the creation is refused |
| Approve a product, suspend its shop | Different columns of the same row, one after the other. `visible` is false in both orders |
| Approve, edit | [Accepted table](PRODUCT_MODERATION.md#interleavings) |
| Admin changes attributes, seller submits | The category lock puts them in order; the submission sees the old or the new definition, never a mixture |
| Two sellers' tabs | Same row; the second has an old `version`: 409 |
| Password reset, seller write | The reset waits for the `FOR SHARE`, or the write sees the new version and gets 401 |

`ShopStatusChanged` is handled in the same transaction: `catalog` locks all products of the shop in the order of their IDs and adds 1 to each `version`. No queue, no distributed lock. Bulk locks use `ORDER BY id` in PostgreSQL. Deadlocks are tested with real parallel transactions. `lock_timeout` stays a decision of M4.

**Forgotten check.** The use cases of a seller take a `SellerShop`, which only `SellerApi` can create after checking owner and state. A test calls **every** endpoint with the rule SELLER for a suspended shop and expects 403 `SHOP_SUSPENDED`.

## 11. Images

| Storage | For | Against |
|---|---|---|
| **Files on a Docker volume** (accepted direction, ADR-0009) | No service, simple backup, small database | Two stores that can disagree: cleaning needed |
| Bytes in PostgreSQL | One transaction, one backup | Database and its memory grow quickly |
| Object storage | Several servers | New service and cost; not needed for one host |

### Formats (E9)

| Option | Result |
|---|---|
| **1. The server reads JPEG and PNG; the browser converts JPEG, PNG and WebP to JPEG** | No library. A person can choose WebP; the API alone cannot take it |
| 2. A library that reads WebP in Java | Criterion unchanged. One more parser for hostile files, one more thing to update |
| 3. No conversion, store what comes | Not acceptable: hidden data and disguised files stay |

**The result is always JPEG, without transparency.** PNG would be several times larger for photos, and two formats would need two ways through everything.

| Chosen file | Browser sends |
|---|---|
| JPEG | New JPEG, at most 1600 px on the longer side, turned the right way round |
| PNG or WebP without transparency | As above |
| PNG or WebP with transparency | First painted on **white**, then as above. Without that step, transparent parts turn black |
| Animated | Only one picture |
| WebP that the browser cannot open or convert | Nothing. "Trình duyệt này không đọc được ảnh WebP. Hãy chọn ảnh JPEG hoặc PNG." |
| JPEG or PNG that cannot be converted | The original, if it is within the limits. It is then not turned: the seller sees the stored result and can choose another |
| GIF, AVIF, HEIC, SVG | Not offered |

- **Quality:** two conversions lose a little twice. Proposed: 0.92 in the browser, 0.85 at the server. Photos should show no difference; fine text and hard edges may. Judged by eye in M3-11 with real photos, **not proven**.
- **Some privacy settings change what a page reads from a canvas.** The editor therefore shows the stored picture, not the local one.
- **Firefox and Safari were not tried**, so they may not be called supported. Edge and Chrome come with M3-12; the other two stay NOT TESTED until somebody tests them.

### What the API answers

| Sent directly | Answer |
|---|---|
| `Content-Type: image/webp` or any other type | 415 `UNSUPPORTED_MEDIA_TYPE`, before the body is read |
| WebP, SVG, HTML or anything else that only **claims** `image/jpeg` | 400 `IMAGE_NOT_ACCEPTED` |
| PNG that claims to be JPEG, or the other way round | 400 `IMAGE_NOT_ACCEPTED`: type and first bytes must agree |
| Cut or damaged, colours that Java cannot read (CMYK) | 400 `IMAGE_NOT_ACCEPTED` |
| Too many pixels, side too short or too long | 400 `IMAGE_NOT_ACCEPTED`, before decoding |
| More than 5 MiB | 413 `CONTENT_TOO_LARGE` |
| No free place | 429 `RATE_LIMITED` with `Retry-After` |

### Before images are delivered

Required by the owner on 2027-01-01, in M3-11 and before `GET /media/{imageId}` is built:

- Choose how the file is returned, and compare `ResponseEntity<Resource>` with `StreamingResponseBody` if that fits.
- Find out when the security headers are written. Spring Security writes them at the end of a request or when the answer starts, and an asynchronous answer can start in another thread ([issue 15510](https://github.com/spring-projects/spring-security/issues/15510)). Repeat the fault that `ExceptionLogTests` had.
- Check that the answer is complete, and its security headers, authorization, visibility and cache.
- A change of the production security chain needs the approval of the owner first.

Pull request 33 writes the headers early **in the chain of the test only**. Production is not protected by it. It has no such endpoint today.

### Limits and memory

| Place | Limit |
|---|---|
| nginx, this address only | 5 MiB, counted also without a length; 6 uploads at once. They wait in `/tmp`, which has 64 MB: at most 30 MB |
| Backend, body | Reads the stream itself and stops at 5 MiB. The 64 KiB rule for JSON does not cover this case |
| Backend, picture | From the header, before decoding: 200 to 6000 px a side, at most **16 megapixels** (M3-00 said 25) |
| Backend, work | **One** picture at a time (M3-00 said two), at most 4 waiting, each up to 5 seconds, then 429 |

| Memory in the worst case | Calculated, **not measured** |
|---|---|
| Waiting bodies, 5 × 5 MiB | 25 MB |
| Decoded picture, 16 megapixels × 3 bytes | 48 MB; much less with sub-sampling |
| Progressive JPEG: the decoder keeps the whole picture outside the Java heap | 16 million × 3 × 2 bytes: up to about 96 MB |
| Together | About 170 MB. The container has 1 GB, half of it for the heap |

M3-11 measures this in the container with the worst files. If it does not fit, the pixel limit goes down first.

```mermaid
sequenceDiagram
    actor S as Seller
    participant K as catalog
    participant F as Volume
    participant P as PostgreSQL
    S->>K: POST image, raw bytes, at most 5 MiB
    K->>K: Wait for the one place, at most 5 s
    K->>K: First bytes, size from the header
    K->>K: Decode smaller, write new JPEG in 320, 640, 1280 px
    K->>F: Write under a random key, outside any transaction
    K->>P: Check account, shop, product and count, insert row, revision + 1, commit
    alt Transaction fails
        K->>F: Delete the files
    end
    K-->>S: 201
    Note over K,F: Daily job deletes files without a row after 24 hours
```

| Threat | Control |
|---|---|
| Wrong type, disguised file, SVG, script | Only the first bytes and the decoder decide; the stored file is always a new JPEG written by CUN. SVG is never accepted |
| Huge picture in a small file | Limits above, before decoding |
| File name, path traversal | The body is the picture itself, no form and **no file name**. The key is random, made by the server |
| Hidden data (place, device) | Gone twice: the canvas copies only pixels, the server writes a new file without metadata |
| Foreign image | Product by ID and shop ID; image by ID and product ID; otherwise 404 |
| Address known, product hidden | `GET /media/{id}` asks `visible` each time. Hidden: only the owner with an active shop and admins; others 404 |
| Direct access to the folder | The volume belongs to the backend container only. nginx does not know it |
| Full disk | 8 images for each product, 100 uploads per account and hour, warning in the log. Estimate: about 0.3 MB for each image |

**Temporary files.** The request is no form, so Tomcat writes none; the disk cache of ImageIO is switched off. nginx deletes its own. In the volume, a file is written under a name ending in `.part` and renamed when complete, so a crash never leaves half a picture under a real key.
**Cleaning.** Rows decide. Once a day, files older than 24 hours without a row are deleted, `.part` too; the grace protects running uploads. Deleting an image removes the row first, then the files; what is left over is found by the same job.
**Restored backup.** Database first, then files: a file without a row is harmless, a row without a file shows a placeholder.

**Cache.** Visible: `Cache-Control: private, max-age=300` and an `ETag`. Owner and admin view of a hidden one: `private, no-store`. Never `public`, because the answer depends on the person. Somebody who has seen a picture can see it again from their own browser for up to 5 minutes after it was hidden.

**The client** gives the upload 60 seconds and its own way through the coordinator, so that it does not hold the lock against a logout in another tab; the CSRF token still ties it to the session.

**FR-CAT-04:** the new criterion is in [REQUIREMENTS_TRACEABILITY.md](REQUIREMENTS_TRACEABILITY.md). Every limit holds in the backend; what the browser does first is only convenience.

## 12. Public catalog and search

**One definition.** `product.visible` is calculated by PostgreSQL and cannot be written:

```sql
visible boolean NOT NULL GENERATED ALWAYS AS (
    moderation_status = 'APPROVED'
    AND content_revision IS NOT DISTINCT FROM approved_content_revision
    AND listing_status = 'LISTED'
    AND shop_active) STORED
```

Search, category, shop page, detail, images, and later cart and checkout use this column through one class in `catalog`. The owner gets 404 on the public page of a hidden product too; the preview is in the editor. A product that is hidden during a query is either in the answer of that moment or not; the detail page then says 404.

| Topic | Rule |
|---|---|
| Words | Text is brought to NFC, lower case, accents removed, `đ` to `d`, for the stored name and the query alike. "ao khoac" and "Áo khoác" find the same |
| Match | Each word must occur in the product name. 1–100 characters, at most 8 words. `%`, `_` and `\` are escaped; the value is always a parameter |
| Category | The category and everything below it |
| Shop | Slug; unknown or not active: 404 on the shop page, empty list in the search |
| Price | Lowest price between the two limits, the same number that is shown |
| Sorting | `publishedAt,desc` (default), `minPriceVnd,asc`, `minPriceVnd,desc`; always followed by the ID. With a query, names with the same accents come first. Anything else: 400 |
| Pages | 24, at most 60, page number at most 200. Totals are counted |
| Queries | 3 for a page of results, whatever its size: products, total, shop names. The first image comes with the products. A test counts them |

The index is a help, never the rule: if `visible` ever had to be replaced, BR-14 stays as it is.

**Search without an extension first (E10).** `cun_migration` may not create extensions.

| Option | Assessment |
|---|---|
| **1. `LIKE '%word%'` on `search_name`, no extension** | Reads all visible names. With 10,000 short names expected to be a few milliseconds; **not measured** |
| 2. `cun_admin` installs `pg_trgm` in the first setup | Fast with many products, and finds typing errors. Existing databases need one manual step |
| 3. Right to create for `cun_migration` | Refused: wider than one extension needs |
| 4. `unaccent` | Not needed: Java removes the accents, once for each save |

M3-14 measures with 10,000 products and 50,000 variants. If the query takes more than 100 ms, or NFR-02 is in danger, option 2 follows as its own decision. No Elasticsearch.

**Plans to record** with `EXPLAIN (ANALYZE, BUFFERS)`: first page of a large category, last allowed page, two words, a word without a result, price range with sorting, shop page, total. Candidates for V14, each only where `visible`: `(category_id, published_at desc, id)`, `(published_at desc, id)`, `(min_price_vnd, id)`, `(shop_id, published_at desc, id)`.

## 13. API

Base `/api/v1`. Extends the [table of M3](API_CONTRACT.md#m3--sellers-and-catalog). For all: JSON up to 64 KiB; CSRF header for everything except `GET`; the general codes; no stack trace, SQL or private data. Role, state, `visible` and approved revision are never read from a request. **V** = `version` in the body, **R** = revision in the body. "Tx" names the locks in order: A account, S shop, C category, P product. All changes run in one transaction.

### Shops (`seller`)

| Endpoint | Access | Request | Success | Own errors | Tx, audit |
|---|---|---|---|---|---|
| `POST /shop-applications` | CUSTOMER | `name`, `description` | 201 `OwnShop` | 409 `SHOP_EXISTS` | A S |
| `GET /seller/shop` | LOGIN, own | — | 200 `OwnShop`: state, reason, proposal, revision, version | 404 without a shop | — |
| `PATCH /seller/shop` | SELLER | V, `name`, `description` (each optional) | 200 `OwnShop` | 409 `VERSION_CONFLICT` | A S |
| `GET /admin/shops` | ADMIN | `status`, `nameReview`, `q`, page | 200 list, oldest first | — | — |
| `GET /admin/shops/{id}` | ADMIN | — | 200 with owner's display name, same names, history | 404 | — |
| `POST /admin/shops/{id}/approve`, `/reject` | ADMIN | R; reject also `reason` | 200 | 409 `REVISION_CONFLICT`, `INVALID_TRANSITION`, `OWNER_LOCKED`, `OWN_SHOP` | A S, audit |
| `POST /admin/shops/{id}/suspend`, `/reinstate` | ADMIN | `reason` | 200 | 409 `INVALID_TRANSITION`; reinstate also `OWN_SHOP` | A S P, audit |
| `POST /admin/shops/{id}/name-review/approve`, `/reject` | ADMIN | R; reject also `reason` | 200 | As approve | A S, audit |
| `GET /shops/{slug}` | PUBLIC | — | 200 name, slug, description, since when | 404 unless ACTIVE | — |

### Categories (`catalog`)

| Endpoint | Access | Request | Success | Own errors | Tx, audit |
|---|---|---|---|---|---|
| `GET /categories` | PUBLIC | — | 200 whole tree, at most 300 | — | — |
| `POST /admin/categories` | ADMIN | `parentId`, `name`, `position` | 201 | 409 `CATEGORY_DEPTH`, `CATEGORY_NAME_TAKEN`, `LIMIT_REACHED` | A C, audit |
| `PUT /admin/categories/{id}` | ADMIN | V, same fields | 200 | also 409 `VERSION_CONFLICT` | A C, audit |
| `DELETE /admin/categories/{id}` | ADMIN | — | 204 | 409 `CATEGORY_IN_USE` | A C, audit |
| `GET /categories/{id}/attributes` | PUBLIC | — | 200 list with values, retired marked | 404 | — |
| `POST /admin/categories/{id}/attributes` | ADMIN | V, `code`, `label`, `type`, `required`, `variantOption`, `position`; for SELECT 1 to 50 `values` | 201 attribute, new version | 409 `VERSION_CONFLICT`, `CODE_TAKEN`, `LIMIT_REACHED` | A C, audit |
| `PATCH /admin/categories/{id}/attributes/{attributeId}` | ADMIN | V, any of `label`, `position`, `required`, `retired` | 200, new version | 404; 409 `VERSION_CONFLICT`, `LAST_VALUE` | A C, audit |
| `PATCH /admin/categories/{id}/attributes/{attributeId}/values` | ADMIN | V, `add` and `change`, together 1 to 50 entries | 200 all values of this attribute, new version | 404; 400 for an unknown code in `change`; 409 `VERSION_CONFLICT`, `CODE_TAKEN`, `LIMIT_REACHED`, `LAST_VALUE` | A C, audit |

#### Attributes in parts

Until M3-00.2 one `PUT` carried all attributes with all values. At the accepted limits its labels alone need 129,001 bytes, and the complete list up to 774,073 bytes with unescaped text: twelve times the limit of 65,536. So there are three small requests.

| Question | Answer |
|---|---|
| Two admins at once | `version` of the **category** in each request, raised by each. The second gets 409 and nothing of it is stored |
| Half a change | One request is one transaction with one audit entry: all of its up to 50 entries, or none |
| Definitions lost by a forgotten entry | Not possible: what a request does not name stays. There is no replacing and no `DELETE` |
| Retiring | `retired: true` in a `change`; `false` takes it back. Code and type cannot be sent for something that exists |
| More than 50 values | Several requests, each with the version that the last one returned. After each one the attribute is complete and usable, only its list is still shorter |
| A later request fails | What was saved stays. The page shows which values are missing and repeats only those |

The reading side has no such limit. `GET /categories/{id}/attributes` can be large (30 × 100 values), is not compressed today (`gzip_types` in nginx has no JSON), and is measured in M3-07.

### Products of a seller (`catalog`)

All: SELLER, only products of the own shop (otherwise 404), 403 `SHOP_SUSPENDED`.

| Endpoint | Request | Success | Own errors | Tx |
|---|---|---|---|---|
| `GET /seller/products` | `moderationStatus`, `listingStatus`, `q`, page | 200 list | — | — |
| `POST /seller/products` | `name`, `categoryId`, `sku`, `priceVnd` | 201 draft with one variant | 409 `LIMIT_REACHED`, `SKU_TAKEN` | A S C P |
| `GET /seller/products/{id}` | — | 200 complete, last decision with reason | — | — |
| `PUT /seller/products/{id}` | V, name, description, category, attributes, options with values, variants that name values by place | 200 complete, with `materialChange`, `moderationStatus`, `visible` | 409 `VERSION_CONFLICT`, `EDIT_LOCKED_IN_REVIEW`, `OPTIONS_FIXED`, `SKU_TAKEN`, `PRODUCT_ARCHIVED` | A S C P |
| `PATCH /seller/products/{id}/variants/{variantId}` | V, `priceVnd`, `sku`, `active` | 200, never material | 409 `VERSION_CONFLICT`, `SKU_TAKEN` | A S P |
| `POST .../submit` | V | 200 | 409 `PRODUCT_INCOMPLETE` with `errors`, `INVALID_TRANSITION`, `VERSION_CONFLICT` | A S C P |
| `POST .../withdraw`, `/list`, `/unlist`, `/archive` | V | 200 | 409 `PRODUCT_SUSPENDED`, `INVALID_TRANSITION`, `VERSION_CONFLICT` | A S P |
| `POST .../images?version=` | Bytes, `image/jpeg` or `image/png` | 201 image and new version | 400 `IMAGE_NOT_ACCEPTED`, 409 `LIMIT_REACHED`, 413, 415, 429 | A S P |
| `PATCH .../images/{imageId}` | V, `altText`, `optionValueId` | 200 | As `PUT` | A S P |
| `PUT .../images/order` | V, all image IDs | 200 | 400 if one is missing | A S P |
| `DELETE .../images/{imageId}?version=` | — | 200 with the new version | As `PUT` | A S P |

`PUT` holds everything except images, so one save is one transaction and one revision. `POST .../variants` of the old table is not needed. `PATCH` is the quick change of price that never hides a product.

### Review and public (`catalog`)

| Endpoint | Access | Request | Success | Own errors | Tx, audit |
|---|---|---|---|---|---|
| `GET /admin/products` | ADMIN | `moderationStatus`, `shopId`, page | 200, oldest submission first, without archived | — | — |
| `GET /admin/products/{id}` | ADMIN | — | 200 complete, revision, history | 404 | REPEATABLE READ |
| `POST /admin/products/{id}/approve`, `/reject` | ADMIN | R; reject also `reason` | 200 | 409 `REVISION_CONFLICT`, `INVALID_TRANSITION`, `PRODUCT_ARCHIVED`, `OWN_SHOP` | A P, audit |
| `POST /admin/products/{id}/suspend` | ADMIN | `reason` | 200 | 409 `INVALID_TRANSITION` | A P, audit |
| `POST /admin/products/{id}/reinstate` | ADMIN | R, `reason` | 200 | As approve, and 409 `REVIEW_REQUIRED` | A P, audit |
| `GET /products` | PUBLIC | `q`, `category`, `shop`, `minPriceVnd`, `maxPriceVnd`, `sort`, page | 200 list | 400 | — |
| `GET /products/{slug}` | PUBLIC | — | 200 | 404 if not visible | — |
| `GET /media/{imageId}?width=` | PUBLIC, checked inside | 320, 640 or 1280 | 200 `image/jpeg`, 304 | 404 | — |

**Old copies (E7).** `version` or `contentRevision` missing: 400. Old: 409 with the present number. Reasons against `ETag` and `If-Match`: the admin already sends a revision in the body, types and errors are the same everywhere, and nothing between browser and backend compares versions. `DELETE` and the upload have no JSON body, so they carry the number in the address; it is not secret.

New codes: `SHOP_EXISTS`, `SHOP_SUSPENDED` (403), `OWNER_LOCKED`, `OWN_SHOP`, `CATEGORY_DEPTH`, `CATEGORY_NAME_TAKEN`, `CATEGORY_IN_USE`, `LIMIT_REACHED`, `SKU_TAKEN`, `OPTIONS_FIXED`, `CODE_TAKEN`, `LAST_VALUE`, `PRODUCT_INCOMPLETE`, `PRODUCT_ARCHIVED`, `IMAGE_NOT_ACCEPTED` (400); 409 unless noted. Already in the contract: `REVISION_CONFLICT`, `VERSION_CONFLICT`, `REVIEW_REQUIRED`, `PRODUCT_SUSPENDED`, `EDIT_LOCKED_IN_REVIEW`, `INVALID_TRANSITION`.

**New audit names:** `SHOP_APPROVED`, `SHOP_REJECTED`, `SHOP_SUSPENDED`, `SHOP_REINSTATED`, `SHOP_NAME_APPROVED`, `SHOP_NAME_REJECTED`, `CATEGORY_CREATED`, `CATEGORY_CHANGED`, `CATEGORY_DELETED`, `CATEGORY_ATTRIBUTES_CHANGED`, `PRODUCT_APPROVED`, `PRODUCT_REJECTED`, `PRODUCT_SUSPENDED`, `PRODUCT_REINSTATED`; targets SHOP, CATEGORY, PRODUCT. The reason is in the history (E6): there the seller reads it, and one day it can be cleaned under a rule for personal data (OQ-14).

## 14. Limits

**Accepted by the owner on 2027-01-01 (E15).** "Setting" can be changed by configuration, "Schema" needs a migration, "Code" a release. None was measured. A character is a Unicode code point, as `char_length` in PostgreSQL counts; `String.length()` in Java counts an emoji twice.

| # | What | Limit | Checked where | Changed by | State |
|---|---|---|---|---|---|
| L1 | Shops for each account | 1 | Unique key | Schema | Accepted (FR-SEL-01) |
| L2 | Shop name; description | 3–60; 0–1000 characters | Request, database | Schema | Accepted |
| L3 | Reason of a decision | 10–500 characters | Request, database | Schema | Accepted |
| L4 | Category levels; categories in total | 3; 300 | Database; service | Schema; setting | Accepted |
| L5 | Category name; label of an attribute; label of a value | 60; 60; 40 characters | Request, database | Schema | Accepted |
| L6 | Attributes of a category; values of one | 30; 100 | Service | Setting | Accepted |
| L7 | TEXT value; NUMBER value | 100 characters; 0 to 999,999,999.999 | Service | Code | Accepted |
| L8 | Products of a shop, archived ones included | 500 | Service, under the exclusive lock of the shop | **Setting**, default 500 | Accepted |
| L9 | Product name; description | 3–120; 0–4000 characters | Request, database | Schema | Accepted |
| L10 | Options of a product | 2 | Key | Schema | Accepted (FR-CAT-03) |
| L11 | Values of an option; variants of a product | 30; 100 | Service | Setting, only downwards | Accepted |
| L12 | Option name; free-text value; SKU | 30; 40; 40 characters | Request, database | Schema | Accepted |
| L13 | Price | 1 to 1,000,000,000 VND | Request, database | Schema | Accepted |
| L14 | Images of a product; alt text | 8; 200 characters | Service; request, database | Setting; schema | Accepted |
| L15 | One uploaded file | 5 MiB | nginx and backend | Setting | **Accepted (E9)** |
| L16 | Pixels of an image | 16 megapixels, before decoding | Backend | Setting | **Accepted (E9)** |
| L17 | Side of an image | 200–6000 px | Backend | Setting | Accepted |
| L18 | Uploads received at once; decoded at once; waiting | 6; 1; 4, up to 5 seconds | nginx; backend | Setting | Accepted |
| L19 | Uploads of an account | 100 in one hour | PostgreSQL counter | Setting | Accepted |
| L20 | Search words | 1–100 characters, at most 8 words | Request | Code | Accepted |
| L21 | Public list: page size; page number | 24, at most 60; at most 200 | Request | Code | Accepted |
| L22 | `GET /products` | 10 a second for each address, burst 20 | nginx | Setting | Accepted |
| L23 | JSON body | 64 KiB, for all of `/api` | nginx and backend | Setting | Accepted (M2-02, E15) |
| L24 | Lists for sellers and admins: page size | 20, at most 100 | Request | Code | Accepted ([contract](API_CONTRACT.md#lists)) |
| L25 | Values of an attribute in one request | 50 | Request | Code | Accepted (owner, 2027-01-01) |

### Largest JSON bodies

Calculated with a script on 2027-01-01, every field at its limit, compact JSON as a browser writes it. Limit: 65,536 bytes. **Bold** is over it.

| Body | ASCII | Vietnamese, 3 bytes | Emoji, 4 bytes | Emoji escaped, 12 bytes |
|---|---|---|---|---|
| Before: PUT attributes, labels only (3000 x 40) | **129,001** | **369,001** | **489,001** | **1,449,001** |
| Before: PUT attributes, complete list 30 x 100 | **408,673** | **652,273** | **774,073** | **1,748,473** |
| Before: one attribute with 100 values | 13,647 | 21,767 | 25,827 | 58,307 |
| Now: POST attribute with 50 values | 6,131 | 10,251 | 12,311 | 28,791 |
| Now: PATCH attribute | 147 | 267 | 327 | 807 |
| Now: PATCH values, 50 changes | 6,748 | 10,748 | 12,748 | 28,748 |
| Before: PUT product, variants name value IDs | 38,347 | 57,507 | **67,087** | **143,727** |
| Now: PUT product, variants name list places | 31,147 | 50,307 | 59,887 | **136,527** |
| PATCH seller/shop | 1,115 | 3,235 | 4,295 | 12,775 |
| Decision with reason | 540 | 1,540 | 2,040 | 6,040 |

- **The default of 64 KiB stays, without an exception.** Every body that the pages of CUN send fits, because `JSON.stringify` writes letters and emoji unescaped, with at most 4 bytes for a character. The largest is the product with 59,887 bytes.
- **Valid fields, but too large:** JSON also allows `\ud83d\ude00` for one emoji, 12 bytes instead of 4, and any number of spaces. Another client can therefore build a product whose fields are all valid and whose body is too large. The answer is 413 `CONTENT_TOO_LARGE`, before any field is read; nothing is stored. The way out is to send the text unescaped. The page counts the bytes before sending and keeps the input.
- Control characters, except the line break in descriptions, and broken halves of an emoji are refused, because they would be escaped too.
- The margin of the product is about 5 KB. L9, L11 and L12 are therefore not free settings: the application accepts smaller values from the configuration, never larger ones. LI-04 calculates the sizes again from the limits in the code.

## 15. Tests

The rules of [TESTING_STRATEGY.md](TESTING_STRATEGY.md) apply. Levels: U without a database, D PostgreSQL, C parallel transactions on PostgreSQL, B real browser. N = a deliberate fault that must turn the test red.

| ID | Requirement, rule | Invariant to prove | Level | Task | Negative test |
|---|---|---|---|---|---|
| SH-01 | FR-SEL-01 | One shop for each account, 10 applications at once | C | M3-02 | Drop the unique constraint |
| SH-02 | FR-SEL-02, E12 | Every pair of shop states; each row of the table for the own shop, also with a single admin; suspending the own shop still works | D | M3-03, M3-04, M3-10 | Remove the comparison with the owner |
| SH-08 | FR-SEL-02, E5 | Two admins approve the same shop at once, 50 times, also approve against reject, suspend and a new application: one 200, one 409, one role, one history entry; never `40P01` or 500 | C | M3-03 | Lock the owner `FOR SHARE` first |
| SH-03 | FR-SEL-02 | Status, role, products, history and audit together or not at all | D | M3-03 | Audit fails: nothing remains |
| SH-04 | BR-21 | Old application or name cannot be approved; two admins: one wins | C | M3-03, M3-04 | Remove the revision from the condition |
| SH-05 | BR-03 | Every SELLER endpoint: 403 at the next request; a write that began earlier commits before, or is refused | C | M3-03, then each task | Remove the shop lock |
| SH-06 | OQ-17 | Old name public until the approval; slug unchanged | D | M3-04 | — |
| SH-07 | FR-SEL-03 | Page of a shop that is not active: 404 | D | M3-04 | — |
| SE-01 | E4 | Session from before the approval never gets seller rights, also with parallel requests; it stays a customer | D | M3-01 | Use the role without comparing the grant |
| SE-02 | E4 | Login afterwards: new ID, new CSRF token, seller; old ID 401, old token 403; late answers keep the cookie; 12 hours start again | D, B | M3-01, M3-05 | — |
| SE-03 | V5 | Role or grant cannot be read: 500 | D | M3-01 | — |
| SE-04 | M2 rule | Reset, lock or removed role during a write of an admin or seller, in both orders; no deadlock | C | M3-01, M3-10 | Remove the lock on the account |
| SE-05 | E4 | Login and approval held at each step, in all orders: the session equals what its one query saw. Clock of Java set back: no effect | C | M3-01 | Compare times as in M3-00: must fail with the clock set back |
| SE-06 | E4 | Role removed and granted again, version **not** changed on purpose: new grant ID, old session stays without rights | D | M3-01 | Store only "seller: yes" |
| SE-08 | E4 | The grant ID is in no answer, in no OpenAPI schema and in no log, also in errors | D | M3-01 | Put it into `toString` |
| SE-09 | C7 | A session is created in one place: `sellerGrant` is written nowhere else, and the method refuses a session that is not new. A new customer session stores `none`. Password change before, during and after an approval: still a customer, `none` copied; a seller stays a seller | U, C | M3-01 | `renew` reads the grant from the database |
| SE-10 | C7 | Direct SQL as `cun_app`: a grant into a session of M2 **is accepted by PostgreSQL** (known limit), into a new session it is refused by the key, a change by the right. 50 parallel requests with an old session, during an approval: no attribute is added | D, C | M3-01 | `loadContext` adds the missing grant to an open session: must turn SE-01 and SE-10 red |
| SE-11 | E5 | `lockForGrant` by two admins for one owner; two admins who each own a shop and approve each other; against reset, password change and removal of a role. No `40P01`, no waiting for ever. The modes are read from a second connection with `NOWAIT` | C | M3-01 | Owner `FOR SHARE` first: must give `40P01`. IDs in descending order |
| SE-07 | E4 | Suspended, reinstated, password changed: rights as in the table of section 6. `/auth/me` shows those of the session. `cun_app` cannot UPDATE a stored session value | D | M3-01, M3-03 | — |
| MO-01 | E5 | Module table and code agree; `identity.internal` cannot be reached from `catalog`; no cycle | U | M3-01 | Class that uses a repository of `identity` |
| CA-01 | FR-CAT-01 | Fourth level, circle, two moves at once; direct SQL too | C | M3-07 | — |
| CA-03 | FR-CAT-09, E15 | Attributes in parts: two admins, one 409 and nothing of it stored; an entry that is not named stays; a failure at the last of 50 entries stores none; code and type cannot change; the last active value stays | D, C | M3-07 | Treat a missing entry as removed |
| CA-02 | FR-CAT-09 | Table of [section 7](#7-category-attributes-adr-0013), each row; new category without code | D | M3-07, M3-09 | Validator skips one type |
| PR-01 | FR-CAT-03 | Equal combinations, foreign values, SKU twice; direct SQL too | D, C | M3-09 | — |
| PR-02 | NFR-03 | Every seller and image address with the product of another shop: 404 | D | M3-09, M3-11 | Remove the shop from one query |
| PR-03 | E7 | Two tabs, price in one and content in the other, at once and in both orders: one wins, the other gets 409, nothing is lost. The price alone without `version`: 400 | C | M3-09 | Variant does not change the version |
| PR-05 | E8 | Every row of the option table; 0 → 1 and 1 → 2 keep ID, SKU and price; removal refused | D | M3-09 | Allow another value for a variant |
| PR-06 | E11 | `visible` and `shop_active` equal the real state after parallel suspension and creation | C | M3-10 | Do not handle the event |
| PR-04 | BR-15, BR-19 | Every row of the classification; every field is classified | U, D | M3-09 | New field without a class |
| MS-01 to MS-08 | FR-CAT-08, FR-ADM-02 | As in [TESTING_STRATEGY.md](TESTING_STRATEGY.md#moderation-scenarios) | D | M3-10, images M3-11, public pages M3-14 | Three wrong variants of the accepted model check |
| MS-09, MS-10 | BR-14, BR-21 | Same document, without cart and checkout | C | M3-10 | Remove one condition of the update |
| IM-01 | FR-CAT-04 | Every row of "what the API answers"; transparent PNG becomes white; no metadata in the result | D | M3-11 | Trust the `Content-Type` |
| IM-04 | E9 | 5 uploads of the worst files in the container with 1 GB: memory **measured**, no restart, the sixth gets 429 | D | M3-11 | — |
| IM-05 | E9 | WebP with and without transparency, conversion impossible: as in the table | B | M3-12 | — |
| IM-02 | BR-14 | Address of a hidden image: 404 for others, never `public` | D | M3-11 | Delivery without `visible` |
| IM-03 | — | Failed transaction and crash leave no row without a file and no `.part` under a real key; cleaning keeps young files | D | M3-11 | — |
| PU-01 | BR-02, BR-14 | All 16 combinations of the four conditions, on each public read | D | M3-14 | Leave one condition out |
| PU-02 | FR-CAT-06 | Filters together, accents, `%` and `_`, stable pages with equal values | D | M3-14 | No ID in the sorting |
| LI-02 | E15, L8 | Shop with 499 products, one of them archived, 20 requests at once: exactly one 201, 19 times 409, 500 rows. Limit changed by configuration, also below the present number | C | M3-09 | Shop `FOR SHARE` instead: more than 500 |
| LI-03 | E15 | The same for categories (299), attributes (29), values (99), variants (99) and images (7), also with a correct `version` in each request | C | M3-07, M3-09, M3-11 | Count before the lock |
| LI-04 | L23 | Sizes of the table, calculated from the limits in the code; the largest product of the page is accepted by nginx and the backend; the same text escaped: 413, nothing stored | U, D | M3-07, M3-09 | Raise one limit |
| LI-01 | E15 | Each row of section 14: the limit works, one more is refused | D | Task of the row | — |
| PU-03 | NFR-02, E10 | `LIKE` measured with 10,000 products and 50,000 variants. Same number of queries for 1 and 60 results; plans recorded | D | M3-14 | — |
| PR-07 | E13 | Every address that changes or decides on an archived product, except suspending: 409; not in the queue | D | M3-10 | — |
| AU-01 | FR-ADM-05, E6 | Each decision one entry, without text; no reason, name or description in a log | D | M3-03, M3-07, M3-10 | — |
| DB-01 | Least right | Exact list of rights for each new table; M2 starts on the new schema | D | Each migration | — |
| UI-01 | NFR-04, NFR-05 | Axe, keyboard, 320 to 1280 px, all states of a screen | B | Each screen | — |
| UI-02 | ID-20 | Shop suspended, role gained, logout in another tab while a form is open | B | M3-05, M3-12 | — |
| E2E-3 | Journey 3 | Apply, approve, log in again, product with image, review, found by a guest | B | M3-16 | — |

**Milestones.** MS-06, MS-09 and MS-10 have parts for the cart (repeat in **M4**) and for the checkout (repeat in **M5**). M3 may not call them complete.

## 16. Tasks

**Accepted as the plan (E16);** progress is in [TASKS.md](TASKS.md). Each one needs its own brief from the owner. Each task is one pull request with its own review; heavy suites run one after another. Effort is relative: S, M, L. For all: rollback is reverting the pull request, migrations only add and stay; documents, OpenAPI and Learning Guide are updated in the same change.

**Slice A: seller and shop**

| Task | Goal and scope | Main places | Depends on | Accepted when | Effort, risk |
|---|---|---|---|---|---|
| M3-01 | Public API of `identity`: current user, check in the transaction, grant ID, seller rights only from a new login. Lock order. nginx limit for all JSON | `identity`, `common`, `config`, nginx, V9 | E4, E5 | SE-01 to SE-11 without shops, MO-01; lock order and deadlocks on real PostgreSQL; all tests of M2 green; only those change that stated the replaced rules (four values, SELLER at the next request) | M, **high** |
| M3-02 | Table `shop`, application, own shop | `seller`, V10 | M3-01, E1, E2, E6 | SH-01, DB-01 | M, medium |
| M3-03 | Four decisions, role, history, audit, event, guard for suspended shops | `seller`, `audit` | M3-02, E12 | SH-02 to SH-05, SH-08, AU-01; [conditions](#left-for-later-tasks) | M, **high** |
| M3-04 | Profile, review of names, public shop | `seller` | M3-03, E7 | SH-04, SH-06, SH-07 | M, medium |
| M3-05 | SF-17 with password, Seller Center frame, SC-02, SC-10 | `features/seller`, `app` | M3-04, E17 | SE-02, UI-01, UI-02; [conditions](#left-for-later-tasks) | M, medium |
| M3-06 | Admin frame, AD-02 | `features/admin` | M3-05 | UI-01; conflict shown | M, low |

**Slice B: product and moderation**

| Task | Goal and scope | Main places | Depends on | Accepted when | Effort, risk |
|---|---|---|---|---|---|
| M3-07 | Category tree, attributes, values | `catalog`, V11 | M3-03, E3 | CA-01 to CA-03, LI-03, LI-04 | M, medium |
| M3-08 | AD-04 | `features/admin` | M3-06, M3-07 | UI-01 | M, low |
| M3-09 | Product, options, variants, classification, versions | `catalog`, V12 | M3-07, E8, E11 | PR-01 to PR-05, LI-02 to LI-04; generated column, constraints and keys proven with real SQL | **L, high** |
| M3-10 | Moderation, decisions, history, `shop_active` | `catalog` | M3-09, E13 | MS-01 to MS-10 without images, public pages, cart and checkout; PR-06, PR-07 | **L, high** |
| M3-11 | Upload, storage, delivery, cleaning, volume | `catalog`, V13, infrastructure | M3-10, E9 | IM-01 to IM-04, LI-03; memory measured in the container with 1 GB; [checks before delivery](#before-images-are-delivered) | **L, high** |
| M3-12 | SC-03, SC-04 | `features/seller` | M3-05, M3-11 | UI-01, UI-02, IM-05 | **L**, medium |
| M3-13 | AD-03 | `features/admin` | M3-08, M3-11 | UI-01; conflict shown | M, medium |

**Slice C: public catalog and acceptance**

| Task | Goal and scope | Main places | Depends on | Accepted when | Effort, risk |
|---|---|---|---|---|---|
| M3-14 | Public list, search, detail; measurement | `catalog`, V14, nginx | M3-11, E10 | PU-01 to PU-03; plans recorded | M, medium |
| M3-15 | SF-01 to SF-05, header with search and categories | `features/catalog` | M3-14, E14 | UI-01; works without a login | **L**, medium |
| M3-16 | Complete journey, privacy check, report | Tests, documents | All | Every FR of M3 has evidence; open parts of MS named | M, medium |

M3-08 and M3-09 do not depend on each other, nor do M3-12 and M3-13. No new dependency is planned in any task. The accessible library for menus that the design system mentions is not needed: native `<select>`, radio groups, `<dialog>` and buttons are enough for these screens.

## 17. Risks and trade-offs

New risks R-22 to R-26 are in [RISK_REGISTER.md](RISK_REGISTER.md#risks). Accepted with this design:

- Sellers enter their password once more on each device (E4).
- A name or typing error waits for an admin. Nobody is told by email.
- An admin who changes the meaning of a label changes approved products. Only the warning and the audit entry protect.
- `PUT` replaces the whole product: two people cannot edit different parts at once. One shop has one owner, so this is rare.
- An option cannot be removed after the first approval; the way out is a new product.
- Old text of a changed description cannot be shown.

**Not verified:** any SQL, every lock mode and the absence of deadlocks on real PostgreSQL, the quotas with parallel requests, especially moving a branch and the column `visible`; the order of login and approval; all times and sizes; memory and quality of images; the canvas in every browser, Firefox and Safari above all. Each is named in the task that must prove it.
