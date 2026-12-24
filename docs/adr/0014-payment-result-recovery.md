# ADR-0014: Ask VNPay for missing payment results

**Status:** Proposed (decide before M6) · **Date:** 2026-12-24

## Context
VNPay repeats an unanswered IPN at most 10 times, 5 minutes apart. If CUN is unreachable for longer, it never learns that a customer paid.

## Decision
Before expiring a payment, and hourly for up to 24 hours afterwards, query VNPay's `querydr` API for attempts without a final result. Apply the answer through the same handler as the IPN. Leave the rest to an admin. See [CHECKOUT_AND_PAYMENT.md](../CHECKOUT_AND_PAYMENT.md#5-delayed-and-lost-results).

## Alternatives considered
- **IPN only:** simplest, but loses payments during long outages.
- **Manual comparison with the VNPay portal:** works, but depends on someone noticing.
- **Trust the browser return as a backup:** insecure and also unreliable.

## Rationale
Every paid attempt ends as a paid order, a refund record or a visible unresolved item.

## Consequences
One outgoing integration, a scheduled job and the UNRESOLVED status. The owner's rule still holds: only server-verified information confirms a payment.

## Trade-offs
More code and tests in M6 in exchange for not losing customers' money.

## Revisit when
The sandbox does not offer `querydr` to this account: fall back to manual comparison and record the limitation.

## Tóm tắt tiếng Việt
IPN có thể mất hẳn nếu hệ thống ngừng quá lâu. Vì vậy hệ thống chủ động hỏi lại VNPay và xử lý kết quả qua đúng luồng của IPN.
