# API Contract

Status: standards **Accepted**. Implemented: the error format and the request ID (M1-05), and all endpoints of M2. Endpoints of later milestones are **Proposed**.
For implemented endpoints the generated document [openapi.json](openapi.json) is the authority; this file keeps the standards and the plan.

## 1. Standards

| Topic | Rule |
|---|---|
| Base path | `/api/v1`. A new version only for breaking changes; adding optional fields is not breaking |
| Naming | Plural nouns, kebab-case paths, camelCase JSON |
| Actions | A state change with business rules is a sub-resource: `POST /seller/orders/{id}/ship`. A free-form `PATCH status` would bypass intent |
| Methods | GET reads (except the VNPay IPN, whose method VNPay fixes), POST creates or acts, PUT replaces, PATCH updates part, DELETE removes |
| IDs and time | UUID strings; ISO 8601 UTC |
| Money | Integer VND, field suffix `Vnd` |
| Authentication | Session cookie; `X-XSRF-TOKEN` header on every unsafe method, never a parameter ([SECURITY.md](SECURITY.md)) |

### Status codes

| Code | Use |
|---|---|
| 200 / 201 / 204 | Success / created, with `Location` if the new resource has its own address / no body |
| 400 | Malformed or invalid input |
| 401 / 403 | Not logged in / wrong role or CSRF failure |
| 404 | Missing, **or owned by someone else**, so existence is not revealed |
| 405 / 406 | Method not supported here, with `Allow` / no response format that the client accepts |
| 409 | Conflicts with current state: stock, price, transition, duplicate |
| 413 / 415 / 429 | Body too large / wrong type / too many requests |
| 500 | Unexpected; no internal details |

### Errors

RFC 9457 `application/problem+json`, natively supported by Spring (`ProblemDetail`), with a stable `code`:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Some items are no longer available.",
  "instance": "/api/v1/checkout",
  "code": "OUT_OF_STOCK",
  "requestId": "01JFX2M7",
  "items": [{ "variantId": "0193f0a1-0000-7000-8000-000000000001", "available": 1 }]
}
```

Validation errors use `VALIDATION_FAILED` and `errors: [{ "field": "quantity", "message": "..." }]`. All errors of a request come together.
An entry without `field` concerns the whole object. The rejected value is never returned.
The frontend decides by `code` together with its status, never by text. A code that it knows with another status breaks the contract: it repeats nothing and changes no login state (`STATUS_OF` in [client.ts](../frontend/src/shared/api/client.ts), to be extended for each new code by which the frontend decides). All texts are English, whatever the browser asks for; the frontend shows its own.

`instance` is the path only, without query string and path parameters, because they can contain secrets. Unusual characters are replaced by `_`
and long paths are cut. Errors keep this format even if `Accept` asks for another one.

Codes that any endpoint can return. Codes with a business meaning come with their module.

| Code | Status | Cause |
|---|---|---|
| `MALFORMED_REQUEST` | 400 | Unreadable JSON, text after the JSON, or another JSON type than the contract names; unreadable URL or parameter encoding |
| `VALIDATION_FAILED` | 400 | Missing value (also `null`), broken rule, or a parameter of the wrong type; with `errors` |
| `UNAUTHENTICATED` | 401 | Not logged in |
| `ACCESS_DENIED` | 403 | Logged in without the needed role, or nobody may call this address. The answer does not say which |
| `CSRF_TOKEN_INVALID` | 403 | CSRF token missing, outdated or of another session. Checked before the login; the client can get a new token and repeat |
| `NOT_FOUND` | 404 | Nothing here. Without access the answer is 401 or 403, so unknown addresses are not revealed |
| `METHOD_NOT_ALLOWED`, `NOT_ACCEPTABLE`, `UNSUPPORTED_MEDIA_TYPE` | 405, 406, 415 | See the status codes |
| `CONTENT_TOO_LARGE` | 413 | Body over the [limit](#request-body), from nginx or the backend |
| `RATE_LIMITED` | 429 | Too many requests, from nginx or the backend; with `Retry-After` in seconds |
| `INTERNAL_ERROR` | 500 | Unexpected. The cause is only in the log, under the same request ID |

Another status without its own code uses the standard name, such as `CONFLICT`. Exceptions to the format: the server answers a request that is
not valid HTTP itself, with a short HTML page and no request ID. If an error happens after a part of the response is sent, the status can
no longer change: the server closes the connection, and the client must treat the response as failed.

### Request ID

Every response has the header `X-Request-ID`, and every error the same value as `requestId`. A client may send its own: 8 to 64 characters
from `A-Z a-z 0-9 _ -`. Anything else, or more than one, is replaced by a new UUID without an error. The ID only helps to find log
lines. It is not unique, not secret and never proves anything.

### Generated document

[openapi.json](openapi.json) is written by [OpenApiDocumentTests](../backend/src/test/java/com/cun/ecommerce/OpenApiDocumentTests.java) from the code, and the build fails when the committed file differs. To change the API: change the code, run the
test, review the difference, and copy `backend/target/openapi.json` over the file. Other tests compare real answers with it: status, headers, media type and fields.

- The running application publishes no document and no Swagger UI. The library is not in the JAR.
- The document contains only what exists. Common parts (error type, CSRF header, request ID) are added in the test, not repeated at each endpoint.
- The frontend generates its types from this file (`npm run api:types`) and commits them. CI generates again and fails on a difference. Only types: no client, and no check while the application runs.

### Request body

- **JSON bodies have at most 64 KiB (65,536 bytes)**, accepted by the owner on 2026-12-26. Counted is everything that is sent, also spaces after the JSON and escapes such as `\ud83d`. So a body can be too large although each of its fields is valid: 413 `CONTENT_TOO_LARGE`, before the fields are read, and nothing is stored. [Largest bodies of M3](M3_PLAN.md#largest-json-bodies).
- The backend applies this to every parameter with `@RequestBody`. It does **not** cover uploads (multipart), forms, or a controller that reads the stream itself. Such an endpoint gets its own limit when it is designed, in nginx and in the backend.
- nginx applies it to **every** address, so no endpoint can be forgotten (L23, M3-01). Below `/api` the 413 has the error format. Its `instance` is the path, or only `/api` if the path contains anything but letters, digits and `/ . _ -`. An endpoint for uploads gets a location of its own.
- A text in the contract must be a JSON string. Numbers and `true` or `false` are not converted. A boolean must be `true` or `false`, not a text or a number. Unknown fields of any type are ignored.

### Lists

`?page=0&size=20&sort=createdAt,desc`; size is at most 100; sort fields are on an allowlist; ID is always the final
sort key so paging is stable.

```json
{ "items": [], "page": 0, "size": 20, "totalItems": 0, "totalPages": 0 }
```

Offset paging is simple and supports page numbers. Its weakness is very deep pages, which is acceptable at this size.

### Idempotency

`POST /checkout` requires an `Idempotency-Key` header (UUID created when the checkout page opens). The same key and
body returns the existing order with 200; the same key with another body returns 409.

## 2. Planned endpoints

Access: Public, User (any logged-in account), Seller (own shop, which must be active: otherwise 403 `SHOP_SUSPENDED`), Admin.

### M2 — Identity
The complete contract with types, seven error codes and the CSRF flow is in [M2_PLAN.md](M2_PLAN.md#6-api). Accepted and implemented: all of it, with `EMAIL_TAKEN` (409), `RATE_LIMITED` (429), `INVALID_CREDENTIALS` (401), `ACCOUNT_LOCKED` (403), `RESET_LINK_INVALID` (400), `CURRENT_PASSWORD_WRONG` (400) and `ADDRESS_LIMIT_REACHED` (409). Exact types: [openapi.json](openapi.json).

Registration answers with 201 and the `User`, **without `Location`** (revised by the owner on 2026-12-26): `/auth/me` belongs to whoever is logged in and does not name the new account, and there is no public address for one account. It creates no session.

Login answers with 200 and the `User`, logout with 204. Both remove the cookie `XSRF-TOKEN`, so the client calls `GET /auth/me` afterwards, every time. Its 401 is normal for a guest and gives a token too, except the first 401 for a session that has just been revoked: it changes no cookie. With a session only the token of this session is valid ([rules](M2_PLAN.md#csrf-for-the-client)). Logout without a session is 401 `UNAUTHENTICATED`; the client treats it as logged out.
At login the password has no minimum length; it must only be present and have at most 72 bytes after NFC.

Password change answers with 204, a new session cookie and without `XSRF-TOKEN`, so the client calls `GET /auth/me` afterwards here too. A 401 then means: the password is changed, log in with it. `PUT` of an address replaces all of it: a missing `isDefault` is `false`.

**Limit: a lost update is possible.** `PUT` has no version, so the last one wins. The page reads the list again just before saving and refuses if the address has changed since it was opened. A change in the short time between this reading and the `PUT` is still lost. Closing the gap needs a `version` in the contract, as for products in M3. One person changing one address on two devices in the same second does not justify it now.

| Endpoint | Access | Requirement |
|---|---|---|
| `POST /auth/register` | Public | FR-ID-01 |
| `POST /auth/login`, `POST /auth/logout` | Public, User. Both need the CSRF token | FR-ID-02 |
| `GET /auth/me` | Public; 401 when not logged in. Also issues the CSRF cookie | FR-ID-02 |
| `POST /auth/password-reset-requests` | Public; always 202 | FR-ID-05 |
| `POST /auth/password-resets` | Public; token in the body | FR-ID-05 |
| `PATCH /me`, `PUT /me/password` | User | FR-ID-03 |
| `GET, POST /me/addresses`; `PUT, DELETE /me/addresses/{id}` | User | FR-ID-04 |

### M3 — Sellers and catalog

**Accepted as a design** (owner, 2027-01-01). Only the first two endpoints have code ([M3-02](#apply-for-a-shop)). Bodies, errors, locks and audit entries are in [M3_PLAN.md](M3_PLAN.md#13-api). For all changes: the old `version`, or the revision for a decision, is sent in the body, or in the address for an upload and `DELETE`, never as `ETag` (E7).

| Endpoint | Access | Requirement |
|---|---|---|
| `POST /shop-applications` | Customer | FR-SEL-01 |
| `GET /seller/shop` | Applicant or owner, any status | FR-SEL-01 |
| `PATCH /seller/shop` | Seller | FR-SEL-01 |
| `GET /admin/shops`, `/admin/shops/{id}`; `POST /admin/shops/{id}/approve`, `/reject`, `/suspend`, `/reinstate`, `/name-review/approve`, `/name-review/reject` | Admin | FR-SEL-02 |
| `GET /shops/{slug}` | Public | FR-SEL-03 |
| `GET /categories` | Public | FR-CAT-01 |
| `POST /admin/categories`; `PUT, DELETE /admin/categories/{id}` | Admin | FR-CAT-01 |
| `GET /categories/{id}/attributes`; `POST /admin/categories/{id}/attributes`; `PATCH /admin/categories/{id}/attributes/{attributeId}`, `.../{attributeId}/values` (at most 50 in a request; [why in parts](M3_PLAN.md#attributes-in-parts)) | Public, Admin | FR-CAT-09 |
| `GET, POST /seller/products`; `GET, PUT /seller/products/{id}`; `PATCH /seller/products/{id}/variants/{variantId}` (price, SKU, active, with the `version` of the product); `POST /seller/products/{id}/submit`, `/withdraw`, `/list`, `/unlist`, `/archive` | Seller | FR-CAT-02, FR-CAT-03, FR-CAT-08 |
| `GET /admin/products?moderationStatus=`; `GET /admin/products/{id}`; `POST /admin/products/{id}/approve`, `/reject`, `/suspend`, `/reinstate` | Admin | FR-CAT-08, FR-ADM-02 |
| `GET /media/{imageId}` | Public if the product is visible; otherwise owner and Admin; else 404 | FR-CAT-04, FR-CAT-05 |
| `POST /seller/products/{id}/images`; `PATCH /seller/products/{id}/images/{imageId}` (alt text, linked value); `PUT /seller/products/{id}/images/order`; `DELETE /seller/products/{id}/images/{imageId}` | Seller | FR-CAT-04 |
| `GET /products?q=&category=&shop=&minPriceVnd=&maxPriceVnd=` | Public | FR-CAT-06 |
| `GET /products/{slug}` | Public | FR-CAT-05 |

### M4 — Inventory and cart
| Endpoint | Access | Requirement |
|---|---|---|
| `GET /availability?variantIds=` | Public | FR-CAT-05 |
| `GET /seller/inventory`; `POST /seller/inventory/{variantId}/adjustments`; `GET /seller/inventory/{variantId}/movements` | Seller | FR-INV-01, FR-INV-03 |
| `GET /cart`; `POST /cart/items`; `PATCH, DELETE /cart/items/{variantId}` | User | FR-CART-01, FR-CART-02 |

FR-INV-02 (reserve, release, deduct) has no endpoint: only the `order` module calls these operations, inside its transactions.

### M5 — Checkout and orders
| Endpoint | Access | Requirement |
|---|---|---|
| `POST /checkout/preview` | User | FR-ORD-04, FR-SHP-01 |
| `POST /checkout` | User | FR-ORD-01 to FR-ORD-04, FR-PAY-01, FR-SET-01 |
| `GET /orders`, `GET /orders/{id}` | User | FR-ORD-05 |
| `POST /orders/{id}/cancel` (unpaid, whole order) | User | FR-ORD-06 |
| `POST /orders/{id}/seller-orders/{sellerOrderId}/cancel` | User | FR-ORD-06 |
| `GET /seller/orders`, `GET /seller/orders/{id}` | Seller | FR-ORD-07 |
| `POST /seller/orders/{id}/confirm`, `/cancel`, `/ship`, `/deliver`, `/fail-delivery` | Seller | FR-ORD-07, FR-SHP-02 |
| `POST /seller/orders/{id}/cod-collection` | Seller | FR-PAY-07 |
| `POST /admin/seller-orders/{id}/cancel`, `/deliver`, `/fail-delivery`, `/cod-collection` | Admin, for open orders of suspended shops (BR-03); cancel for any shop (BR-08) | FR-ORD-07 |

### M6 — Payment
| Endpoint | Access | Requirement |
|---|---|---|
| `POST /payments/{id}/attempts` | User (own order) | FR-PAY-02, FR-PAY-04 |
| `GET /payments/vnpay/ipn` | Public, authenticated by signature | FR-PAY-03, FR-PAY-05 |

### M7 — Administration and settlement
| Endpoint | Access | Requirement |
|---|---|---|
| `GET /seller/settlement?from=&to=`; `GET /admin/settlement?shopId=&from=&to=` | Seller, Admin | FR-SET-02 |
| `GET /admin/users`; `POST /admin/users/{id}/lock`, `/unlock` | Admin | FR-ADM-01 |
| `GET /admin/orders`; `GET /admin/payments`; `POST /admin/payment-attempts/{id}/recheck`; `GET /admin/refunds`; `POST /admin/refunds/{id}/complete` | Admin | FR-ADM-03 |
| `GET, PUT /admin/settings` | Admin | FR-ADM-04 |
| `GET /admin/audit-log?actor=&action=&targetId=&from=&to=` | Admin | FR-ADM-05 |

The seller dashboard (FR-SEL-04) has no endpoint of its own. It uses `GET /seller/orders/summary`,
`GET /seller/inventory?maxAvailable=` and `GET /seller/products?moderationStatus=`.

## 3. Examples

### Approve a product

Approve, reject and reinstate name the revision shown on the review screen. The server compares it with the current one in the same
statement that changes the status.

```http
POST /api/v1/admin/products/0193f0a1-0000-7000-8000-0000000000bb/approve
Content-Type: application/json

{ "contentRevision": 7 }
```

Reject, suspend and reinstate also need `reason`. Suspend needs no revision: it must work on whatever is public now.

| 409 code | Meaning |
|---|---|
| `REVISION_CONFLICT` | The content changed after it was opened. The response contains `currentRevision` |
| `REVIEW_REQUIRED` | Reinstate refused: the content differs from the approved revision |
| `PRODUCT_SUSPENDED` | A seller tried to list a suspended product |
| `EDIT_LOCKED_IN_REVIEW` | Material edit during a review; withdraw first |
| `INVALID_TRANSITION` | Any other transition that is not allowed |
| `VERSION_CONFLICT` | The page holds an old copy. One `version` counts for the product with its options, variants and images, and is sent with every change, also of one price |
| `OPTIONS_FIXED` | Removing an option, or giving a variant another value, after the first approval |
| `LIMIT_REACHED` | The [limit](M3_PLAN.md#14-limits) of products, categories, attributes, values or images is reached |
| `PRODUCT_ARCHIVED` | Any change or decision on an archived product, except suspending it |
| `OWN_SHOP` | An admin approves, rejects or reinstates their own shop, its name or its products |

The answer to a seller's edit includes `materialChange`, `moderationStatus` and `visible`, so that the editor can explain the effect. The seller's
client cannot set any of them.

### Apply for a shop

`POST /shop-applications` for the first application and for another one after a rejection. Exact types: [openapi.json](openapi.json).

```json
{ "name": "Tiệm May An", "description": "Quần áo may đo." }
```

Both fields are required; the description may be empty. Both are stored in NFC and without white space at the ends, and then counted in Unicode code points. Everything else, such as an owner, a state or a slug, is ignored like every unknown field.

Answer 201 with `Location: /api/v1/seller/shop` and the own shop:

```json
{
  "name": "Tiệm May An", "slug": "tiem-may-an", "description": "Quần áo may đo.",
  "status": "PENDING", "reviewRevision": 1, "version": 0
}
```

| Answer | When |
|---|---|
| 409 `SHOP_EXISTS` | The account has a shop that waits, is active or is suspended. Also for all but one of several applications at once |
| 403 `ACCESS_DENIED` | The account has not the role CUSTOMER, for example an admin without it |
| 401 `UNAUTHENTICATED` | Guest, or the login ended while the request was running: nothing is stored |

`GET /seller/shop` gives the same object in every state, 404 `NOT_FOUND` if the account has never applied. It needs a login, not the role SELLER. `decisionReason`, `proposedName`, `nameReview` and `nameReviewReason` are **missing** when they have no value, never `null`. The answer never says who decided.
An application changes no role and no session: [only a login after the approval](M3_PLAN.md#6-seller-rights-and-sessions) gives the rights of a seller.

### Request a password reset

```http
POST /api/v1/auth/password-reset-requests
Content-Type: application/json

{ "email": "someone@example.com" }
```

`202 Accepted` with no body, whether or not the account exists, is locked or has had enough emails, and also when the email cannot be sent. `429` depends only on the network address of the client.

### Use a reset link

```http
POST /api/v1/auth/password-resets
Content-Type: application/json

{ "token": "<43 characters from the link>", "newPassword": "violet-kettle-on-a-boat" }
```

`204 No Content`. Nobody is logged in, and all sessions of the account end, also the one of this browser. The rules for the password are those of the registration.

| 400 code | Meaning | The link afterwards |
|---|---|---|
| `RESET_LINK_INVALID` | Wrong, used, expired or replaced link, or a locked account. The answer does not say which | Useless; ask for a new one |
| `VALIDATION_FAILED` with the field `newPassword` | The password breaks a rule | Still works |

The page of the link reads the token from the part after `#` and removes it from the address at once.

### Checkout

```http
POST /api/v1/checkout
Idempotency-Key: 5a0c7a52-8a55-4a86-9f0e-0a4b8a0f2d11
X-XSRF-TOKEN: <token>
Content-Type: application/json

{
  "variantIds": ["0193f0a1-0000-7000-8000-000000000001", "0193f0a1-0000-7000-8000-000000000002"],
  "addressId": "0193f0a1-0000-7000-8000-0000000000aa",
  "paymentMethod": "VNPAY",
  "expectedTotalVnd": 560000
}
```

Quantities come from the server-side cart; `variantIds` selects lines. Fees below are examples only.

```http
HTTP/1.1 201 Created
Location: /api/v1/orders/0193f0b2-0000-7000-8000-000000000010

{
  "id": "0193f0b2-0000-7000-8000-000000000010",
  "orderCode": "CUN-7K3M9Q2X",
  "paymentMethod": "VNPAY",
  "subtotalVnd": 500000,
  "shippingVnd": 60000,
  "totalVnd": 560000,
  "payment": { "id": "0193f0b2-0000-7000-8000-000000000020", "status": "PENDING", "expiresAt": "2026-12-24T09:15:00Z" },
  "sellerOrders": [
    { "id": "0193f0b2-0000-7000-8000-000000000011", "shopName": "Shop A", "status": "PENDING_PAYMENT", "subtotalVnd": 200000, "shippingVnd": 30000 },
    { "id": "0193f0b2-0000-7000-8000-000000000012", "shopName": "Shop B", "status": "PENDING_PAYMENT", "subtotalVnd": 300000, "shippingVnd": 30000 }
  ]
}
```

### VNPay IPN responses

VNPay requires HTTP 200 with its own JSON format, so this endpoint does not use the problem format.

| Situation | `RspCode` | VNPay then |
|---|---|---|
| Result recorded, whether payment succeeded or failed | `00` | Stops |
| Already recorded | `02` | Stops |
| Unknown reference | `01` | Retries |
| Wrong amount | `04` | Retries |
| Invalid signature | `97` | Retries |
| Unexpected error | `99` | Retries |

The amount received is divided by 100 before comparison. How each result is applied: [CHECKOUT_AND_PAYMENT.md](CHECKOUT_AND_PAYMENT.md#3-applying-a-result). Recheck the
[official documentation](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html) when M6 starts.
