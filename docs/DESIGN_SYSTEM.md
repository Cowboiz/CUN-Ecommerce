# Design System

| Part | Status |
|---|---|
| Black, red and neutral palette, token baseline, type and component guidelines | Accepted by the owner, 2026-12-24 |
| Added tokens and usage limits from the contrast check (marked ＋), Inter | Accepted by the owner, 2026-12-25 |
| Values marked ◇, added for the implementation in M1-07 | Accepted by the owner, 2026-12-25 |
| Contrast ratios in this file | Verified by calculation (WCAG formula) |
| Tokens in code | Implemented in M1-07: [theme.css](../frontend/src/shared/theme/theme.css) |
| Appearance of real components | Button and status message exist; others are validated in M2–M3 |

## 1. Colour

Components use **semantic names only**. Raw hex values appear in one theme file.

### Base

| Token | Value | Use |
|---|---|---|
| `color-text` | `#111111` | Main text |
| `color-text-muted` | `#71717A` | Secondary text on background or surface |
| `color-background` | `#FAFAFA` | Page |
| `color-surface` | `#FFFFFF` | Cards, tables, dialogs |
| `color-surface-muted` ＋ | `#F4F4F5` | Table headers, skeletons, neutral badges |
| `color-border` | `#E4E4E7` | Decorative lines and card edges |
| `color-border-control` ＋ | `#85858D` | Edges of inputs, checkboxes and outline buttons |
| `color-text-on-muted` ◇ | `#3F3F46` | Text on `color-surface-muted`; the value comes from the contrast check below |
| `color-text-inverse` ◇ | `#FFFFFF` | Text on `color-action` and `color-brand` |
| `color-action` | `#111111`, white text | Standard primary button |
| `color-action-hover` ◇ | `#3F3F46` | Hover, pressed and busy |
| `color-brand` | `#DC2626`, white text | Purchase buttons, active state, logo mark |
| `color-brand-hover` ＋ | `#B91C1C` | Hover and pressed |
| `color-overlay` ◇ | `#111111` at 50% | Behind dialogs (M2-09) |
| `color-focus` ＋ | `#111111` with a 2 px white gap | Focus ring |

### Status

| Token | Strong: icons, large shapes | Text ＋ | Background ＋ |
|---|---|---|---|
| `success` | `#16A34A` | `#15803D` | `#F0FDF4` |
| `warning` | `#D97706` | `#B45309` | `#FFFBEB` |
| `error` | `#DC2626` | `#B91C1C` | `#FEF2F2` |
| `info` | `#2563EB` | `#2563EB` | `#EFF6FF` |

### Contrast check

WCAG 2.2 AA needs 4.5:1 for normal text and 3:1 for large text, icons and control edges.

| Pair | Ratio | Result |
|---|---|---|
| `#111111` on `#FAFAFA` | 18.09 | Pass |
| `#71717A` on white / `#FAFAFA` | 4.83 / 4.63 | Pass |
| `#71717A` on `#F4F4F5` | 4.40 | **Fails for normal text**: use `#3F3F46` (9.50) there |
| White on `#3F3F46` | 10.44 | Pass |
| White on `#DC2626` | 4.83 | Pass |
| White on `#B91C1C` | 6.47 | Pass |
| `#DC2626` on `#111111` | 3.91 | **Large text and icons only** |
| `#16A34A` on white | 3.30 | **Not for normal text**: use `#15803D` (5.02) |
| `#D97706` on white | 3.19 | **Not for normal text**: use `#B45309` (5.02) |
| `#2563EB` on white | 5.17 | Pass |
| `#E4E4E7` on white | 1.27 | Decorative only; it cannot be the only edge of an input |
| `#85858D` on white / `#FAFAFA` | 3.66 / 3.51 | Pass for control edges |
| Status text on its own background | 4.75–5.91 | Pass |

### Brand red and error red are the same colour

The owner's palette uses `#DC2626` for both. To keep them distinct:

1. Errors always have an icon and text, and use the darker `#B91C1C` for the text.
2. Destructive buttons ("Delete", "Suspend") are outlined with red text. They are never filled red like "Buy".
3. At most one filled red button per view. Other primary buttons are black.
4. Red is not used for discounts or decoration in MVP.

Status is never shown by colour alone.

## 2. Typography

**Inter** was chosen from the two preferred fonts: it stays clear at small sizes in dense tables and offers
tabular figures for prices. Both Inter and Manrope provide a Vietnamese subset and an open licence (checked). The font is
hosted with the application, so no request goes to a third party.

| Token | Size / line height | Weight | Use |
|---|---|---|---|
| `display` | 40 / 48, mobile 30 / 38 | 700 | Homepage hero |
| `h1` | 30 / 38, mobile 24 / 32 | 700 | Page title |
| `h2` | 22 / 30 | 600 | Section |
| `h3` | 18 / 26 | 600 | Card or panel |
| `body` | 16 / 24 | 400 | Text, form fields |
| `body-sm` | 14 / 20 | 400 | Tables, secondary text |
| `caption` | 12 / 16 | 500 | Badges only, never essential information |

Line height leaves room for stacked Vietnamese marks (ế, ộ, Ẫ). Avoid all-capital sentences. Prices use tabular figures
and Vietnamese format: `1.250.000 ₫`.

## 3. Space, shape and movement

| Token group | Values |
|---|---|
| Spacing | 4, 8, 12, 16, 24, 32, 48, 64 px |
| Radius | 6 (inputs, badges), 8 (buttons, cards), 12 (dialogs) |
| Shadow | None on cards; one small shadow for menus, one medium for dialogs. ◇ Values: `0 4px 12px` black 8%, `0 12px 32px` black 16%; first used in M2-09 |
| Breakpoints | 640 and 1024 px ([ranges](UI_UX_GUIDELINES.md#6-responsive-strategy)) |
| Movement | 150 ms for hover, 200 ms for panels; none when the user prefers reduced motion |
| Content width | Storefront up to 1280 px; a page with one form 400 px (`max-w-form`); Seller Center and Admin use the available width |
| Touch target | 44 × 44 px on touch layouts |

Icons: Lucide, 20 px, 1.5 px stroke. An icon without visible text needs an accessible name.

## 4. Component inventory

Built only when a screen first needs it.

| Group | Components | First |
|---|---|---|
| Actions | Button (primary, outline and destructive exist; brand, ghost), IconButton, Link | M1 |
| Form | Field (label, hint, error), Input, PasswordInput, Textarea, Select, Checkbox, Radio, Switch, QuantityStepper, PriceInput, ImageUploader | M2–M4 |
| Feedback | StatusMessage (exists), Alert, Toast, Badge, Skeleton, EmptyState, ErrorState, ProgressSteps | M1–M2 |
| Overlay | Dialog, ConfirmDialog (optional reason), Drawer, Menu, Tooltip | M2–M3 |
| Navigation | Header, Footer, Breadcrumb, Tabs, Pagination, Sidebar | M2–M3 |
| Data | DataTable (sort, filter, paging, row actions), DescriptionList, StatCard, Timeline | M3–M5 |
| Commerce | ProductCard, ProductGallery, VariantPicker, Price, StockIndicator, CartGroup, OrderSummary, StatusBadge | M3–M5 |

M2-09 needs no library: `ConfirmDialog` is the native `<dialog>`, which keeps the focus and handles Escape by itself, and the account menu is a button that shows a list of links. Exist since then too: Checkbox, EmptyState,
Alert, Skeleton. Selects, comboboxes and menus with arrow keys are harder: evaluate an accessible unstyled library when a screen needs one (dependency decision, Proposed).

### StatusBadge mapping

One map in the code, used by all three areas.

| Tone | Statuses |
|---|---|
| Neutral | DRAFT, CREATED (payment attempt), UNLISTED, ARCHIVED, CANCELLED, EXPIRED |
| Info | PENDING_REVIEW, PENDING (shop), PENDING_CONFIRMATION, CONFIRMED, SHIPPED |
| Warning | PENDING_PAYMENT, COD not collected, refund REQUIRED, UNRESOLVED |
| Success | APPROVED, ACTIVE, PAID, SUCCEEDED, DELIVERED, COD collected, refund COMPLETED |
| Error | REJECTED, SUSPENDED, DELIVERY_FAILED, FAILED |

## 5. Themes

Light only. Tokens are CSS variables, so a dark theme could later redefine them without touching components. It would need its
own contrast check.
