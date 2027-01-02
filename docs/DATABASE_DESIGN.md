# Database Design

Status: PostgreSQL and the overall model are **Accepted**; column-level details are finalised by the migration of each
milestone. Since M1-04 the database has its roles and privileges ([section 8](#8-roles-and-privileges)), since M2-01 the tables `user_account` and `user_role`
([details](#user_account-and-user_role)), since M2-02 [`auth_throttle`](#auth_throttle), since M2-03 the [sessions](#sessions), since M2-04 [`audit_log`](#audit_log), since M2-05 [`password_reset_token`](#password_reset_token), since M2-06 [`address`](#address), and since M3-02 [`shop` and `shop_history`](#shop-and-shop_history). All other tables are only designed. ERD: [diagrams/erd.md](diagrams/erd.md).

The other 9 tables of M3 and the migrations V11 to V14 are **Accepted as a design** (owner, 2027-01-01), not created. V9 exists since M3-01, V10 since M3-02. This file names them; columns, constraints, rights and the complete ERD are in [M3_PLAN.md](M3_PLAN.md#8-domain-and-tables) until each migration exists.

## 1. Conventions

| Topic | Rule | Reason |
|---|---|---|
| Primary key | `uuid`, version 7 | Cannot be guessed by counting, and time-ordered, so index inserts stay local. It shows when the row was created, so it is not a secret. Hibernate creates it before the insert (`@UuidGenerator`, `VERSION_7`) |
| Money | `bigint`, whole VND, column suffix `_vnd` | VND has no commonly used minor unit; integers are exact. Never `float` or `double` |
| Rates | `integer` basis points (1% = 100) | Exact |
| Time | `timestamptz`, UTC | One unambiguous instant |
| Enumerations | `text` plus `CHECK` | Easier to change than a PostgreSQL enum |
| Names | `snake_case`, singular tables | `customer_order` also avoids the reserved word `order` |
| Audit | `created_at` everywhere, `updated_at` on changeable rows; actor only where needed (stock, order status, refunds, shop decisions) | Useful evidence without noise |
| Deletion | Archive business data. Delete only cart lines, addresses, rows of product images, empty categories, and options and variants of products that were never approved | Orders keep their own copies |

## 2. Tables

UQ = unique, FK = foreign key.

| Owner | Table | Main columns and constraints |
|---|---|---|
| identity | `user_account` | email, password_hash, display_name, status, security_version. UQ (email), stored in normal form |
| identity | `user_role` | PK (user_id, role); role in CUSTOMER, SELLER, ADMIN. `grant_id` uuid UQ, random for each granted role (V9) |
| identity | `auth_throttle` | PK (scope, key_hash); window_start, attempts. Counts for limits, see below |
| identity | `address` | user_id FK, recipient, phone, province, ward, street, is_default. Partial UQ (user_id) where is_default |
| identity | `password_reset_token` | user_id FK, token_hash UQ, expires_at, used_at, created_at. The token itself is never stored |
| identity | `spring_session`, `spring_session_attributes` | Defined by Spring Session, created through Flyway, see below |
| seller | `shop` | owner_user_id FK UQ, name, slug UQ, description, status, decision_reason, proposed_name, name_review, name_review_reason, review_revision, version |
| seller | `shop_history` | shop_id FK, action, from_status, to_status, review_revision, name, reason, actor_id, created_at. Append-only |
| catalog | `category` | parent_id and parent_level FK together, level 1–3, name, slug UQ, position, version. The key makes a fourth level and a circle impossible |
| catalog | `category_attribute` | category_id FK, code, label, type (TEXT, NUMBER, BOOLEAN, SELECT), required, variant_option, position, retired. UQ (category_id, code) |
| catalog | `category_attribute_value` | PK (category_attribute_id, code), label, position, retired. Never deleted, only retired |
| catalog | `product` | shop_id FK, category_id FK, name, search_name, slug UQ, description, attributes jsonb, moderation_status (DRAFT, PENDING_REVIEW, APPROVED, REJECTED, SUSPENDED), listing_status (LISTED, UNLISTED, ARCHIVED), shop_active, `visible` (calculated, BR-14), min_price_vnd, max_price_vnd, submitted_at, published_at, content_revision ≥ 1, approved_content_revision nullable, version. CHECK approved_content_revision ≤ content_revision; CHECK that an APPROVED row has equal revisions |
| catalog | `product_history` | product_id FK, action, from_status, to_status, content_revision, actor_id, reason, created_at. Moderation and listing. Append-only. Called `product_status_history` until M3 |
| catalog | `product_option` | PK (product_id, position), position 1–2, name, category_attribute_id FK nullable (set when the option uses a controlled vocabulary) |
| catalog | `product_option_value` | (product_id, option_position) FK, code nullable (controlled, FK to the vocabulary), label nullable (free text), position. Either code or label. UQ for each option on code and on lower(label) |
| catalog | `product_variant` | (product_id, shop_id) FK, sku (letters, digits, `-`, `_`), option1_value_id and option2_value_id FK together with product and position, price_vnd > 0, active, position. No own version. UQ (shop_id, sku); UQ NULLS NOT DISTINCT (product_id, option1_value_id, option2_value_id) |
| catalog | `product_image` | product_id FK, option_value_id FK nullable (image for a variant value), storage_key UQ, width, height, alt_text, position. Files are never overwritten |
| inventory | `inventory_item` | variant_id PK FK, on_hand, reserved. CHECK 0 ≤ reserved ≤ on_hand |
| inventory | `stock_movement` | variant_id FK, type, on_hand_delta, reserved_delta, seller_order_id, reason, actor_id. Append-only |
| cart | `cart_item` | PK (user_id, variant_id), quantity > 0 |
| order | `customer_order` | order_code UQ, customer_id FK, payment_method, address snapshot, subtotal_vnd, shipping_vnd, total_vnd, idempotency_key, request_hash. UQ (customer_id, idempotency_key); CHECK total = subtotal + shipping |
| order | `seller_order` | customer_order_id FK, shop_id FK, shop_name, status, subtotal_vnd, shipping_vnd, commission_rate_bps, commission_vnd, carrier, tracking_code, delivered_at, cod_collected_at, cod_collected_by. UQ (customer_order_id, shop_id); CHECK collection only after delivery |
| order | `order_item` | seller_order_id FK, variant_id FK, product_name, variant_label, sku, unit_price_vnd, quantity, line_total_vnd. CHECK line total = price × quantity |
| order | `order_status_history` | seller_order_id FK, from_status, to_status, actor_id, reason. Append-only |
| order | `platform_setting` | Single row: commission_rate_bps, shipping_fee_vnd, updated_by, updated_at |
| payment | `payment` | customer_order_id FK UQ, provider, amount_vnd, status (PENDING, PAID, EXPIRED, CANCELLED), expires_at. Online payments only; COD is recorded on the seller order |
| payment | `payment_attempt` | payment_id FK, gateway_ref UQ, status (CREATED, SUCCEEDED, FAILED, UNRESOLVED), gateway_created_at, gateway_transaction_no, response_code, last_checked_at |
| payment | `refund` | payment_attempt_id FK, seller_order_id FK nullable, amount_vnd > 0, reason, status (REQUIRED, COMPLETED), completed_by, completed_at. UQ NULLS NOT DISTINCT (payment_attempt_id, seller_order_id) |
| audit | `audit_log` | actor_type, actor_id, action, target_type, target_id, details jsonb, correlation_id, created_at. Append-only: the application's database user may only insert and read, see below |

### `user_account` and `user_role`

Implemented by [V2](../backend/src/main/resources/db/migration/V2__create_user_accounts.sql). Every rule below is a named constraint, because the name is what logs and errors still show.

| Column | Rule in the database | Default |
|---|---|---|
| `id` | Version 7 | None; the application sends it |
| `email` | Unique; printable ASCII without spaces, lower case, 1 to 254 characters | None |
| `password_hash` | Has the form `{name}value`; `{noop}` is refused. **Format only**, see below | None |
| `display_name` | 1 to 100 characters | None |
| `status` | ACTIVE, LOCKED | ACTIVE |
| `security_version` | Not negative | 0 |
| `created_at`, `updated_at` | Not null | Now |
| `user_role` | PK (user_id, role); role in CUSTOMER, SELLER, ADMIN; FK to the account; `grant_id` unique and not null ([V9](../backend/src/main/resources/db/migration/V9__identify_role_grants.sql)) | `created_at`: now; `grant_id`: random |

- **`grant_id` is the identity of one granted role, not of the role.** PostgreSQL makes it (`gen_random_uuid()`), also for the rows that existed before V9 and for an application that does not know the column. A role that is removed and granted again gets another one. The rights
  stay: `cun_app` may SELECT and INSERT, never UPDATE or DELETE. Only the grant of SELLER is used ([why](M3_PLAN.md#6-seller-rights-and-sessions)).
- **Rollback of V9:** the application of M2 starts on it and ignores the column. It then takes the role alone as proof, so **every** open session of a seller would be a seller again. Harmless while M2 has no endpoint for sellers; once a shop was approved, go back only [in these steps](DEVELOPMENT_WORKFLOW.md#back-to-a-version-before-m3-01), which end all sessions first. That it starts says nothing about rights. The column itself stays.
- **Email: one rule instead of two.** Until M2-01 this document said UQ `lower(email)`, while [M2_PLAN.md](M2_PLAN.md#3-data) said "stored in lower case, plain UNIQUE". The plan won. With an index on `lower(email)`, two spellings of an address
  could be stored, and every query would have to repeat `lower()`. Now a value that is not normalised is refused, so forgetting it in Java is an error and not a second account. The price: the database does not correct anything;
  the application normalises before it stores (since M2-02).
- **Not checked by the database:** whether an address is valid or exists, whether an account has a role, and whether `security_version` only rises. The last one is protected by using
  only `security_version + 1` in SQL; the entity never writes the column.
- **`password_hash` is not proof of a hash.** The check refuses ordinary text without a prefix and `{noop}`. It accepts `{anything}text`: it knows neither the encoders, nor their parameters, nor whether the value is a correct or strong hash. `PasswordHasher` is responsible for that ([M2_PLAN.md](M2_PLAN.md#12-state)).
- **Written once by Hibernate, changed only by SQL:** `password_hash`, `status`, `security_version` and the rows of `user_role`. Hibernate writes all updatable columns when any of them changed, with the values that it read earlier. Until this was
  excluded, saving a display name brought back an old password hash or unlocked an account. Such SQL also sets `updated_at`.
- The owner accepted the checks for ASCII email, UUID version 7 and the hash format on 2026-12-26.
- `updated_at` is set by Hibernate. A plain SQL `UPDATE` must set it itself.
- Rights of `cun_app`: SELECT, INSERT, and since [V8](../backend/src/main/resources/db/migration/V8__narrow_account_rights.sql) UPDATE only on `display_name`, `password_hash`, `status`, `security_version` and `updated_at`. An account keeps its ID, address and creation whatever the code does. V2 had granted UPDATE on the whole table. Changing the email address later needs a migration with that right.
- No `DELETE` for the application: accounts are locked, not deleted. Removing a role (M3 or later) needs a new grant.

### `auth_throttle`

Implemented by [V3](../backend/src/main/resources/db/migration/V3__create_auth_throttle.sql). One row is one fixed window of one key.

| Column | Rule in the database |
|---|---|
| `scope` | What is limited, 1 to 40 characters: `REGISTRATION_ADDRESS`, `LOGIN_ADDRESS`, `LOGIN_ACCOUNT`, `LOGIN_ACCOUNT_AND_ADDRESS`, `RESET_ADDRESS`, `RESET_ACCOUNT`, `PASSWORD_CHANGE_ACCOUNT` |
| `key_hash` | SHA-256 of the network address, the normalised email, or both; exactly 32 bytes. A pseudonym: somebody with the table could try all IPv4 addresses |
| `window_start` | Time of the first attempt |
| `attempts` | Positive |

- The application may INSERT, UPDATE and DELETE. The rows are temporary; losing them only resets the limits.
- [AttemptCounter](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AttemptCounter.java) counts with one `INSERT ... ON CONFLICT DO UPDATE ... RETURNING`. PostgreSQL locks the row, so parallel attempts get different numbers. Login uses `reserve`, which changes nothing once the limit is reached, and gives an attempt back with one `MERGE`. The condition contains `window_start`, so a late login cannot change the next window. It refuses to run inside a transaction, because a rollback would undo the count.
- There is no index on `window_start`: the hourly jobs read the whole table, which holds about two hours of attempts. Looked at again in M2-03: login adds at most three rows per attempt, nginx lets one address through about 600 times per hour, and one address stops at 100 failures. Measure in M8.

### Sessions

Implemented by [V4](../backend/src/main/resources/db/migration/V4__create_sessions.sql), which contains the unchanged script of Spring Session 4.2.0; a test compares them. The library, not Flyway, decides about the columns: a new version can need a migration.

| Table | Content | The application may |
|---|---|---|
| `spring_session` | ID, times, end. `principal_name` stays empty | SELECT, INSERT, UPDATE, DELETE |
| `spring_session_attributes` | `accountId`, `securityVersion`, `loginTime`, `csrfToken`, `sellerGrant` as Java values | SELECT, INSERT. Deleted by PostgreSQL together with the session. INSERT can also add a **missing** value to a stored session: that no seller grant is added is a rule of the application ([M3](M3_PLAN.md#6-seller-rights-and-sessions)) |

- No foreign key to `user_account`: the library does not know it. A session whose account is missing is refused.
- Rollback: the application of M2-02 starts on this database and ignores both tables ([AccountSchemaTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountSchemaTests.java)). Dropping them only logs everybody out.

### `audit_log`

Implemented by [V5](../backend/src/main/resources/db/migration/V5__create_audit_log.sql). Only [AuditLog](../backend/src/main/java/com/cun/ecommerce/audit/internal/AuditLog.java) writes it, always in the transaction of the action.

| Column | Content |
|---|---|
| `id`, `created_at` | Set by the database. The application has no right to write them, so it cannot backdate an entry. `created_at` is the start of the transaction |
| `actor_type`, `actor_id` | `ACCOUNT` with its ID, or `COMMAND` without one (owner, 2026-12-27). A constraint refuses an account without ID |
| `action`, `target_type`, `target_id` | Fixed names and an ID. A new name needs a migration |
| `details` | JSON object with the values that one kind of event has, such as `{"role": "ADMIN"}`; often empty |
| `correlation_id` | `uuid` that the server creates for each request ([RequestIdFilter](../backend/src/main/java/com/cun/ecommerce/common/RequestIdFilter.java)), also in every log line of the request. Empty for a command. Not the request ID of the API: a client can choose that one and write a phone number into it, and nothing can be deleted here |

- No foreign key: entries must not depend on other rows, and `target_id` will name rows of many tables.
- Rights of `cun_app`: SELECT, and INSERT only on the columns that it may set.
- Never an email address, name, phone number, IP address or text from a request ([SECURITY.md](SECURITY.md#5-security-logging)).
- Rollback: the application of M2-03 starts on this database and ignores the table ([AccountSchemaTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountSchemaTests.java)). Never drop it once it has real entries.

### `password_reset_token`

Implemented by [V6](../backend/src/main/resources/db/migration/V6__create_password_reset_token.sql). Only [PasswordResetTokens](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/PasswordResetTokens.java) uses it.

| Column | Rule in the database |
|---|---|
| `user_id` | The account. Foreign key |
| `token_hash` | SHA-256 of the token, exactly 32 bytes, unique. Not a password hash: 256 random bits cannot be guessed, so slowness would add nothing |
| `expires_at` | After `created_at`. The application sets 30 minutes, with the clock of the database |
| `used_at` | Empty until somebody uses the link |

- An account has at most one open link. The lock of its row in `user_account` guarantees this, not an index: every change of links takes that lock first.
- `used_at` and the last comparison with `expires_at` use `clock_timestamp()`. `now()` is the start of the transaction, before it waited for the lock.
- Rights of `cun_app`: SELECT, INSERT on three columns, UPDATE only on `used_at`, DELETE. So a stored token can never be exchanged or made longer.
- An hourly job deletes expired rows, used or not.
- Rollback: the application of M2-04 starts on this database and ignores the table ([AccountSchemaTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountSchemaTests.java)). Dropping it only ends open links.

### `address`

Implemented by [V7](../backend/src/main/resources/db/migration/V7__create_address.sql). Only [Addresses](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/Addresses.java) uses it. Meaning of the fields: [M2_PLAN.md](M2_PLAN.md#8-delivery-address), accepted 2026-12-28.

| Column | Rule in the database |
|---|---|
| `id`, `created_at` | Set by the database; version 7 |
| `user_id` | The owner. Foreign key, never changes |
| `recipient`, `province`, `ward` | 1 to 100 characters |
| `street` | 1 to 200 characters |
| `phone` | Only the stored form: `0` and 9 digits for a mobile, `02` and 9 digits for a fixed line |
| `is_default` | At most one per owner: unique index only over the rows with `true` |

- The index refuses a second default at once, not at the end of the transaction. So the old default is always taken away first, in the same transaction.
- The limit of 20 is not in the database: a constraint cannot count rows. The lock of the account makes the count in Java safe.
- Rights of `cun_app`: SELECT, DELETE, INSERT and UPDATE only on the columns it needs. It cannot give an address to somebody else.
- Orders (M5) copy the address. They never point to this table, because here it can be changed and deleted.
- Rollback: the application of M2-05 starts on this database and ignores the table ([AccountSchemaTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountSchemaTests.java)). Dropping it loses the addresses of the users.

### `shop` and `shop_history`

Implemented by [V10](../backend/src/main/resources/db/migration/V10__create_shops.sql). Only `Shops` in the module `seller` uses them. Columns: [M3_PLAN.md](M3_PLAN.md#tables). What the database itself refuses:

| Rule | How |
|---|---|
| Second shop of an account, in every state | `shop_owner_user_id_key`. The last protection when one account applies several times at once |
| Two shops with one slug; another form than `tiem-may-an` or more than 60 characters | `shop_slug_key`, `shop_slug_form` |
| Name, description or reason outside the limits L2 and L3, in characters, not bytes | `char_length` |
| Rejected or suspended without a reason; waiting with one | `shop_decision_reason_fits`. An active shop may have one: that of the reinstatement |
| Proposed name without its state, or the other way round; rejected name without a reason | `shop_name_review_complete`, `shop_name_review_reason_fits` |
| History of a transition that [section 4](M3_PLAN.md#4-shop-lifecycle) does not know, or with a reason in the wrong place | `shop_history_transition`, `shop_history_reason_fits` |

- **The database does not check that `shop` and the last row of its history agree.** The service writes both in one transaction.
- Rights of `cun_app` on `shop`: SELECT, INSERT of owner, slug, name and description, UPDATE without ID, owner, slug and creation. So each new shop waits with revision 1, whatever the code does. Nothing can be deleted.
- Rights on `shop_history`: SELECT and INSERT without ID and time, as for `audit_log`.
- V10 also teaches `audit_log` the six decisions about shops and the target `SHOP`. Nothing writes them before M3-03: an application is no decision and is only in `shop_history`.
- Rollback: the applications of M3-01 and M2 run on V10 and ignore both tables ([tried](M3_PLAN.md#results-of-m3-02)). Never drop them once a real account has applied.

### Registration

[AccountInsertionImpl](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AccountInsertionImpl.java) writes account and role in one transaction, with `ON CONFLICT ON CONSTRAINT user_account_email_key DO NOTHING RETURNING id`. No row means "email taken". Every other violated constraint stays an error.
The database creates this ID with `uuidv7()`, because Hibernate cannot express the statement; the form is the same.

### Notes on the other tables

- A missing `inventory_item` row means zero stock. The first adjustment creates it.
- `product_variant.shop_id` and `product.shop_active` are deliberate copies: the first makes the SKU rule enforceable;
  the second lets search hide suspended shops without querying the `seller` module.
- **Fashion is data, not schema.** Size and colour are values of `product_option`; material or fit are category attributes.
  No column is named after a fashion property. Attributes in `jsonb` are validated against `category_attribute` by the
  application. Filtering by attribute is not in MVP; it would need a GIN index ([ADR-0013](adr/0013-category-attributes.md)).
- Visibility (BR-14) and the three revision fields are defined in [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md). The CHECK
  on revisions means that an index condition does not need to repeat the comparison.
- COD columns on `seller_order` allow one full collection per seller order. Partial collection would need its own table.
- `refund.seller_order_id` is null when a whole payment must be returned (late or duplicate payment).
- `option2_value_id` can be set only when a second option exists: the foreign key includes the position of the option ([M3_PLAN.md](M3_PLAN.md#foreign-keys-with-a-helper-column)).

## 3. Data ownership

Only the owning module reads or writes its tables. Foreign keys across modules are allowed because integrity in one
database is worth more now than easier extraction later.

## 4. Indexes

Unique constraints already create indexes. In addition:

| Index | Serves |
|---|---|
| `product (category_id, published_at desc, id)` and similar ones, where `visible` | Public pages. Chosen from measured plans in M3-14 (V14) |
| `product (shop_id, updated_at)` | Seller product list |
| `product (submitted_at)` where PENDING_REVIEW | Admin review queue, oldest first |
| `product_variant (product_id)` | Detail page, price filter |
| None for keyword search | `LIKE` on `search_name` is measured first; `pg_trgm` only as a later decision (E10 of M3) |
| `customer_order (customer_id, created_at desc)` | Order history |
| `seller_order (shop_id, status, created_at desc)` | Seller order list |
| `payment (expires_at)` where status is PENDING | Expiry job |
| `payment_attempt (created_at)` where CREATED | Recovery job |
| `password_reset_token (user_id)` | Ending all links of an account |
| `audit_log (created_at)`, `audit_log (target_type, target_id)` | Audit search |
| `stock_movement (variant_id, created_at)` | Stock history |
| Foreign keys that are joined and not covered above | Joins and deletes |

Confirm each one with `EXPLAIN ANALYZE` on realistic data before adding more.

## 5. Transactions and concurrency

Isolation level: PostgreSQL's default, READ COMMITTED, plus explicit protection below.

### Integrity risks

| Risk | Protection |
|---|---|
| Price changes after viewing the cart | Server recalculates and compares with `expectedTotal`; mismatch returns 409 |
| Product edits altering old orders | Snapshot columns on order tables |
| Two customers buy the last unit | Atomic conditional update (below) and CHECK constraint |
| Same checkout sent twice | UQ (customer_id, idempotency_key). The losing request rolls back and returns the existing order |
| Same key with different content | `request_hash` differs: 409 |
| Two status changes at once | Lock the seller order, then check the current status |
| Stock released twice | Release happens in the same transaction as the transition to CANCELLED, which can succeed only once |
| IPN repeated | Attempt status is checked while holding the payment lock |
| IPN and expiry at the same time | Both lock the same payment row; the second sees the first's result |
| Payment after cancellation, or two successful attempts | A refund row, protected by its unique constraint |
| IPN never arrives | Recovery job asks VNPay ([CHECKOUT_AND_PAYMENT.md](CHECKOUT_AND_PAYMENT.md#5-delayed-and-lost-results)) |
| Two edits of one product, also of a single price | Optimistic locking through the one `version` of the product |
| Content changes during a review | Conditional update on the reviewed `content_revision` ([PRODUCT_MODERATION.md](PRODUCT_MODERATION.md#5-concurrency)) |
| Product suspended or edited during checkout | Checkout holds `FOR SHARE` on its product rows until commit |
| One reset link used twice | Under the lock of the account: `UPDATE ... SET used_at = clock_timestamp() WHERE token_hash = ? AND user_id = ? AND used_at IS NULL AND expires_at > clock_timestamp()`; one row means success |
| Two commands for the first admin | `pg_advisory_xact_lock` before the question whether an admin exists. There is no row to lock yet |
| COD collected twice | Update only where `cod_collected_at` is null |
| Commission rate changed during checkout | Read once in the transaction and stored on each seller order |

### Reserving stock

```sql
UPDATE inventory_item
   SET reserved = reserved + :quantity
 WHERE variant_id = :variantId
   AND on_hand - reserved >= :quantity;
```

One updated row means success; zero means out of stock. The check and the change are one statement, so no other
transaction can act between them. Reading in Java and then saving would allow an oversell.

### Lock order

Every transaction takes locks in this order, which prevents deadlocks between them:

1. `user_account`, ascending ID (added for M3, E5)
2. `payment` (if the order uses VNPay)
3. `seller_order`, ascending ID
4. `shop`
5. The tree of categories, one advisory lock (added for M3)
6. `category` (added for M3)
7. `product`, ascending ID
8. `inventory_item`, ascending variant ID

**A row is locked once, in the strongest mode that the transaction will need.** Taking `FOR SHARE` first and more later deadlocks as soon as two transactions do it. A count that decides about an insert needs an exclusive lock before it: `FOR SHARE` lets both count.

Kinds of locks in M3: [M3_PLAN.md](M3_PLAN.md#10-transactions-and-locks). The order is a design; M3-01 tested the accounts alone; the application for a shop (M3-02) is the first code that locks in two modules, account before shop.

Bulk changes, such as hiding all products of a suspended shop, first lock the rows with `SELECT ... ORDER BY id FOR UPDATE`, because an
`UPDATE` alone does not guarantee an order.

### Boundaries

Order and payment transactions T1–T7 are listed in
[CHECKOUT_AND_PAYMENT.md](CHECKOUT_AND_PAYMENT.md#2-local-transactions). Others:

| Use case | In one transaction |
|---|---|
| Decide on a shop or its name | Shop, `shop_active` on its products if the status changes, role SELLER at an approval, history with the reason, audit entry |
| Decide on a product | Moderation status, approved revision, history, audit entry |
| Material edit | Product row, options, values, images, `content_revision`, history if the product becomes hidden |
| Reset password | Lock of the account, token use, password, `security_version` + 1, end of other links, audit entry. Session rows stay; the next request of each finds the old version and deletes its row ([M2_PLAN.md](M2_PLAN.md#4-sessions-and-authorization)) |
| First admin | Advisory lock, lock of the account, role, `security_version` + 1, end of open links, audit entry |

## 6. Migrations

- Flyway SQL files `V<number>__<description>.sql`, one sequence for the whole application. Merged files are never edited.
- A migration that creates a table also grants the application exactly the writes it needs (section 8).
- Hibernate uses `ddl-auto=validate` and never changes the schema.
- CI runs all migrations on an empty PostgreSQL container.
- Prefer forward fixes. For breaking changes: add, copy data, switch code, remove in a later release.
- Demo data is kept apart from schema migrations and is never loaded in production.

## 7. Unresolved

| Decision | Current proposal | Decide by |
|---|---|---|
| More than 2 options per product | Two is enough for fashion. A third can be added as another nullable column when a new category needs it | When such a category is approved |
| Search relevance | `LIKE` without accents (E10); `pg_trgm` if the measurement asks for it | M3-14 |
| Commission and shipping values | Set from configuration at first start, then by an admin; no default in code | Development examples in M5; real values in M9 |
| Retention of personal data | Not defined | M9 (OQ-14) |

## 8. Roles and privileges

All CUN objects are in schema `cun`. The roles and the schema are created once by
[create-roles.sh](../infrastructure/postgres/create-roles.sh); everything after that is a Flyway migration.

| | `cun_admin` | `cun_migration` | `cun_app` |
|---|---|---|---|
| Purpose | First setup of the container | Flyway | Running application |
| Superuser | Yes | No | No |
| Connect | Everywhere | Database `cun` | Database `cun` |
| Schema `cun` | — | Owner | Use only |
| Create, change, drop objects | — | In `cun` | No, not even temporary tables |
| Read tables | — | Yes, as owner | Yes, by default |
| Write tables | — | Yes, as owner | Only what a migration grants |
| `flyway_schema_history` | — | Owner | No access |
| Execute new functions | — | Yes, as owner | Only what a migration grants |
| Schema `public` | — | No access | No access |

Rules for migrations:

- Default privileges work only for objects created by `cun_migration`. Never create objects as `cun_admin`.
- Reading is the only default. Grant writes for each table, for example `GRANT INSERT, UPDATE (name) ON shop TO cun_app`: UPDATE names its columns when some of them never change. A forgotten grant fails
  at once; a grant that is too wide would never be noticed.
- To narrow a right on a table, revoke it on the table and grant the columns again. `REVOKE UPDATE (column)` has no effect while the right on the table exists.
- Append-only tables (`audit_log`, `stock_movement`, the history tables) get `GRANT INSERT` and nothing more besides the reading by default. `audit_log` gets it only for the columns that the application may set.
- An extension such as `pg_trgm` (M3) needs `CREATE` on the database, which `cun_migration` does not have. Decide then between a grant and a
  step in the first setup.

**These privileges do not separate modules.** All modules share `cun_app`, so the database cannot stop `order` from reading a table of
`catalog`. That rule (section 3) is protected by review and by keeping repositories internal; the module check does not read SQL.

The running application also knows the migration password, because it runs Flyway at startup. This protects against SQL injection and
programming errors, which use the `cun_app` connection, but not against someone who controls the process. M9 decides whether deployment
runs the migrations as a separate step.

A comment `cun-test:<identifier>` on a database marks the temporary database of one test run. Never set it on any other database.

Text is compared by code point (`C.UTF-8`, built into PostgreSQL), so an operating system update cannot damage indexes. Lists in Vietnamese
alphabetical order need an explicit ICU collation in the query.
