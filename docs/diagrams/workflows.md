# Workflow Diagrams

Designed behaviour, not implemented; derived from the rules in [REQUIREMENTS.md](../REQUIREMENTS.md#5-business-rules).

## 1. Checkout

```mermaid
sequenceDiagram
    actor U as Customer
    participant O as order
    participant K as catalog and seller
    participant I as inventory
    participant Y as payment
    participant P as PostgreSQL
    U->>O: POST /checkout with Idempotency-Key and expectedTotal
    O->>P: Look up customer and key
    alt Key already used with the same request
        O-->>U: 200 existing order
    else Key already used with a different request
        O-->>U: 409 IDEMPOTENCY_KEY_REUSED
    else New key
        O->>P: Begin
        O->>K: Load current prices and check they can be sold
        O->>O: Split by shop and calculate totals
        alt Total differs
            O-->>U: 409 PRICE_CHANGED, rolled back
        else Total matches
            O->>P: Insert customer order (unique key), seller orders, items
            O->>I: Reserve stock in variant ID order
            alt Any item unavailable
                O-->>U: 409 OUT_OF_STOCK, rolled back
            else All reserved
                opt VNPay
                    O->>Y: Create payment, expires in 15 minutes
                end
                O->>P: Remove purchased cart lines, commit
                O-->>U: 201 order
            end
        end
    end
```

## 2. VNPay payment

Rules and failure cases: [CHECKOUT_AND_PAYMENT.md](../CHECKOUT_AND_PAYMENT.md).

```mermaid
sequenceDiagram
    actor U as Customer
    participant F as Frontend
    participant Y as payment
    participant O as order
    participant V as VNPay sandbox
    F->>Y: POST /payments/{id}/attempts
    Y-->>F: Signed redirect URL with a unique attempt reference
    F->>V: Redirect
    U->>V: Pays
    par Server to server (the only source of truth)
        V->>Y: GET IPN
        Y->>Y: Verify signature, reference and amount
        Y->>Y: Lock payment
        alt Attempt already processed
            Y-->>V: 02
        else Successful payment
            Y->>O: PaymentSucceeded, same transaction
            alt Orders still waiting for payment
                O->>O: Move to PENDING_CONFIRMATION
            else Orders cancelled, or payment already made
                O->>Y: Record refund required
            end
            Y->>Y: Commit
            Y-->>V: 00
        else Failed payment
            Y->>Y: Mark attempt failed, retry allowed
            Y-->>V: 00
        end
    and Browser return (display only)
        V->>F: Redirect to result page
        F->>O: Poll order until the state changes
    end
```

## 3. Seller order states

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: VNPay
    [*] --> PENDING_CONFIRMATION: COD
    PENDING_PAYMENT --> PENDING_CONFIRMATION: payment succeeded
    PENDING_PAYMENT --> CANCELLED: expired, or customer cancels whole order
    PENDING_CONFIRMATION --> CONFIRMED: seller confirms
    PENDING_CONFIRMATION --> CANCELLED: customer, seller or admin
    CONFIRMED --> SHIPPED: seller ships
    CONFIRMED --> CANCELLED: seller or admin
    SHIPPED --> DELIVERED: seller records delivery
    SHIPPED --> DELIVERY_FAILED: seller records failure
    DELIVERED --> [*]
    DELIVERY_FAILED --> [*]
    CANCELLED --> [*]
```

| Transition | Stock | Money |
|---|---|---|
| Created | Reserve | — |
| → CANCELLED | Release reservation once | Refund required if VNPay was paid |
| → SHIPPED | On hand and reserved both decrease | — |
| → DELIVERED | — | VNPay: counts in settlement. COD: still unpaid until collection is recorded |
| → DELIVERY_FAILED | None; the seller restocks manually | Refund required if VNPay was paid |

The customer order has no stored status. The API derives a summary from its seller orders, so the two cannot disagree.

## 4. Shop states

Entering SUSPENDED removes the seller's access to all seller operations and hides the shop's products. An admin cannot approve, reject or reinstate their own shop, but may suspend it ([M3_PLAN.md](../M3_PLAN.md#own-shop-e12)).

```mermaid
stateDiagram-v2
    [*] --> PENDING: customer applies
    PENDING --> ACTIVE: admin approves
    PENDING --> REJECTED: admin rejects
    REJECTED --> PENDING: customer applies again
    ACTIVE --> SUSPENDED: admin suspends
    SUSPENDED --> ACTIVE: admin reinstates
```

## 5. Product moderation

Conditions, revisions and concurrency: [PRODUCT_MODERATION.md](../PRODUCT_MODERATION.md).

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PENDING_REVIEW: seller submits
    PENDING_REVIEW --> DRAFT: seller withdraws
    PENDING_REVIEW --> APPROVED: admin approves the reviewed revision
    PENDING_REVIEW --> REJECTED: admin rejects with reason
    REJECTED --> PENDING_REVIEW: seller resubmits
    APPROVED --> DRAFT: seller saves a material change
    APPROVED --> SUSPENDED: admin suspends with reason
    SUSPENDED --> APPROVED: admin reinstates, content unchanged
    SUSPENDED --> PENDING_REVIEW: seller submits changed content
```

Listing is separate and controlled by the seller. ARCHIVED also ends every edit, submission, approval and reinstatement. An admin can still suspend an approved one; it stays ARCHIVED:

```mermaid
stateDiagram-v2
    [*] --> LISTED
    LISTED --> UNLISTED: seller unlists
    UNLISTED --> LISTED: seller lists, unless SUSPENDED
    LISTED --> ARCHIVED: seller archives
    UNLISTED --> ARCHIVED: seller archives
```

An approval races with an edit:

```mermaid
sequenceDiagram
    actor A as Admin
    actor S as Seller
    participant C as catalog
    A->>C: Open review
    C-->>A: Content, revision 7
    S->>C: Withdraw, edit, submit
    C->>C: Lock product, revision becomes 8
    A->>C: Approve revision 7
    C->>C: Update where status is PENDING_REVIEW and revision is 7
    C-->>A: 409 REVISION_CONFLICT, current revision 8
    A->>C: Review revision 8, then approve it
    C-->>A: Approved
```

## 6. Payment states

```mermaid
stateDiagram-v2
    state "Payment" as P {
        [*] --> PENDING: checkout with VNPay
        PENDING --> PAID: verified success
        PENDING --> EXPIRED: deadline plus grace period
        PENDING --> CANCELLED: customer cancels the order
    }
    state "Payment attempt" as A {
        [*] --> CREATED: redirect prepared
        CREATED --> SUCCEEDED: verified success
        CREATED --> FAILED: verified failure
        CREATED --> UNRESOLVED: no answer for 24 hours
        UNRESOLVED --> SUCCEEDED: verified later
        UNRESOLVED --> FAILED: verified later
    }
    state "Refund" as R {
        [*] --> REQUIRED: money must go back
        REQUIRED --> COMPLETED: admin confirms
    }
```

PAID, EXPIRED and CANCELLED are final. A success after EXPIRED or CANCELLED changes the attempt and creates a refund; it
does not reopen the payment.

## 7. COD money

```mermaid
stateDiagram-v2
    state "Unpaid" as U
    state "Collected" as C
    state "Nothing due" as N
    [*] --> U: order created
    U --> C: collection recorded after DELIVERED
    U --> N: order CANCELLED or DELIVERY_FAILED
```

This is derived from `status` and `cod_collected_at`; it is not a separate column.
