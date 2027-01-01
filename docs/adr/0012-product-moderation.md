# ADR-0012: Product moderation as a separate state machine

**Status:** Accepted (owner, 2026-12-24) · **Date:** 2026-12-24

## Context
The owner requires admin approval before first publication, and a new review when material content changes. Sellers must still control whether their product is for sale. The first draft had three gaps: a suspended product could be changed and then reinstated without review, the general row version was used to identify reviewed content, and some seller-written public text avoided review.

## Decision
Details are in [PRODUCT_MODERATION.md](../PRODUCT_MODERATION.md).

1. Moderation status (admin) and listing status (seller) are separate. Sellers can never override an admin decision.
2. A product is public only when it is approved, its current content revision is the approved one, it is listed, and its shop is active. The server and a database constraint enforce this.
3. `version` protects against overwriting. `content_revision` identifies content. `approved_content_revision` records what an admin approved.
4. An admin decision names the reviewed revision and is one conditional update. A newer revision makes it fail.
5. A suspended product is reinstated directly only if its content is unchanged. Otherwise it goes through review.
6. All seller-written public text and images are material, including alt text and free-text variant values. Values from an admin-controlled vocabulary may be added without review. Unclassified changes are material.
7. In MVP a material change hides the product until it is approved again.

## Alternatives considered
- **One combined status:** simpler, but seller and admin decisions overwrite each other.
- **Use the row version for approvals:** no extra columns, but unrelated changes refuse valid approvals, and changes in other tables are missed.
- **Compare a hash of the content:** recognises content that was changed back, but every public field must be included in exactly the same way each time.
- **Keep the approved revision public while a new one is reviewed:** best for sellers, but needs versioned content, images and variants. Recorded as a future enhancement.
- **Publish first, moderate later:** contradicts the owner's decision.
- **Review every edit:** price and stock change too often.

## Rationale
"Unreviewed seller content is never public" becomes a rule that can be stated in one line, enforced by the database and tested. A counter is simple and cannot confuse two revisions.

## Consequences
- Each editable field must be classified, with material as the default.
- Every material edit locks and updates the product row, even when only an image changes.
- Direct SQL updates of `product` must increase `version`.
- Checkout takes a shared lock on product rows.
- Images are served through the backend so that hidden ones stay hidden.

Refined on 2027-01-01 (owner, decisions E7, E8, E12 and E13 of M3): `version` also counts changes of options, variants and images; an option cannot be removed after the first approval; an admin does not approve their own shop's products; an archived product cannot be edited or approved. Two states, the revisions and the conditional approval are unchanged. Rules: [PRODUCT_MODERATION.md](../PRODUCT_MODERATION.md).

## Trade-offs
A small correction takes a product off sale until approval, in exchange for a much smaller model. Price changes are not reviewed.

## Revisit when
Reviews regularly take more than a day, or sellers avoid useful corrections: support a published and a draft revision at the same time.

## Tóm tắt tiếng Việt
Tách ba câu hỏi: admin có cho phép không, seller có muốn bán không, và shop có được hoạt động không. `version` chống ghi đè, còn `content_revision` cho biết admin đã duyệt đúng nội dung nào. Duyệt bằng một câu UPDATE có điều kiện nên không thể duyệt nhầm bản mới hơn. Đánh đổi là sửa một lỗi chính tả cũng làm sản phẩm tạm ẩn.
