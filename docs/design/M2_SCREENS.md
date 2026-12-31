# M2 Screens: Login and Account

Status: **Accepted**: SF-13 to SF-16 with the brief of M2-08, SF-11 and SF-12 with that of M2-09; decision D12 of [M2_PLAN.md](../M2_PLAN.md#1-decisions-for-the-owner). All six are built; the text below wins over the pictures. The pictures come from [m2-screens.html](m2-screens.html), which
uses the values of the accepted [design tokens](../DESIGN_SYSTEM.md). It is a drawing, not application code. Names and addresses in it are invented.

## States and where they are drawn

| Screen | Normal | Loading | Error | Other |
|---|---|---|---|---|
| [SF-11](#sf-11-profile-accountprofile) | Drawn | Drawn | Drawn: wrong password | Success: text below |
| [SF-12](#sf-12-addresses-accountaddresses-new-idedit) | Drawn | As SF-11 | Drawn: not loaded, wrong field | Drawn: empty, confirm deletion |
| [SF-13](#sf-13-login-login) | Drawn | Button as SF-16 | Drawn: wrong data, too many tries | Locked: text below |
| [SF-14](#sf-14-register-register) | Drawn | Button as SF-16 | Drawn: two fields | — |
| [SF-15](#sf-15-forgotten-password-forgot-password) | Drawn | Button as SF-16 | Field as SF-14 | Drawn: confirmation |
| [SF-16](#sf-16-new-password-reset-passwordtoken) | — | Drawn: saving | Drawn: link invalid | — |

## Rules for all six

| Topic | Rule |
|---|---|
| Accessibility | Target WCAG 2.2 AA. Each field has a real label; hint and error are connected with `aria-describedby`, wrong fields have `aria-invalid`. One `h1`, which gets the focus after a page change. Skeletons are hidden from screen readers; one status text says "Đang tải" |
| Style | One column, one black primary button. Red only in the logo, the active menu item and errors. No picture beside the form: it would push the form down on phones and needs a licence |
| Header | Logo; on account pages also the account menu with the name and "Đăng xuất". Search, categories and cart come with M3 and M4. No dead links |
| Fields | Visible label above, hint between label and field, error below with an icon. No placeholder instead of a label |
| Validation | When leaving a field that was filled, and on submit. After an error, while typing. The server always checks again |
| Errors | Focus goes to the first wrong field. An error of the whole form is an alert above it, announced and focused |
| Saving | Button shows "Đang …", keeps the focus and ignores further clicks. Fields keep their text after any error; passwords too, except after a wrong login |
| Passwords | "Hiện / Ẩn" button instead of a second field. Pasting and password managers work (`autocomplete` below) |
| Unreachable, unexpected | "Không kết nối được. Hãy kiểm tra mạng rồi thử lại." or "Có lỗi xảy ra. Hãy thử lại." with the request ID in small text |
| Too many tries | Warning with the time from `Retry-After`, in minutes. The button stays usable |
| Keyboard | Order as on the page: field, "Hiện", next field, link, button. Enter submits. Targets at least 44 px. Visible focus ring |
| Sizes | Below 640 px: full width with 16 px at the sides. Above: 400 px for login forms; account pages with the menu at the side from 1024 px, as tabs below that |

**Navigation.** `/account/*` needs a login. A guest goes to `/login?next=…` and comes back afterwards. `next` is accepted only as a path of CUN: one leading `/`, not `//` or `\`. Somebody who is logged in and opens
`/login` or `/register` goes to `next` or the profile. While the user is being read, the page shows a skeleton, never a short flash of the login form. The guard is for convenience; the server decides.

**Session ends while a form is open** (changed by the owner for M2-09). The form and everything typed into it are removed, and the login opens with `next`. After the login the data is read from the server again; nothing of the old session comes back. If the same account only gets a new session, for example by a password change in another tab, the form stays.

## SF-13 Login `/login`

![SF-13](sf-13.png)

| | |
|---|---|
| Goal | Get back to what I was doing |
| Components | Field, PasswordInput, Alert, Button, Link |
| Flow | Submit → 200 → read the user again → `next` or profile |
| Fields | Email `autocomplete="username"`, password `current-password`. Only "missing" is checked here, so that old rules never block a login |
| Errors | `INVALID_CREDENTIALS`: neutral alert, password emptied and focused. `ACCOUNT_LOCKED`: "Tài khoản đang bị khoá." `RATE_LIMITED`: time and link to the reset |
| Messages on arrival | After a reset: "Đã đổi mật khẩu. Hãy đăng nhập." After an ended session: the reason |

## SF-14 Register `/register`

![SF-14](sf-14.png)

| | |
|---|---|
| Goal | Have an account with as little typing as possible |
| Components | As SF-13 |
| Flow | 201 → automatic login with the same data → `next` or profile. If only that login fails: SF-13 with the email filled in |
| Fields | Name `name`, email `email`, password `new-password` with the number of missing characters. Hint: "Ít nhất 15 ký tự. Một câu dễ nhớ cũng được." Longer than 72 bytes: "Mật khẩu quá dài." Common: "Mật khẩu này quá phổ biến." |
| Errors | `EMAIL_TAKEN` at the email field, with a link to login |

## SF-15 Forgotten password `/forgot-password`

![SF-15](sf-15.png)

| | |
|---|---|
| Goal | Receive a link |
| Components | Field, Alert, Button, Link |
| Flow | 202 → the same page shows the neutral confirmation, with focus on its heading. It never says whether the account exists |
| Errors | Email without `@`; `RATE_LIMITED` |

## SF-16 New password `/reset-password#token=…`

![SF-16](sf-16.png)

| | |
|---|---|
| Goal | Set a new password once |
| Components | PasswordInput, Alert, Button |
| Flow | Token is read into memory and removed from the address at once → submit → 204 → SF-13 with the success message. Reloading the page loses the token; opening the link in the email again works |
| Errors | No token or `RESET_LINK_INVALID`: the second picture, with the way to a new link. Rules for the password as in SF-14 |

## SF-11 Profile `/account/profile`

![SF-11](sf-11.png)

| | |
|---|---|
| Goal | Correct my name, change my password |
| Components | Account menu, two separate forms, Alert, Skeleton |
| Flow | Each form saves alone. Success is shown inside its section. After a password change both fields are empty, this device stays logged in |
| Errors | `CURRENT_PASSWORD_WRONG` at its field; `RATE_LIMITED` |
| Email | Read-only field with a reason, reachable by screen readers |
| After a password change | 204 alone proves no login: `GET /auth/me` follows. 200: success in the section. 401: login page with "Đã đổi mật khẩu". No answer: page "Không kết nối được" with the same message and nothing private. No answer to the change itself: "Chưa rõ mật khẩu đã được đổi hay chưa", never a repetition The text advises to look at the login, to log in again or to use "Quên mật khẩu?", never to send again. |
| New name saved, but `GET /auth/me` fails | Warning "Đã lưu tên hiển thị" with "phần đầu trang vẫn hiện tên cũ" and the button "Cập nhật phần đầu trang", which only reads (**Accepted**, owner, 2026-12-31) |

## SF-12 Addresses `/account/addresses`, `/new`, `/:id/edit`

![SF-12](sf-12.png)

| | |
|---|---|
| Goal | Have the right address ready for an order |
| Components | Address card, Badge, EmptyState, Field, Checkbox, ConfirmDialog, Skeleton, ErrorState |
| Flow | The form is a page with its own address, so Back works on phones. After saving: back to the list with focus on the saved card |
| Default | The first address becomes the default; its checkbox is ticked and explained. The present default cannot be unticked: choose another one. "Đặt làm mặc định" opens the form with the box ticked and changes nothing by itself. Deleting the default chooses no other one. Without a default the list says "Hãy chọn địa chỉ mặc định" |
| Delete | Native dialog that names the address and the effect. Orders are mentioned from M5 on, when they exist. Escape and "Giữ lại" close it; focus starts at "Giữ lại" and returns to the button, or to the heading if the card is gone |
| Changed elsewhere | The list is read again before saving. If the address is no longer the one that was opened, nothing is sent and the person loads it again. A small gap stays: [API_CONTRACT.md](../API_CONTRACT.md#m2--identity) |
| Limits | At 20 addresses the button is replaced by an explanation. An address deleted elsewhere: "Địa chỉ này không còn." and the list again |
| Fields | `name`, `tel`, `address-level1`, `address-level2`, `street-address`; rules in [M2_PLAN.md](../M2_PLAN.md#8-delivery-address) |

## Checked in the drawing

Rendered in Chrome with frames of 600, 720 and 360 px. Colours are pairs from the contrast table of the design system. All six are checked as real pages: keyboard, zoom and 320 to 1280 px ([how](../TESTING_STRATEGY.md#tests-in-a-real-browser)). **Not checked:** screen readers.
