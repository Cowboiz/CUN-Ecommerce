# Requirements

Source of truth for **what** CUN does. Milestone mapping and acceptance criteria live in
[REQUIREMENTS_TRACEABILITY.md](REQUIREMENTS_TRACEABILITY.md); open questions live in
[RISK_REGISTER.md](RISK_REGISTER.md).

## 1. Provenance and status

No earlier requirement document or design for CUN was found when M0 started. The baseline was drafted in M0 and
**accepted by the project owner on 2026-12-24**, together with new business decisions. "Accepted" means approved as
scope; it does not mean implemented.

Changes to the first draft (38 MVP and 9 Post requirements), all caused by the owner's decisions:

| ID | Change | Status |
|---|---|---|
| FR-ID-05 | Password reset moved from Post to MVP; email verification separated into FR-ID-07 (Post) | Accepted |
| FR-CAT-02, FR-ADM-02 | Reworded for moderation before first publication | Accepted |
| FR-CAT-08 | New: product moderation | Accepted |
| FR-PAY-07 | New: COD collection recorded separately from delivery | Accepted |
| FR-CAT-09 | New: category-specific attributes, so the catalog is not tied to fashion | Accepted, wording unchanged (owner, 2027-01-01, OQ-11) |
| FR-SEL-04 | New: seller dashboard | Accepted, wording unchanged (owner, 2027-01-01, OQ-11) |
| FR-ADM-05 | New: audit trail for operators | Accepted, wording unchanged (owner, 2027-01-01, OQ-11) |

Business rules BR-23 to BR-25 were added on 2027-01-01 with the design of M3 ([decisions](M3_DECISIONS.md) E2, E12, E13). FR-CAT-04 has the same text and a new [criterion](REQUIREMENTS_TRACEABILITY.md) (E9).

Current total: **44 MVP, 9 Post**. No accepted requirement was removed.

## 2. Business objectives

1. Customers can discover products from several sellers and buy them in one checkout.
2. Sellers can run a small shop: catalog, stock and order fulfilment.
3. The platform operator controls who sells, what is visible and what commission applies.
4. Stock, order and payment data stay correct under concurrency, retries and partial failure.

The first commercial focus is **Fashion & Lifestyle** (clothing, footwear, accessories). Nothing in the model may assume
that every product is a fashion product.

## 3. Roles

| Role | Description |
|---|---|
| Guest | Unauthenticated visitor; browses and searches |
| Customer | The **Buyer** in business documents and UI text. Registered user; has a cart, addresses and orders |
| Seller | Customer whose shop was approved; manages only their own shop, and only while it is active |
| Admin | Platform operator; created by a controlled bootstrap step, never by public registration |

An account may be both Customer and Seller.

## 4. Functional requirements

Scope: **MVP** or **Post** (after MVP).

### Identity
| ID | Requirement | Scope |
|---|---|---|
| FR-ID-01 | A guest can register with email, password and display name | MVP |
| FR-ID-02 | A user can log in and log out | MVP |
| FR-ID-03 | A user can view and edit their profile and change their password | MVP |
| FR-ID-04 | A customer can manage several delivery addresses and mark one as default | MVP |
| FR-ID-05 | A user can reset a forgotten password through a link sent by email | MVP |
| FR-ID-06 | Social login | Post |
| FR-ID-07 | Email address verification | Post |

### Seller
| ID | Requirement | Scope |
|---|---|---|
| FR-SEL-01 | A customer can apply to open one shop | MVP |
| FR-SEL-02 | An admin can approve, reject (with reason), suspend or reinstate a shop | MVP |
| FR-SEL-03 | Anyone can view an active shop's public page and its products | MVP |
| FR-SEL-04 | A seller sees a dashboard of work to do: orders to confirm and ship, low stock, products rejected or in review | MVP |

### Catalog
| ID | Requirement | Scope |
|---|---|---|
| FR-CAT-01 | An admin can manage a category tree (at most 3 levels) | MVP |
| FR-CAT-02 | A seller can create, edit, submit for review, list, unlist and archive their own products | MVP |
| FR-CAT-03 | A product has 0–2 options (such as size, colour) and at least one variant with its own SKU and price | MVP |
| FR-CAT-04 | A seller can upload and order product images | MVP |
| FR-CAT-05 | Anyone can view a published product with its variants and availability | MVP |
| FR-CAT-06 | Anyone can search by keyword, filter by category, shop and price range, and sort | MVP |
| FR-CAT-07 | Reviews and ratings | Post |
| FR-CAT-08 | A product is public only after an admin approves it; an admin can reject it with a reason; material content changes need a new review | MVP |
| FR-CAT-09 | An admin can define attributes for a category (such as material) and controlled values for variants (such as standard sizes); sellers use them in their products | MVP |

### Inventory
| ID | Requirement | Scope |
|---|---|---|
| FR-INV-01 | A seller can view and adjust stock for their own SKUs, with a reason | MVP |
| FR-INV-02 | Checkout reserves stock; cancellation or payment expiry releases it; shipping deducts it | MVP |
| FR-INV-03 | Every stock change is recorded in an append-only history | MVP |

### Cart
| ID | Requirement | Scope |
|---|---|---|
| FR-CART-01 | A customer can add, change and remove cart items | MVP |
| FR-CART-02 | The cart shows items grouped by shop with current price and availability | MVP |
| FR-CART-03 | Guest cart merged on login | Post |

### Checkout and orders
| ID | Requirement | Scope |
|---|---|---|
| FR-ORD-01 | A customer can check out selected cart items with an address and a payment method | MVP |
| FR-ORD-02 | One checkout creates one customer order split into one seller order per shop | MVP |
| FR-ORD-03 | Repeating the same checkout request never creates a second order | MVP |
| FR-ORD-04 | Checkout stops and informs the customer if the total differs from what they saw | MVP |
| FR-ORD-05 | A customer can view order history and detail, including status history | MVP |
| FR-ORD-06 | A customer can cancel within the limits of BR-08 | MVP |
| FR-ORD-07 | A seller can list their orders and confirm, reject, ship, and record delivery or failed delivery | MVP |
| FR-ORD-08 | Returns and disputes after delivery | Post |
| FR-ORD-09 | Vouchers and promotions | Post |

### Shipping
| ID | Requirement | Scope |
|---|---|---|
| FR-SHP-01 | A flat shipping fee applies to each seller order | MVP |
| FR-SHP-02 | A seller can record carrier name and tracking code when shipping | MVP |
| FR-SHP-03 | Carrier API integration and rate calculation | Post |

### Payment
| ID | Requirement | Scope |
|---|---|---|
| FR-PAY-01 | A customer can choose COD | MVP |
| FR-PAY-02 | A customer can pay through the VNPay sandbox | MVP |
| FR-PAY-03 | A payment result is accepted only from a verified server-to-server message, never from the browser | MVP |
| FR-PAY-04 | A customer can retry payment until the order expires; unpaid orders expire automatically | MVP |
| FR-PAY-05 | Money received for a cancelled order is recorded as a refund to be handled manually by an admin | MVP |
| FR-PAY-06 | Automatic refunds through the gateway | Post |
| FR-PAY-07 | COD collection is recorded after delivery, as its own step; a COD order is never shown as paid before that | MVP |

### Settlement
| ID | Requirement | Scope |
|---|---|---|
| FR-SET-01 | The commission rate is stored on each seller order when it is created | MVP |
| FR-SET-02 | A seller and an admin can view a settlement report for delivered orders | MVP |
| FR-SET-03 | Payout execution | Post |

### Administration
| ID | Requirement | Scope |
|---|---|---|
| FR-ADM-01 | An admin can list users and lock or unlock accounts | MVP |
| FR-ADM-02 | An admin can suspend and reinstate an approved product | MVP |
| FR-ADM-03 | An admin can view all orders and payments and mark refunds as completed | MVP |
| FR-ADM-04 | An admin can change the commission rate and shipping fee for future orders | MVP |
| FR-ADM-05 | An admin can search an audit trail of sensitive actions | MVP |

## 5. Business rules

| ID | Rule |
|---|---|
| BR-01 | Prices are whole Vietnamese đồng (VND) and are greater than zero |
| BR-02 | Only visible products (BR-14) of active shops can be browsed, added to a cart or bought |
| BR-03 | Suspending a shop hides its products, blocks new orders and removes the seller's access to every seller operation at once. The seller sees only the status and reason. An admin finishes open orders: cancels those not shipped, and records delivery and COD collection for those shipped. Buyers keep full access to their orders |
| BR-04 | A seller cannot buy from their own shop |
| BR-05 | Available stock = on hand − reserved, and never falls below zero |
| BR-06 | The server calculates all totals. The client's total is only compared, never trusted |
| BR-07 | Product name, variant label, SKU, unit price, shop name, address and commission rate are copied into the order and never change afterwards |
| BR-08 | Unpaid online order: the customer cancels the whole customer order. After payment, or for COD: each seller order can be cancelled by the customer until the seller confirms it. Between confirmation and shipping only the seller or an admin can cancel |
| BR-09 | An online order must be paid within 15 minutes of checkout. It is cancelled after a further 5 minutes, which lets results in transit arrive. Both are configurable |
| BR-10 | If payment succeeds after the order was cancelled or expired, the order stays cancelled and a refund is recorded |
| BR-11 | Commission = item subtotal × rate, rounded down to whole đồng; shipping is excluded. Calculated once per seller order. The rate is configuration, not a commercial policy |
| BR-12 | COD is simulated: the seller records that the cash was collected, so the seller owes the platform the commission. Real cash handling is undecided (OQ-12) |
| BR-13 | Failed delivery does not restock automatically; the seller restocks after inspecting the goods |
| BR-14 | A product is visible only if it is approved, its current content is exactly the approved content, it is listed by its seller, and its shop is active. The server enforces this |
| BR-15 | A **material** change hides an approved product until an admin approves it again: name, description, category, attributes, images and their order, image alt text, option names, added options, renamed option values, and new free-text option values. **Operational** changes do not: price, stock, SKU, listing, variant activation, and new variants that use reviewed or admin-controlled values. Full list: [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md#2-change-classification) |
| BR-16 | The flat shipping fee is charged **per seller order**, because each shop sends its own parcel. One fee for the whole checkout would need a rule for splitting it after a partial cancellation |
| BR-17 | A seller order counts in settlement only when it is delivered **and** its money is confirmed: VNPay paid, or COD collected |
| BR-18 | A password reset link works once, for 30 minutes; a newer link cancels older ones |
| BR-19 | A kind of change that is not classified counts as material |
| BR-20 | A suspended product can be reinstated directly only if its content has not changed since its last approval; otherwise it needs a new review. A seller cannot list a suspended product |
| BR-21 | An admin decision applies only to the content revision the admin reviewed |
| BR-22 | An out-of-stock product stays visible and cannot be bought |
| BR-23 | A new name of an approved shop is public only after an admin approves it; until then the old name stays. The description changes at once. The address of the shop never changes after its approval |
| BR-24 | An admin cannot approve, reject or reinstate their own shop, its name or its products, also if they are the only admin |
| BR-25 | An archived product cannot be edited, submitted, approved or brought back |

## 6. Main journeys

1. **Buy**: search → product → choose variant → cart → checkout → COD confirmation, or VNPay → result → track order.
2. **Sell**: apply → approved → create product and variants → set stock → submit → approved and visible → confirm order → ship → deliver → record COD collection → view settlement.
3. **Operate**: review shop → moderate products → handle refunds → view reports.

Details: [USER_JOURNEYS.md](USER_JOURNEYS.md). State machines: [diagrams/workflows.md](diagrams/workflows.md).

## 7. Non-functional requirements

Targets are starting points for a portfolio deployment, to be measured in M8.

| ID | Category | Requirement |
|---|---|---|
| NFR-01 | Integrity | No oversell and no duplicate order in the concurrency scenarios of TESTING_STRATEGY |
| NFR-02 | Performance | p95 below 500 ms for catalog reads with 50 concurrent users and 10,000 products on the reference host |
| NFR-03 | Security | Baseline in SECURITY.md; every seller and customer resource is checked for ownership |
| NFR-04 | Accessibility | WCAG 2.2 AA for customer-facing flows |
| NFR-05 | Responsive | Usable from 360 px width upwards |
| NFR-06 | Observability | Structured logs with a request ID, plus health and basic metrics endpoints |
| NFR-07 | Recoverability | Daily database backup and a restore that has actually been rehearsed |
| NFR-08 | Maintainability | Module boundaries verified automatically on each build |
| NFR-09 | Localisation | Vietnamese UI; API error codes are language-neutral |

## 8. External dependencies

| System | Use | Cost |
|---|---|---|
| VNPay sandbox | Online payment simulation. Requires owner registration and an HTTPS IPN URL | No fee known; confirm at registration |
| SMTP server | Password reset email. Mailpit locally; the provider for a public site is undecided (OQ-13) | Free locally; no paid service without approval |

## 9. Excluded from MVP

Real-money payments, payout execution, automatic refunds, carrier integration, vouchers, reviews, chat, returns,
mobile apps, multiple currencies, recommendation features, promotions, and every email except password reset.

## 10. Future capability areas

Not scope. They are listed so that today's design does not block them; the boundary column says what already helps.

| Area | Boundary prepared in MVP |
|---|---|
| More product categories | Category attributes and free option names |
| More payment methods | `PaymentGateway` interface; provider stored on each payment |
| Shipping providers | Fee calculation in one class; carrier and tracking stored per seller order |
| Promotions | Totals calculated in one place on the server and stored per line |
| Reviews | Delivered order items prove a purchase |
| Notifications, analytics | Modules already publish events |
| Advanced search | Search is behind the `catalog` API |
| Caching, background jobs, observability | See the conditions in [TECH_STACK.md](TECH_STACK.md#optional-technologies-not-included) |
