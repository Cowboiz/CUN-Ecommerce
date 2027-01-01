# ADR-0013: Category attributes as validated JSONB

**Status:** Accepted (owner, 2027-01-01, decision E3 of M3) · **Date:** 2026-12-24

## Context
CUN starts with fashion but must support other categories without fashion-specific columns. Variants need prices and stock; descriptive properties such as material do not.

## Decision
Keep properties that create a SKU in product options and variants. Define descriptive properties per category in `category_attribute` and store values in `product.attributes` (`jsonb`), validated by the application. A SELECT attribute may also be marked as a controlled vocabulary for variant options, such as standard sizes ([ADR-0012](0012-product-moderation.md)).

## Alternatives considered
- **Columns such as `size` and `material`:** simple, but every category changes the schema.
- **Entity-attribute-value tables:** strong references, but many joins and complicated queries.
- **One table per category:** precise, but needs code for each category.
- **Unvalidated JSON:** flexible, but data quality decays.

## Rationale
Admins add a category without a deployment. PostgreSQL can index `jsonb` if filtering is needed later.

## Consequences
The database does not validate values, so one application component must. Changing a definition does not rewrite old products; they are checked at their next submission.

Details accepted with it: controlled values have their own table with code, label and a mark for retired ones; codes never change; attributes are not inherited between categories ([M3_PLAN.md](../M3_PLAN.md#7-category-attributes-adr-0013)). Not implemented yet.

## Trade-offs
Weaker database guarantees for descriptive data only. Price, stock and SKU remain ordinary constrained columns.

## Revisit when
Filtering or reporting by attribute becomes a requirement and `jsonb` indexes are not enough.

## Tóm tắt tiếng Việt
Thuộc tính tạo ra SKU (size, màu) nằm ở variant; thuộc tính mô tả (chất liệu) định nghĩa theo category và lưu JSONB. Thêm ngành hàng mới không cần sửa schema.
