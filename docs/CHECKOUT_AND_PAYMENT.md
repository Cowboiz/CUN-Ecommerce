# Checkout and Payment Architecture

Status: design reviewed on 2026-12-24, **not implemented**. State diagrams are in
[diagrams/workflows.md](diagrams/workflows.md), tables and lock order in [DATABASE_DESIGN.md](DATABASE_DESIGN.md).

## 1. The central rule: two kinds of consistency

| | Inside PostgreSQL | Between CUN and VNPay |
|---|---|---|
| What | Orders, stock reservations, payment records | Has the customer's bank paid? |
| Guarantee | ACID: everything commits or nothing does | None. Messages can be late, repeated or lost |
| Tool | One local transaction | Signed messages, idempotent handling, asking again, refund records |

**No transaction spans both systems.** VNPay cannot roll back when our commit fails, and we cannot roll back when a
payment fails. So:

1. Never call VNPay while a database transaction is open.
2. Record our intention first (`payment_attempt`), then send the customer to VNPay.
3. Treat each result as new information, applied in its own local transaction.
4. Every combination of "VNPay says" and "we have" needs a defined outcome (section 4).

The modular monolith makes the left column simple: `order`, `inventory` and `payment` share one database, and
`PaymentSucceeded` is handled synchronously in the transaction that records the payment. No message broker, saga
framework or outbox is needed for MVP.

## 2. Local transactions

| # | Transaction | Changes | If it fails |
|---|---|---|---|
| T1 | Checkout | Customer order, seller orders, items, history, stock reservation, payment (VNPay only), cart cleanup. Holds a shared lock on the products, so none can be suspended or edited halfway | Nothing exists; safe to retry with the same key |
| T2 | Start an attempt | Lock payment, check PENDING and not past its deadline, insert attempt | No redirect; try again |
| — | *Customer pays on VNPay, outside any transaction* | | |
| T3 | Apply a verified result | Attempt, payment, seller orders, or refund records | Answer `99`; VNPay sends it again |
| T4 | Expire one payment | Payment, seller orders, stock release | Next job run repeats it |
| T5 | Cancel | Seller order(s), stock release; payment or refund record | Nothing changed |
| T6 | Ship | Seller order, stock deduction | Nothing changed |
| T7 | Record COD collection | `cod_collected_at` and actor | Nothing changed |

T3 answers `00` **only after the commit**. Answering earlier could tell VNPay to stop although nothing was saved.

## 3. Applying a result

Results arrive in two ways and go through **the same handler**: the IPN, and the answer to a question we ask VNPay
(section 5). Steps:

1. Verify the HMAC-SHA512 signature over the received parameters. Invalid: stop, answer `97`, log.
2. Find the attempt by `vnp_TxnRef`. Unknown: `01`.
3. Compare the amount (received value ÷ 100). Different: `04`, log as a security event.
4. Begin T3 and lock the payment row.
5. If this attempt already has a final result: change nothing, answer `02`. If the new result contradicts it, also raise an alert.
6. Success means `vnp_ResponseCode` **and** `vnp_TransactionStatus` are both `00`. Otherwise mark the attempt FAILED;
   the payment stays PENDING and the customer may try again.
7. On success, mark the attempt SUCCEEDED, then:
   - payment PENDING → PAID and publish `PaymentSucceeded`; seller orders move to PENDING_CONFIRMATION;
   - payment already PAID, EXPIRED or CANCELLED → leave the orders alone and record one refund for the full amount.

The browser's return page never changes anything. It shows "confirming payment" and polls the order.

## 4. Failure matrix

| Situation | Outcome |
|---|---|
| Customer double-clicks "Place order" | Same `Idempotency-Key`: one order, both answers show it |
| Backend stops during T1 | PostgreSQL rolls back; no order, no reservation |
| Backend stops after T1, before answering | The retry with the same key returns the order |
| Customer closes the VNPay page | Attempt stays CREATED; customer may retry; otherwise T4 |
| Payment fails | Attempt FAILED; retry until the deadline |
| IPN repeated, or several copies at once | The first takes the lock; the others see a final result: `02` |
| Browser returns before the IPN | "Confirming payment"; polling continues |
| IPN arrives while T4 runs | Both need the payment lock. IPN first: paid. T4 first: cancelled, then refund record |
| IPN arrives after expiry or cancellation | Order stays cancelled because its stock may be sold; refund record (BR-10) |
| Two attempts both succeed | First pays the order; second gets a refund record |
| Commit fails while handling an IPN | `99`; VNPay calls again |
| All IPN calls are missed | Recovery job asks VNPay (section 5) |
| VNPay is down at checkout | T1 is unaffected; the customer retries payment, or the order expires |
| Forged IPN | Signature check fails; nothing changes |

## 5. Delayed and lost results

VNPay repeats an unanswered IPN at most **10 times, 5 minutes apart**. A longer outage on our side would lose the result
for good: a customer could have paid without us knowing. VNPay's `querydr` API lets us ask.

**Payment expiry job**, every minute, for PENDING payments past the deadline plus 5 minutes (BR-09):

1. Read the payment and its CREATED attempts. No lock is held.
2. Ask VNPay about each one, with a short timeout and **no open transaction**.
3. Pass a final answer to the section 3 handler.
4. Run T4. It locks and rechecks, so a payment that has just become PAID is not expired.
5. If VNPay did not answer, still expire on time. Stock must not be blocked by someone else's outage.

**Recovery job**, hourly, for attempts still CREATED after their payment has closed: ask again for up to 24 hours. A success
becomes a refund record. An attempt still unknown after that becomes UNRESOLVED and appears on the admin payment screen,
where an admin can ask again.

This job is **Proposed** ([ADR-0014](adr/0014-payment-result-recovery.md)). The API is documented by VNPay; its behaviour in the
sandbox is unverified until M6.

## 6. Stock

A reservation has no status of its own. It follows the seller order, which prevents the two from disagreeing.

| Moment | `on_hand` | `reserved` |
|---|---|---|
| Checkout | — | + quantity |
| Cancelled or expired | — | − quantity |
| Shipped | − quantity | − quantity |
| Delivery failed | — | — (seller restocks after inspection, BR-13) |

Release happens once, because it is in the same transaction as the change to CANCELLED, and that change is allowed only
once. A daily check compares `reserved` with the open seller orders and raises an alert on any difference; it never repairs
data silently.

## 7. Cash on delivery and settlement

Five different facts, recorded separately:

| Fact | Recorded as |
|---|---|
| Order created | Seller order `PENDING_CONFIRMATION`; payment shown as **unpaid** |
| Fulfilled | `SHIPPED` |
| Delivered | `DELIVERED`. Still unpaid |
| Cash collected | `cod_collected_at`. Now shown as paid |
| Settled with the seller | Payout record: Post-MVP (FR-SET-03) |

What the settlement report counts for each delivered seller order:

| Method | Counts when | Direction | Amount |
|---|---|---|---|
| VNPay | Payment PAID | Platform owes seller | subtotal + shipping − commission |
| COD | Cash collected | Seller owes platform | commission |

`commission = floor(subtotal × rate_bps / 10000)`, calculated once per seller order at checkout with integer arithmetic and
then stored. Rounding per item would produce a different total. Delivered COD orders with no collection are listed as exceptions.

Open for real operation (OQ-12): who handles cash, payout timing, cost of failed deliveries, tax.

## 8. Adding another payment method

`payment` depends on a small interface, implemented by VNPay and by a local fake:

| Operation | Purpose |
|---|---|
| Create redirect | Attempt → signed URL |
| Verify notification | Raw parameters → verified result or rejection |
| Query result | Attempt → verified result, or unknown |

Provider codes are translated into CUN's own result inside the adapter. Checkout, orders and stock know nothing about VNPay.
A provider that works without redirects may need this interface to change; that is decided when one is approved.

## 9. Review conclusion

| Check | Result |
|---|---|
| Local transactions and gateway operations are separated | Yes |
| Every result has a defined outcome for each payment state | Yes, sections 3 and 4 |
| Duplicate, late and lost results | Covered; the lost case was a gap in the first draft |
| Stock is released exactly once | By design; to be proven by tests in M4–M6 |
| COD is not paid at creation | Corrected; the first draft treated delivery as collection |
| New infrastructure needed | None |
