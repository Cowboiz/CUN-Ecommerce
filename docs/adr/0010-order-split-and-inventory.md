# ADR-0010: Split orders and stock reservation

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
One checkout may contain products of several shops that ship independently, and customers may compete for the last unit.

## Decision
Create one customer order with one seller order per shop. Reserve stock at checkout with an atomic conditional update; deduct it at shipping; release it at cancellation or expiry. Run checkout as one local transaction with an idempotency key. Charge the configurable flat shipping fee per seller order, because each shop sends its own parcel.

## Alternatives considered
- **One order with a status per item:** complicated shipping and cancellation.
- **Separate checkout per shop:** simple, but poor for customers and requires several payments.
- **Deduct stock only after payment:** customers could pay for goods that are gone.
- **One shipping fee per checkout:** cheaper for the buyer, but needs a splitting rule for settlement and partial cancellation.
- **Reserve in the cart:** abandoned carts would block stock.
- **Optimistic locking for stock:** many retries for popular products.

## Rationale
Each seller controls only their part, while the customer pays once. The database decides who gets the last unit.

## Consequences
Partial cancellation needs partial refunds. Unpaid orders hold stock until they expire.

## Trade-offs
All or nothing: one unavailable item stops the whole checkout, which is simple and clear but less convenient.

## Revisit when
One product receives enough traffic that row locking becomes a measured bottleneck.

## Tóm tắt tiếng Việt
Khách trả tiền một lần, mỗi seller xử lý phần của mình. Giữ hàng ngay khi đặt bằng một câu UPDATE có điều kiện, nên không bán vượt tồn kho.
