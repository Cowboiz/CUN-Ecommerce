# ADR-0011: VNPay with IPN as the source of truth

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
The owner wants COD and one sandbox gateway. Browser redirects can be lost or forged, and notifications can be late or repeated.

## Decision
Integrate the VNPay sandbox behind a `PaymentGateway` interface. Only a signature-verified server-to-server result changes payment state; the IPN is the normal source. COD is not an online payment: its collection is recorded on the seller order after delivery. Each redirect is a separate attempt. Late or duplicate payments create refund records handled manually.

## Alternatives considered
- **MoMo:** also suitable; the interface keeps the change local.
- **Stripe:** excellent documentation, but less representative of Vietnamese payments.
- **Trusting the browser return:** insecure and unreliable.
- **Reviving an expired order when payment arrives:** its stock may already be sold.

## Rationale
The server-to-server result is signed and independent of the customer's browser. VNPay publishes its integration and retry rules.

## Consequences
The real IPN needs a public HTTPS address. A local fake is needed for tests and demos.

## Trade-offs
The customer may briefly see 'confirming payment' in exchange for correctness.

## Revisit when
The sandbox is unavailable, or real payments are considered, which also needs a legal and security review.

## Tóm tắt tiếng Việt
Chỉ tin IPN đã xác thực chữ ký và số tiền; trang return chỉ để hiển thị. Tiền đến trễ thì ghi nhận hoàn tiền thay vì hồi sinh đơn.
