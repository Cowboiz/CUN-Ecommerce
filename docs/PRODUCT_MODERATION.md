# Product Moderation

Status: detailed design for [ADR-0012](adr/0012-product-moderation.md), **Accepted** by the owner on
2026-12-24, changed on 2027-01-01 by E7, E8, E12 and E13 of M3 ([why](M3_DECISIONS.md)). **Not implemented.** State diagram: [diagrams/workflows.md](diagrams/workflows.md#5-product-moderation).

Three separate questions, three separate answers:

| Question | Answered by | Field |
|---|---|---|
| Is this content allowed? | Admin | `moderation_status` |
| Do I want to sell it now? | Seller | `listing_status` |
| May this shop operate? | Admin | Shop status, copied to `product.shop_active` |

## 1. Visibility invariant

A product is public **only if all four are true**:

1. `moderation_status = APPROVED`
2. `content_revision = approved_content_revision`
3. `listing_status = LISTED`
4. `shop_active = true`

No seller operation can write `APPROVED`, `approved_content_revision` or `shop_active`.

### Enforcement on the server

| Layer | Rule |
|---|---|
| Database | `CHECK (moderation_status <> 'APPROVED' OR approved_content_revision IS NOT DISTINCT FROM content_revision)`: an approved row with unreviewed content cannot be stored |
| Public reads | One predicate in `catalog`, calculated by PostgreSQL as the column `visible` (E11), used by search, category, shop page and product detail. A hidden product returns 404 |
| Buying | Adding to the cart and checkout ask `CatalogApi`, which applies the same predicate |
| Cart | A line whose product is hidden shows a neutral "no longer available" text, never the current name or photo, because those may be unreviewed |
| Images | Served through the backend. The public receives an image only when its product is visible; the owner and admins can always see it. Hidden products use no shared cache |
| Orders | Use their own copies, taken when the product was visible, so later changes do not affect them |

The frontend filters nothing for safety.

### Out of stock

An out-of-stock product **stays visible but cannot be bought**. It shows "Hết hàng", keeps its links working and lets buyers see
other variants. The same applies when all variants are inactive. Stock is not part of visibility: it belongs to `inventory`,
changes often, and `catalog` must not depend on it.

## 2. Change classification

Every seller edit is classified **on the server** by comparing stored and submitted values.

| Change | Class | Reason |
|---|---|---|
| Price | Operational | Changes often; the buyer sees the real price before ordering |
| Stock | Operational | Belongs to another module |
| List or unlist | Operational | The seller's decision |
| Activate or deactivate a variant | Operational | Shows less, or shows reviewed content again |
| SKU | Operational | Restricted to letters, digits, `-` and `_`; never shown to buyers |
| New variant that combines values already in the reviewed product | Operational | No new public text |
| New variant using a new value from a **controlled vocabulary** | Operational | An admin wrote the text |
| Product name | **Material** | Public text |
| Description | **Material** | Public text |
| Category | **Material** | Changes context and required attributes |
| Any category attribute value, controlled or not | **Material** | It is a claim about the product: leather is not polyester |
| Add, replace, remove or reorder images | **Material** | The first image represents the product |
| Link an image to a variant value, or change the link | **Material** | A buyer may choose by that image |
| Image alt text | **Material** | Public text for screen reader users and search engines |
| Add or rename an option, such as "Colour" | **Material** | Public text and meaning |
| Remove an option | **Material** before the first approval. **Refused afterwards** | Two variants could become equal, and later stock and orders would point to another article. Until 2027-01-01 it was allowed with a review (E8) |
| Give an existing variant the value of a **new** option | **Material** | Part of adding the option. Any other change of its values is refused; ID, SKU and price stay |
| Rename an existing option value | **Material** | "Red" to "Blue" changes what was approved, even when both are controlled |
| New **free-text** option value | **Material** | Seller-written public text |
| Anything not in this table | **Material** | Safe default (BR-19) |

- One save with both kinds counts as material.
- Saving identical values changes nothing. Text is compared after trimming and Unicode normalisation (NFC), which matters for Vietnamese.
- Changing a value and changing it back is still two edits. The system counts edits; it does not compare with old content.
- The slug is generated from the name, cannot be edited, and does not change after the first approval.

### Controlled vocabulary

An admin can mark a SELECT attribute of a category as usable for variants, for example standard sizes S, M, L and XL. A
product option then either:

- **uses that vocabulary**: values are chosen from the admin's list, so adding one needs no review; or
- **is free text**: the seller writes the values, so each new one needs review.

The server decides by checking the list, never by a flag sent from the client. Vocabulary labels are edited only by admins and
are audited. A value in use can be retired but not deleted.

## 3. Revision model

| Field | Answers | Set by | Changes when |
|---|---|---|---|
| `version` | Is my copy of this **product** current? | Every write to the product or its options, variants and images, including direct SQL updates | Any change: price, SKU, listing, moderation, shop suspension, material edit. Not stock |
| `content_revision` | Which **content** is this? | The material edit operation only | +1 per saved material edit, including changes in variant values and images |
| `approved_content_revision` | Which content did an admin last approve? | The approve operation only | Set to the reviewed revision. Null before the first approval. Otherwise kept as evidence |

Why one field is not enough:

- **`version` for approvals would be too sensitive.** A shop suspension or listing change during a review would refuse a valid approval.
- **It would also miss changes.** Images, variants and prices are other tables. Changing them does not increase the product's `version`
  by itself, so **every** edit changes the `product` row explicitly, also of one price (E7; until 2027-01-01 only material edits did). `inventory` belongs to another module and never touches it: a change of stock raises neither number.
- Every direct SQL update of `product` also adds 1 to `version`. Otherwise Hibernate, holding an older copy, could write back an old status.

| Who changes the product | Must match | Raises `version` |
|---|---|---|
| Seller: any edit, price, image, listing, submission | `version` of the request | Yes |
| Admin approves, rejects | `contentRevision` of the request, and PENDING_REVIEW | Yes |
| Admin reinstates | `contentRevision`, SUSPENDED, and equal to the approved revision | Yes |
| Admin suspends | APPROVED. No number: it must work on what is public now | Yes |
| System, when a shop is suspended or reinstated | Nothing from a client; the shop is locked | Yes, on every product of the shop |

## 4. State machine

| From | To | Who | Condition |
|---|---|---|---|
| — | DRAFT | Seller | New product, `content_revision = 1` |
| DRAFT, REJECTED | PENDING_REVIEW | Seller | Complete: required attributes, one image, one active variant |
| PENDING_REVIEW | DRAFT | Seller | Withdraw, to continue editing |
| PENDING_REVIEW | APPROVED | Admin | Reviewed revision is still the current one |
| PENDING_REVIEW | REJECTED | Admin | Same condition, and a reason |
| APPROVED | DRAFT | System | A seller saved a material edit. Hidden at once |
| APPROVED | SUSPENDED | Admin | Reason |
| SUSPENDED | APPROVED | Admin | Reinstate: `content_revision = approved_content_revision`, not ARCHIVED, and a reason |
| SUSPENDED | PENDING_REVIEW | Seller | Only if `content_revision` differs from the approved one, and not ARCHIVED |

Every other transition returns 409.

- **Editing:** material edits are refused in PENDING_REVIEW, so the reviewed content stands still. In DRAFT, REJECTED and SUSPENDED they are
  saved without changing the status. Operational changes are allowed in every status, except that a SUSPENDED product cannot be listed.
- **APPROVED → DRAFT instead of straight to review:** text, images and variants are saved in several steps. Submitting automatically after
  the first would lock the seller out of the rest. The editor offers "Save and submit" for the simple case.
- **Suspended and changed:** reinstating returns 409 `REVIEW_REQUIRED`. The seller submits, and an admin reviews the new content.
- **Suspended and unchanged:** the seller cannot send it to review again; only an admin can reinstate it.
- **Archived (E13, 2027-01-01):** ARCHIVED is the end for the content too. Editing, submitting, approving, rejecting and reinstating return 409 `PRODUCT_ARCHIVED`; no address brings the product back. **Suspending an approved one stays possible** (owner, 2027-01-01): `moderation_status` becomes SUSPENDED, `listing_status` stays ARCHIVED, and there is no way out of it.
- **Own products (E12, 2027-01-01):** an admin cannot approve, reject or reinstate products of their own shop: 409 `OWN_SHOP`. Suspending them is allowed; another admin has to reinstate them.
- **Reasons:** the seller reads the reason of a decision, never who the admin was.
- **Listing:** LISTED ↔ UNLISTED, and either → ARCHIVED (final). New products are LISTED, so approval publishes them.

## 5. Concurrency

The `product` row is the single lock for its content. PostgreSQL runs at READ COMMITTED.

### Approve: check and change in one statement

```sql
UPDATE product
   SET moderation_status = 'APPROVED',
       approved_content_revision = content_revision,
       version = version + 1
 WHERE id = :id
   AND moderation_status = 'PENDING_REVIEW'
   AND content_revision = :reviewedRevision;
```

One row: approved; write history and audit in the same transaction. No row: 409, nothing changes, and the admin sees the new content.
Reject and reinstate have the same form. Reinstate also requires `approved_content_revision = content_revision`.

### Material edit: lock first, then change

1. `SELECT ... FOR UPDATE` the product by ID **and shop ID**; check the status and `version`.
2. Compare values and classify.
3. Change text, options, variants and images.
4. In the same transaction: `content_revision + 1`, `version + 1`, and APPROVED → DRAFT.

### Interleavings

| Race | Result |
|---|---|
| Edit commits first, then approve | Status or revision no longer matches: 409 |
| Approve commits first, then edit | The edit sees APPROVED, creates a new revision and hides the product |
| Seller withdraws, edits and resubmits while the admin reads | Revision is higher: 409 |
| Seller withdraws and resubmits without editing | Same revision, same content: approval is valid |
| Two admins decide | The first wins; the second gets 409 |
| Suspend during a material edit | Whichever is second sees the first. Hidden in both orders |
| Checkout during a suspension or edit | Checkout holds a shared lock on its product rows until commit. The order comes completely before the change, or is refused |
| Shop suspended while a product is being created | Creation holds an exclusive lock on the shop row (`FOR NO KEY UPDATE`, also for the limit of products), so the product cannot miss the change to `shop_active` |

### Two easy mistakes

- **Mixed review screen.** Product, images and variants are read by several queries. At READ COMMITTED, an edit between them could show old
  images with the new revision number, and the admin would approve something they never saw. The review query therefore runs in one
  read-only REPEATABLE READ transaction.
- **Replaced image file.** Files are never overwritten. A new image has a new storage key, so reviewed content cannot change behind its revision.

## 6. Authorization and audit

Sellers act only on their own active shop. The product is loaded by ID and session shop ID in the application service, not only checked at the
URL, so internal callers get the same protection. Products of others return 404. Admins cannot edit content, and sellers cannot call
decision operations.

| Action | Who | Reason | Product history | Admin audit log |
|---|---|---|---|---|
| Submit, submit again | Seller (owner, active shop) | — | ✓ | — |
| Withdraw | Seller (owner, active shop) | — | ✓ | — |
| Material edit that hides an approved product | Seller (owner, active shop) | — | ✓ | — |
| List, unlist, archive | Seller (owner, active shop) | — | ✓ | — |
| Approve | Admin | — | ✓ | ✓ |
| Reject | Admin | Required | ✓ | ✓ |
| Suspend | Admin | Required | ✓ | ✓ |
| Reinstate | Admin | Required | ✓ | ✓ |

Each history entry stores actor, time, action, old and new status, `content_revision` and reason. It is written in the same transaction as the
action and cannot be edited through the application. The audit log has the same facts without the reason (E6). Refused attempts go to the application log.

The history records **which revision** was approved, not its full content. Older content cannot be displayed again in MVP.

## 7. MVP limits and future enhancement

**Known disadvantage:** correcting one letter in the name takes the product off sale until an admin approves it. Mitigation: a warning before
saving, "Save and submit", and an oldest-first review queue.

**Future enhancement, not in MVP:** keep the approved revision public while a draft revision is reviewed. It needs versioned text, options and
images, and a comparison screen for admins. The revision numbers above are a first step towards it.
Trigger: reviews regularly take more than a day, or sellers avoid useful corrections (R-14).

**Not covered:** price manipulation after approval. A shop's own name is reviewed, its description is not (OQ-17, E2 of M3; [rules](M3_PLAN.md#5-change-of-the-shop-name-oq-17)).

## 8. How the design was checked

On 2026-12-24 a throwaway script (not part of this repository) explored every reachable state of a **simplified, bounded model**: one
product, at most 4 content revisions, and seller, admin and shop actions in any order. In all 990 states, unreviewed content was never
visible. Three deliberately wrong versions were caught: reinstating without a revision check (with the revision condition also removed
from visibility), approving without checking the reviewed revision, and listing that overrides moderation.

**What this does not show**

- The model was made before the changes of 2027-01-01 (E7, E8, E12, E13) and was not run again. They only refuse more.
- Every action was treated as atomic. The SQL, locks, isolation level and future code are **not** verified.
- More than 4 revisions, two admins at once, checkout, mixed reads on the review screen, images and change classification were not modelled.

This is evidence about the rules, not about an implementation. The planned tests, none of which has been executed, are in
[TESTING_STRATEGY.md](TESTING_STRATEGY.md#moderation-scenarios).
