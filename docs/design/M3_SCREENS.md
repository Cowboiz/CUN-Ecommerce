# M3 Screens: Shops and Catalog

Status: **scope of 13 screens Accepted** (owner, 2027-01-01, E17 of [M3_PLAN.md](../M3_PLAN.md#1-decisions-for-the-owner)). **The details of each screen are Proposed** and need the approval of the owner before the task that builds it. Nothing is built. The text below wins over the pictures. They come from [m3-screens.html](m3-screens.html), which uses the accepted
[design tokens](../DESIGN_SYSTEM.md). It is a drawing, not application code. Names are invented, grey areas stand for product photos.

## States and where they are drawn

Every screen also uses the general states: skeleton while loading, "Không kết nối được" with "Thử lại", "Có lỗi xảy ra" with the request ID ([M2 rules](M2_SCREENS.md#rules-for-all-six)). They are drawn once, in SF-02.

| Screen | Normal | Empty | Error, conflict | Other |
|---|---|---|---|---|
| [SF-01](#sf-01-home-) | Drawn | Drawn | General | — |
| [SF-02](#sf-02-category-cslug) | Drawn | As SF-03 | Drawn: not loaded | Drawn: loading |
| [SF-03](#sf-03-search-search) | Drawn | Drawn | Drawn: price range | Drawn: filter on a phone |
| [SF-04](#sf-04-product-pslug) | Drawn | — | Drawn: not found | Drawn: all variants off |
| [SF-05](#sf-05-shop-shopslug) | Drawn | Drawn | Drawn: not found | — |
| [SF-17](#sf-17-open-a-shop-accountshop-application) | Drawn | — | Drawn: field, rejected | Drawn: waiting, approved |
| [SC-02](#sc-02-shop-settings-sellershop) | Drawn | — | Drawn: other tab | Drawn: name waiting, name rejected |
| [SC-03](#sc-03-products-sellerproducts) | Drawn | Drawn | General | — |
| [SC-04](#sc-04-product-editor-sellerproductsid) | Drawn | — | Drawn: missing, other tab, wrong file | Drawn: rejected, waiting, upload |
| [SC-10](#sc-10-shop-suspended-seller) | Drawn | — | — | Drawn: while a form is open |
| [AD-02](#ad-02-shops-adminshops) | Drawn | As AD-03 | Drawn: reason, decided by another | — |
| [AD-03](#ad-03-product-review-adminproducts) | Drawn | Drawn | Drawn: revision changed | — |
| [AD-04](#ad-04-categories-admincategories) | Drawn | As AD-03 | Drawn: cannot be deleted | — |

## Screens and how they connect

| Screen | Purpose | Picture | Approve before |
|---|---|---|---|
| SF-01 | Enter CUN, see categories and new products | [sf-01.png](sf-01.png) | M3-15 |
| SF-02 | Look through a category | [sf-02.png](sf-02.png) | M3-15 |
| SF-03 | Search and filter | [sf-03.png](sf-03.png) | M3-15 |
| SF-04 | Decide about a product and a variant | [sf-04.png](sf-04.png) | M3-15 |
| SF-05 | See a shop and its products | [sf-05.png](sf-05.png) | M3-15 |
| SF-17 | Apply for a shop, see the result, log in as seller | [sf-17.png](sf-17.png) | M3-05 |
| SC-02 | Change name and description | [sc-02.png](sc-02.png) | M3-05 |
| SC-03 | Find own products and their state | [sc-03.png](sc-03.png) | M3-12 |
| SC-04 | Create, edit and submit a product | [sc-04.png](sc-04.png) | M3-12 |
| SC-10 | Understand a suspension | [sc-10.png](sc-10.png) | M3-05 |
| AD-02 | Decide about shops and names | [ad-02.png](ad-02.png) | M3-06 |
| AD-03 | Decide about products | [ad-03.png](ad-03.png) | M3-13 |
| AD-04 | Keep categories and attributes | [ad-04.png](ad-04.png) | M3-08 |

```mermaid
flowchart TD
    subgraph Buyer
        SF01[SF-01 Home] --> SF02[SF-02 Category] --> SF04[SF-04 Product]
        SF01 --> SF03[SF-03 Search] --> SF04
        SF04 --> SF05[SF-05 Shop] --> SF04
    end
    subgraph Seller
        SF17[SF-17 Open a shop] -- approved, password entered --> SC03[SC-03 Products]
        SC03 <--> SC04[SC-04 Editor]
        SC03 <--> SC02[SC-02 Shop settings]
        SC03 -- shop suspended --> SC10[SC-10 Suspended]
        SC10 -- reinstated --> SC03
    end
    subgraph Admin
        AD02[AD-02 Shops]
        AD03[AD-03 Product review]
        AD04[AD-04 Categories]
    end
    SF17 -. application .-> AD02 -. decision .-> SF17
    SC02 -. new name .-> AD02
    SC04 -. submitted .-> AD03 -. decision .-> SC04
    AD04 -. attributes .-> SC04
    AD03 -. approved and listed .-> SF04
```

Full lines are links, dotted ones are data that another person sees later. SC-10 replaces every page of the Seller Center. A seller address opened with an old session leads to SF-17.

## Rules for all

The rules of [M2_SCREENS.md](M2_SCREENS.md#rules-for-all-six) for fields, saving, errors, keyboard, focus and sizes apply here too. New ones:

| Topic | Rule |
|---|---|
| Frames | Storefront: header with search and top categories; phones have a menu button and a search button. Seller Center and Admin: menu at the side from 1024 px, behind the menu button below. No entry for things that do not exist yet |
| Who sees what | Seller and admin pages: guest → login with `next`; without the role → SF-18 "Bạn không có quyền xem trang này". The server decides |
| State labels | Always icon **and** text, never only colour. Moderation and visibility are two labels |
| Old copy | 409 never overwrites and never loses input: a warning at the top, focused, says that nothing was saved. The person loads the new version themselves |
| Decisions | Buttons name the action ("Duyệt bản 7"). Reject, suspend and reinstate open a dialog with a reason of 10–500 characters. Focus starts in the reason, `Esc` closes, focus returns to the button |
| Tables | Real `<table>` with headings. Below 768 px a list, in which the same facts stand under each other. Seller product editing works on phones; the review of products is meant for a computer but stays usable |
| Address | Search, filters, sorting and page are in the address, so that back, reload and a shared link work. Never personal data |
| Money | `890.000 ₫`; typed numbers get their dots when the field is left |
| Session changes | Same coordinator as in M2: logout or another account in another tab closes the form and removes its content. If only the shop is suspended, the next answer 403 `SHOP_SUSPENDED` leads to SC-10 |
| New components | Status label, product card, pagination, variant picker, reason dialog, table with list. All from native elements, no new library |

## SF-01 Home `/`

![SF-01](sf-01.png)

| | |
|---|---|
| Goal | See quickly what CUN sells |
| Components | Header, category links, product card |
| Flow | Top categories → SF-02; the 8 newest products; "Xem tất cả" → SF-03 without words |
| Differs from the inventory | No editorial image until one with a licence exists (E14) |

## SF-02 Category `/c/:slug`

![SF-02](sf-02.png)

| | |
|---|---|
| Goal | Look through one kind of product |
| Components | Breadcrumb, category links, price filter, sorting, card, pagination |
| Flow | Shows the category and everything below it. A new page puts the focus on the heading and announces "Trang 2, 38 sản phẩm" |
| Fields | Price from and to, whole VND, applied by the button, not while typing |
| Errors | Unknown category: not found. Failed: message in place of the grid, filters stay |

## SF-03 Search `/search`

![SF-03](sf-03.png)

| | |
|---|---|
| Goal | Find something by name, with or without accents |
| Flow | As SF-02, plus the words. Each active filter is a button that removes it. The number of results is announced |
| Fields | Search 1–100 characters; an empty one shows all products |
| Empty | Says what to try, with a button that removes the filters |
| Errors | "Giá đến phải lớn hơn giá từ." at the field. Wrong values in an address are ignored with a hint, not a broken page |

## SF-04 Product `/p/:slug`

![SF-04](sf-04.png)

| | |
|---|---|
| Goal | Decide whether this is the right product |
| Components | Gallery with buttons, variant picker (radio groups), attributes, link to the shop |
| Flow | First active variant is chosen. A choice changes price and, if linked, the picture; the price is announced |
| Combinations | One that is switched off can be focused and says so in words, not only with a line through it |
| Price | One price for the chosen variant. All variants off: "Tạm ngừng bán", no price |
| Stock and cart | Stock exists from M4. Until then "CUN chưa mở đặt hàng.", no dead button, **no word about stock** |
| Not found | Same page for hidden, suspended and unknown, so it tells nobody that a hidden product exists |

## SF-05 Shop `/shop/:slug`

![SF-05](sf-05.png)

| | |
|---|---|
| Goal | See who sells, and what else |
| Flow | Approved name, description as plain text, products as in SF-02 |
| Not found | Same page for suspended, waiting and unknown shops |

## SF-17 Open a shop `/account/shop-application`

![SF-17](sf-17.png)

| | |
|---|---|
| Goal | Apply, and know where I stand |
| Components | Field, textarea with counter, alert, PasswordInput |
| Flow | Form → waiting → approved or rejected with the reason and the form filled in |
| Approved, session from before | Asks for the password, because only a new login gives seller rights ([why](../M3_PLAN.md#6-seller-rights-and-sessions)). It uses the normal login; afterwards SC-03. "Để sau" keeps everything as buyer |
| Errors | Wrong password and too many tries as SF-13. `SHOP_EXISTS`: load the present state |

## SC-02 Shop settings `/seller/shop`

![SC-02](sc-02.png)

| | |
|---|---|
| Goal | Keep name and description right |
| Flow | Two forms. Description: public at once. Name: goes to review; the page always shows which name customers see |
| Name waiting | Another proposal replaces it; "Bỏ đề xuất" removes it without a review |
| Name rejected | Reason and proposal; propose another, or keep the present name |

## SC-03 Products `/seller/products`

![SC-03](sc-03.png)

| | |
|---|---|
| Goal | Find a product and see what needs work |
| Flow | Search and two filters. "Thêm sản phẩm" asks for name, category, SKU and price, creates the draft and opens SC-04 |
| Labels | Review: Nháp, Chờ duyệt, Đã duyệt, Bị từ chối, Bị tạm ngưng. Visible: Đang bán, Đang ẩn, Chưa hiện (listed but not approved), Đã lưu trữ |

## SC-04 Product editor `/seller/products/:id`

![SC-04](sc-04.png)

| | |
|---|---|
| Goal | Describe a product completely, and know the effect of each change |
| Components | Fields from the category, option editor, variant table, image list, bar with the actions |
| Flow | "Lưu" sends the whole product; "Gửi duyệt" saves first, then submits. Without unsaved changes only the second. Leaving with unsaved changes asks first |
| Effect | Before saving an approved product, a warning names the changed fields that need a review. Price, SKU and on/off do not. The server's `materialChange` is what counts |
| Options | Values as a list with buttons; combinations are made from them, at most 100. Before the first approval everything can be removed, and the page says which variants go. Afterwards nothing is removed: variants are switched off ([rules](../M3_PLAN.md#9-product-moderation-and-changes)) |
| New option after the approval | A step asks for the value of each existing variant, then makes the other combinations. ID, SKU and price stay |
| Images | File button, no drag and drop needed. Progress per file, "Huỷ". Order with two buttons. WebP is converted in the browser; if that fails, the file says so. Transparent parts become white. The stored picture is shown, not the local one. Each picture needs a description before submission. Each image action is saved at once |
| No longer possible | Waiting: content read-only, "Rút lại". Suspended: reason, changes allowed, then submit. Archived: read-only |
| Errors | `PRODUCT_INCOMPLETE`: list of links to the fields. `SKU_TAKEN`: at the SKU. Wrong file: at the file, the others continue |

## SC-10 Shop suspended `/seller/*`

![SC-10](sc-10.png)

| | |
|---|---|
| Goal | Understand what happened |
| Flow | Replaces every page of the Seller Center. Reason, effect, way back to buying. Open orders are added in M5 |

## AD-02 Shops `/admin/shops`

![AD-02](ad-02.png)

| | |
|---|---|
| Goal | Decide about applications and names, and stop a shop |
| Flow | "Cần xử lý" holds new applications and names, oldest first. Detail at `/admin/shops/:id` with history and shops of the same name; on a phone its own page |
| Actions | Waiting: approve, reject. Name waiting: old and new name beside each other, approve, reject. Active: suspend. Suspended: reinstate |
| Errors | `REVISION_CONFLICT`, `INVALID_TRANSITION`: "Đơn này đã thay đổi" with a link to the new version. `OWN_SHOP`: "Bạn không thể tự xử lý shop của mình." |

## AD-03 Product review `/admin/products`

![AD-03](ad-03.png)

| | |
|---|---|
| Goal | Approve exactly what I have read |
| Flow | Queue, oldest first → detail → decision → back to the queue. Everything that a customer would read is on one page, with the alt text as visible text |
| Revision | Shown in the head and on the button. A conflict disables both decisions until the new revision is loaded |
| Later | Approved products: suspend. Suspended: reinstate, or "Nội dung đã đổi, cần gửi duyệt lại" |

## AD-04 Categories `/admin/categories`

![AD-04](ad-04.png)

| | |
|---|---|
| Goal | Build the tree and say what sellers must fill in |
| Components | Nested list with buttons to open and close; order and parent through the form, no drag and drop |
| Flow | Category at the left, attributes at the right, each attribute is saved on its own. Its values are sent in groups of at most 50; if a later group fails, the page names the values that are missing. "Chép từ danh mục khác" fills the form of one attribute, nothing is linked |
| Fixed | Code and type after the first save. Attributes and values are retired, never deleted |
| Warnings | Renaming a label works at once on approved products. A new required attribute only applies to the next submission |
| Errors | `CATEGORY_IN_USE`, `CATEGORY_DEPTH` "Tối đa 3 cấp.", `CATEGORY_NAME_TAKEN`, `LIMIT_REACHED`, `LAST_VALUE` "Cần còn ít nhất một giá trị." Another admin was faster: the input stays, as in AD-02 |

## Differences between the pictures and this text

- The pictures show 360 px and at most 980 px; sizes between and above follow the rules of the design system.
- The dialog for rejecting looks like the one for suspending in AD-02. The form for a new product, and the page of one shop on a phone, are described only.
