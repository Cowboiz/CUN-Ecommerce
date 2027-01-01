# Screen Inventory

Status: the list of screens follows the owner's direction of 2026-12-24. Routes and content are **Proposed**; screens
without a note here are neither designed in detail nor built. M1-07 has plain not-found and error pages (part of SF-18) and a technical page `/status`, to which `/` leads until SF-01 exists. SF-11 to SF-16 have an accepted [detailed design](design/M2_SCREENS.md) and are built. For M3 the **scope of 13 screens is accepted** (owner, 2027-01-01); their [detailed design](design/M3_SCREENS.md) is **Proposed** and approved before each screen is built. States every screen needs are in
[UI_UX_GUIDELINES.md](UI_UX_GUIDELINES.md#5-ui-states).

## Storefront

| ID | Screen | Route | Main content | Requirements | Milestone |
|---|---|---|---|---|---|
| SF-01 | Home | `/` | Categories, newest products. No promotions. The editorial image comes later, with a licence (E14 of M3, 2027-01-01) | FR-CAT-01, FR-CAT-06 | M3 |
| SF-02 | Category | `/c/:slug` | Subcategories, filters, product grid | FR-CAT-06 | M3 |
| SF-03 | Search results | `/search` | Query, filters, sort, grid | FR-CAT-06 | M3 |
| SF-04 | Product detail | `/p/:slug` | Gallery, variant picker, price, stock, seller, attributes | FR-CAT-03, FR-CAT-05, FR-CAT-09 | M3, cart button M4 |
| SF-05 | Shop page | `/shop/:slug` | Shop profile and products | FR-SEL-03 | M3 |
| SF-06 | Cart | `/cart` | Lines by shop, availability, selection, total | FR-CART-01, FR-CART-02 | M4 |
| SF-07 | Checkout | `/checkout` | Address, items by shop, shipping, payment, total | FR-ORD-01, FR-ORD-02, FR-ORD-04, FR-SHP-01, FR-PAY-01 | M5 |
| SF-08 | Order result | `/checkout/result/:orderId` | Confirmation; waiting, paid, failed and expired payment | FR-ORD-01, FR-PAY-02, FR-PAY-04 | M5, payment M6 |
| SF-09 | Order history | `/account/orders` | Orders and summary status | FR-ORD-05 | M5 |
| SF-10 | Order detail | `/account/orders/:id` | Timeline and tracking per shop, cancel, pay again | FR-ORD-05, FR-ORD-06, FR-SHP-02, FR-PAY-04, FR-PAY-07 | M5, payment M6 |
| SF-11 | Profile | `/account/profile` | Name, password | FR-ID-03 | M2 |
| SF-12 | Addresses | `/account/addresses` | List, form, default | FR-ID-04 | M2 |
| SF-13 | Login | `/login` | Email, password; returns to the previous page | FR-ID-02 | M2 |
| SF-14 | Register | `/register` | Name, email, password | FR-ID-01 | M2 |
| SF-15 | Forgotten password | `/forgot-password` | Email, neutral confirmation | FR-ID-05 | M2 |
| SF-16 | New password | `/reset-password` | New password; invalid or expired link | FR-ID-05 | M2 |
| SF-17 | Open a shop | `/account/shop-application` | Form, waiting, rejected with reason, approved | FR-SEL-01 | M3 |
| SF-18 | Not found, error, no permission | — | Explanation and way out | NFR-04 | M1 |

## Seller Center

| ID | Screen | Route | Main content | Requirements | Milestone |
|---|---|---|---|---|---|
| SC-01 | Dashboard | `/seller` | Orders to confirm and ship, low stock, rejected products | FR-SEL-04 | M7 |
| SC-02 | Shop settings | `/seller/shop` | Public profile | FR-SEL-01, FR-SEL-03 | M3 |
| SC-03 | Products | `/seller/products` | Table with moderation and listing status | FR-CAT-02, FR-CAT-08 | M3 |
| SC-04 | Product editor | `/seller/products/:id` | Details, attributes, options and variants, SKU, price, images with alt text, review reason, effect of each change, save and submit | FR-CAT-02, FR-CAT-03, FR-CAT-04, FR-CAT-08, FR-CAT-09 | M3 |
| SC-05 | Inventory | `/seller/inventory` | On hand, reserved, available; adjust with reason | FR-INV-01 | M4 |
| SC-06 | Stock history | `/seller/inventory/:variantId` | Movements | FR-INV-03 | M4 |
| SC-07 | Orders | `/seller/orders` | Tabs by work to do, filters | FR-ORD-07 | M5 |
| SC-08 | Order detail | `/seller/orders/:id` | Items, address, actions, COD collection | FR-ORD-07, FR-SHP-02, FR-PAY-07 | M5 |
| SC-09 | Settlement | `/seller/settlement` | Period, orders, commission, balance, exceptions | FR-SET-02 | M7 |
| SC-10 | Shop suspended | `/seller/*` | Reason and what happens to open orders | FR-SEL-02 | M3 |

Until M7, `/seller` opens the product or order list.

## Admin Portal

| ID | Screen | Route | Main content | Requirements | Milestone |
|---|---|---|---|---|---|
| AD-01 | Overview | `/admin` | Counts of waiting work, linked to each queue | FR-SEL-02, FR-CAT-08, FR-ADM-03 | M7 |
| AD-02 | Shops | `/admin/shops` | Applications and shops; approve, reject, suspend, reinstate | FR-SEL-02 | M3 |
| AD-03 | Product review | `/admin/products` | Queue, full detail with revision and alt text, decision with reason, conflict notice, suspend, reinstate, history | FR-CAT-08, FR-ADM-02 | M3 |
| AD-04 | Categories | `/admin/categories` | Tree, attribute definitions, controlled variant values | FR-CAT-01, FR-CAT-09 | M3 |
| AD-05 | Users | `/admin/users` | Search, lock, unlock | FR-ADM-01 | M7 |
| AD-06 | Orders | `/admin/orders` | All orders; actions for suspended shops | FR-ADM-03 | M7; suspended-shop actions M5 |
| AD-07 | Payments and refunds | `/admin/payments` | Attempts, unresolved results, refunds to complete | FR-ADM-03, FR-PAY-05 | M7 |
| AD-08 | Settlement | `/admin/settlement` | Report by shop and exceptions | FR-SET-02 | M7 |
| AD-09 | Settings | `/admin/settings` | Commission rate, shipping fee, change history | FR-ADM-04 | M7 |
| AD-10 | Audit log | `/admin/audit-log` | Filters, entry detail | FR-ADM-05 | M7 |

## Requirements without a screen

FR-INV-02, FR-ORD-03, FR-PAY-03 and FR-SET-01 are server behaviour. Their effects appear on the screens above.

## Totals

18 storefront, 10 Seller Center, 10 Admin.
