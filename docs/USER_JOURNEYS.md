# User Journeys

Status: flows follow Accepted requirements; screen details are Proposed. Screen IDs are from
[SCREEN_INVENTORY.md](SCREEN_INVENTORY.md). The system behaviour behind them is in
[diagrams/workflows.md](diagrams/workflows.md).

## 1. Buyer: discover and buy

```mermaid
flowchart LR
    A[Search or browse<br/>SF-01 to SF-03] --> B[Product and variant<br/>SF-04] --> C[Cart by shop<br/>SF-06]
    C --> L{Logged in?}
    L -->|No| M[Login, then return<br/>SF-13] --> D
    L -->|Yes| D[Checkout<br/>SF-07]
    D --> E{Payment}
    E -->|COD| F[Order confirmed, unpaid<br/>SF-08]
    E -->|VNPay| G[Pay on VNPay] --> H[Confirming payment<br/>SF-08]
    H -->|Confirmed| I[Order paid]
    H -->|Failed| J[Try again before deadline] --> G
    H -->|Expired| K[Order cancelled]
    F --> T[Track each shop's parcel<br/>SF-10]
    I --> T
```

The cart needs an account in MVP, so "Add to cart" as a guest opens login and returns to the product with the variant
still selected.

| Moment | Need | Design answer |
|---|---|---|
| Choosing a size | "Is mine available?" | Unavailable sizes are visible but disabled |
| Items from two shops | "Why two shipping fees?" | Grouped by shop with the fee under each |
| Price changes before ordering | Trust | Old and new totals; a new confirmation |
| Returning from VNPay | "Did it work?" | Honest waiting state, never a premature success |
| One shop cancels | "What about the rest?" | Each shop's part has its own status; refund status is shown |

## 2. Buyer: recover a password

Login (SF-13) → forgotten password (SF-15) → neutral message → email → new password (SF-16) → login. An expired or used
link explains itself and offers a new request.

## 3. Seller: open a shop

```mermaid
flowchart LR
    A[Apply<br/>SF-17] --> B[Waiting]
    B -->|Rejected| C[Read reason, correct] --> A
    B -->|Approved| D[Shop profile<br/>SC-02] --> E[Create product<br/>SC-04]
    E --> F[Submit for review]
    F -->|Rejected| G[Read reason, correct] --> F
    F -->|Approved| H[Visible in storefront] --> I[Set stock<br/>SC-05]
```

Stock may be set before or after approval. The editor reminds the seller that a product without stock cannot be bought.
Setting stock is available from M4.

## 4. Seller: daily work

Dashboard (SC-01) → orders to confirm (SC-07) → confirm or cancel with reason (SC-08) → pack → enter carrier and tracking code →
record delivery → for COD, record collection → check settlement (SC-09).

| Moment | Risk | Design answer |
|---|---|---|
| Many orders | Missing one | Tabs by work to do, oldest first, counters |
| Editing an approved product | Product disappears unexpectedly, or is never sent back for review | Warning before saving, "Save and submit", and a visible reminder while it is hidden |
| Lowering stock below reserved | Error is hard to understand | Shows how many units belong to open orders |
| Delivered but cash not recorded | Settlement looks wrong | Listed as an exception with a link to the order |
| Suspension | Confusion | One page with the reason and what happens to open orders (SC-10) |

## 5. Admin: review

Overview (AD-01) → oldest application or product (AD-02, AD-03) → examine details and earlier decisions → approve, or reject with
a reason → next item. If the seller changed the product meanwhile, the decision is refused and the new revision is shown.

## 6. Admin: operate

| Trigger | Path | Result |
|---|---|---|
| Harmful product | AD-03 → suspend with reason | Hidden at once; past orders unchanged |
| Suspended product corrected | AD-03 → review the new revision → approve or reject | Never public before the decision |
| Product suspended by mistake | AD-03 → reinstate with reason | Public again, if its content is unchanged |
| Shop breaks the rules | AD-02 → suspend → AD-06 for open orders | Seller locked out; buyers' orders are finished or cancelled |
| Refund required | AD-07 → refund outside CUN → mark completed | Recorded with actor and time |
| Payment unresolved | AD-07 → ask VNPay again | Result applied through the normal handler |
| Monthly check | AD-08 → review exceptions → report by shop | Balances explained order by order |
| Commission change | AD-09 → enter rate → confirm | New orders only; audit entry |
| "Who did this?" | AD-10 | Actor, action, target and time |
