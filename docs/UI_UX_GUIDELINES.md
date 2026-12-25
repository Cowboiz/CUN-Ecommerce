# UI/UX Guidelines

| Part | Status |
|---|---|
| Brand position, three role-specific areas, Light Mode, WCAG 2.2 AA target | Accepted by the owner, 2026-12-24 |
| Navigation, sitemap, behaviour rules and wireframes below | Proposed; validated when the milestone that builds them starts |
| Technical status page `/status` | Layout accepted by the owner, 2026-12-25; built in M1-07. Not a shop screen and not a model for one |
| High-fidelity screens | Do not exist |

Tokens and components: [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md). Screens: [SCREEN_INVENTORY.md](SCREEN_INVENTORY.md).
Journeys: [USER_JOURNEYS.md](USER_JOURNEYS.md).

## 1. Direction

**Modern Premium Marketplace**: black type, generous white space, large product photographs, red only where it means
something. The product is the decoration.

| Do | Avoid |
|---|---|
| Let one large photograph lead a section | Carousels, stacked banners, countdowns |
| Use one clear action per view | Several competing red buttons |
| Separate with space and thin lines | A shadow and a box around everything |
| Write specific text: "Còn 3 sản phẩm" | Invented urgency or false social proof |
| Show the seller on every product | Hiding who is selling |

The design is original. No existing shop is copied. Every photograph has a recorded licence (R-16).

## 2. Three areas, one system

| | Storefront | Seller Center | Admin Portal |
|---|---|---|---|
| Purpose | Discover and buy | Finish daily work | Decide and supervise |
| Density | Spacious | Compact | Compact |
| Navigation | Top header and categories | Sidebar | Sidebar |
| Main element | Photograph | Table with status and filters | Queue, table and detail |
| Device priority | Mobile first | Desktop first, order handling usable on mobile | Desktop first, usable on tablet |
| Tone | Confident, warm | Direct | Neutral |

## 3. Information architecture

```mermaid
flowchart TB
    subgraph S[Storefront]
        home[Home] --> cat[Category]
        home --> search[Search results]
        cat --> pdp[Product detail]
        search --> pdp
        pdp --> shop[Shop page]
        shop --> pdp
        pdp --> cart[Cart]
        cart --> checkout[Checkout]
        checkout --> result[Order result]
        result --> order[Order detail]
        account[Account] --> orders[Orders] --> order
        account --> profile[Profile and addresses]
        account --> apply[Open a shop]
    end
    subgraph C[Seller Center]
        dash[Dashboard] --> prods[Products] --> editor[Product editor]
        dash --> stock[Inventory]
        dash --> sorders[Orders] --> sorder[Order detail]
        dash --> settle[Settlement]
        dash --> shopset[Shop settings]
    end
    subgraph A[Admin Portal]
        over[Overview] --> shops[Shops]
        over --> review[Product review]
        over --> cats[Categories]
        over --> aorders[Orders]
        over --> pays[Payments and refunds]
        over --> users[Users]
        over --> recon[Settlement]
        over --> settings[Settings]
        over --> auditlog[Audit log]
    end
    apply -.->|After approval| dash
```

### Navigation

- **Storefront header:** logo, categories, search, account, cart with item count. On mobile: logo, search and cart, with
  categories and account in a drawer.
- **Seller sidebar:** Dashboard, Orders, Products, Inventory, Settlement, Shop. Counters show waiting work only.
- **Admin sidebar**, grouped: *Review* (Shops, Products), *Operate* (Orders, Payments, Refunds, Settlement), *Manage* (Users,
  Categories, Settings, Audit log).
- Each area shows where the user is: active menu item, page title and, below the first level, a breadcrumb.
- A person with several roles changes area in the account menu.

## 4. Behaviour rules

| Topic | Rule |
|---|---|
| Search and filters | Stored in the URL, so Back, refresh and sharing work |
| Variant selection | Unavailable combinations remain visible but disabled, with the reason. The price changes with the selection |
| Unavailable cart line | Stays visible, is explained (a hidden product shows only neutral text, without its name or photo), and is excluded from the total; checkout is still possible with the rest |
| Price changed at checkout | Show old and new totals and ask again. Never continue silently |
| Order button | Disabled with progress text after the first press; a retry reuses the idempotency key |
| After VNPay | Show "Đang xác nhận thanh toán" until the server confirms. After 60 seconds, explain that the order page will update |
| COD | Always say "Thanh toán khi nhận hàng – chưa thanh toán" until collection is recorded |
| Editing an approved product | Before saving, name the changes that hide the product for review (BR-15) and offer "Lưu và gửi duyệt". Price and stock have their own quick edit that never hides it |
| Changed after approval | Show "Đang ẩn – cần gửi duyệt lại" with a submit button, so that nobody forgets the second step |
| Choosing variant values | Offer the controlled list first; explain that a self-written value needs review |
| Suspended product | Show the reason; the listing switch is disabled. If unchanged: "Chỉ quản trị viên có thể khôi phục". If changed: a submit button |
| Review conflict | Tell the admin the content has changed, load the new revision, and keep nothing pre-approved |
| Out of stock | Keep the product page, mark it "Hết hàng" and disable buying |
| Rejection and suspension | Always show the reason and the next step |
| Destructive actions | Confirm by naming the object and the effect. Suspend, reject and cancel ask for a reason |
| Forgotten password | Same message for every email address |
| Demo notice | The payment step always says that payment is a sandbox simulation |

## 5. UI states

Every screen defines all of these before it is built.

| State | Expected |
|---|---|
| Loading | Skeleton in the shape of the content; no layout jump |
| Empty, first use | What belongs here and one action to begin |
| Empty, filtered | Which filters are active and a way to clear them |
| Partial | Show what loaded; explain the missing part next to it |
| Error | Plain cause, retry button, request ID in small text |
| Success | Confirm near the action; a toast only for minor results |
| No permission | Explain and offer a way out. Suspended sellers see status and reason |
| Not found | Search box and link home |
| Saving | Button busy, form kept. Never lose typed content after an error |

## 6. Responsive strategy

| Range | Storefront | Seller and Admin |
|---|---|---|
| 360–639 px | 2-column product grid, filters in a drawer, fixed purchase bar on product detail | Drawer menu; table rows become cards |
| 640–1023 px | 3 columns | Collapsed sidebar; less important columns hidden |
| 1024 px and above | 4 columns, filters at the side | Full sidebar and table |

Images declare their size and have several widths. Test at 360, 768, 1280 px and at 200% zoom.

## 7. Accessibility requirements

Target: WCAG 2.2 AA. A screen is not done until:

1. All functions work with a keyboard, in a logical order, with visible focus that fixed bars do not cover.
2. Every field has a visible label. Errors are linked to their field and announced; focus goes to the first error.
3. Contrast follows the design system, and nothing depends on colour alone.
4. Product images have useful alternative text supplied by the seller; decorative images are ignored by screen readers.
5. The variant picker is a labelled radio group; selected and unavailable states are announced.
6. Changes to cart, price and payment status are announced politely.
7. Dialogs keep focus inside and return it on closing.
8. Reordering images also works without dragging.
9. Login permits password managers and pasting.

Automated tools find only part of these problems, so each milestone includes a manual keyboard check, and M8 a screen reader check.

## 8. Low-fidelity wireframes

These show priority and grouping, not appearance.

### Product detail, desktop

```text
┌────────────────────────────────────────────────────────────┐
│ CUN      Categories    [ Search                ]   ♙   Cart│
├────────────────────────────────────────────────────────────┤
│ Home / Women / Jackets                                     │
│ ┌──────────────────────────┐  Product name                 │
│ │                          │  Sold by: Shop name  →        │
│ │       Large photo        │  1.250.000 ₫                  │
│ │                          │  Colour  (●) (○) (○)          │
│ │                          │  Size    [S] [M] [L] [XL̶]      │
│ └──────────────────────────┘  3 left                       │
│  [▫] [▫] [▫] [▫]              [-] 1 [+]                     │
│                               [ ADD TO CART ]  ← red       │
│ Description                   Shipping 30.000 ₫ per shop   │
│ Attributes: Material, Fit                                  │
└────────────────────────────────────────────────────────────┘
```

### Checkout, mobile

```text
┌──────────────────────────┐
│ ←  Checkout              │
│ 1 Address        [Change]│
│ 2 Items                  │
│   Shop A   200.000 ₫     │
│     + shipping 30.000 ₫  │
│   Shop B   300.000 ₫     │
│     + shipping 30.000 ₫  │
│ 3 Payment                │
│   (●) Cash on delivery   │
│   (○) VNPay (sandbox)    │
├──────────────────────────┤
│ Total        560.000 ₫   │
│ [      PLACE ORDER      ]│
└──────────────────────────┘
```

### Seller orders

```text
┌───────────┬────────────────────────────────────────────────┐
│ CUN Seller│ Orders                                         │
│ Dashboard │ [To confirm 4] [To ship 2] [Shipped] [All]     │
│ Orders  4 │ [Search code]  [Date ▾]  [Payment ▾]           │
│ Products  │ Code       Items  Total      Payment   Action  │
│ Inventory │ CUN-7K3M   2      230.000 ₫  Paid      Confirm │
│ Settlement│ CUN-9Q2X   1      180.000 ₫  COD       Confirm │
│ Shop      │                                      ‹ 1 2 3 › │
└───────────┴────────────────────────────────────────────────┘
```

### Admin product review

```text
┌───────────┬──────────────────┬─────────────────────────────┐
│ CUN Admin │ Waiting (12)     │ Product name                │
│ Shops   2 │ oldest first     │ Shop A · submitted 2 h ago  │
│ Products12│ ▸ Jacket  Shop A │ Photos  [▫][▫][▫]           │
│ Orders    │   Bag     Shop C │ Description, attributes,    │
│ Payments  │   Shoes   Shop B │ variants, earlier decisions │
│ ...       │                  │ [Approve]  [Reject: reason] │
└───────────┴──────────────────┴─────────────────────────────┘
```

Example amounts are illustrative. Interface text will be Vietnamese.
