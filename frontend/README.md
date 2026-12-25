# CUN Frontend

React application. At this stage it has the design tokens, routing, an API client and one technical page that shows whether the backend
answers. There is no shop screen yet.

## Commands

From the repository root, in PowerShell. Activate the tools once per window ([setup](../docs/DEVELOPMENT_ENVIRONMENT.md)):

```powershell
. .\scripts\activate-dev.ps1
cd frontend
```

| Task | Command |
|---|---|
| Install exactly the versions of `package-lock.json` | `npm ci` |
| Start on <http://localhost:5173> | `npm run dev` |
| Check types | `npm run typecheck` |
| Check code rules | `npm run lint` |
| Check formatting; fix it | `npm run format:check`; `npm run format` |
| Check types and build into `dist/` | `npm run build` |
| Try the build on <http://localhost:4173> | `npm run preview` |

To see the page connected, start the [database](../infrastructure/README.md) and the [backend](../backend/README.md) first.
`npm ci` refuses another Node.js major version (`EBADENGINE`): activate the environment.

`/api` is forwarded to `http://localhost:8080` ([vite.config.ts](vite.config.ts)), by `dev` and `preview`. The browser sees one origin, so the backend needs no
CORS, and cookies work as they will behind nginx.

## Structure

[ARCHITECTURE.md](../docs/ARCHITECTURE.md#6-frontend) owns the rules. Present today:

```text
src/
├── main.tsx            Starts React
├── app/                App.tsx (providers), router.tsx, layouts/, pages/ (not found, error)
├── features/status/    The technical page and its query
└── shared/
    ├── api/client.ts   Requests and errors
    ├── theme/theme.css Design tokens, the only file with raw values
    └── ui/             Button, StatusMessage
```

Create a folder with its first real file. ESLint refuses an import from `shared` to a feature, from one feature to another, or from a feature to `app`.

## Styling

Use the token classes: `bg-surface`, `text-text-muted`, `text-h1`, `p-4`, `min-h-touch`. The default colours and sizes of Tailwind are removed, so
`bg-red-500` or `p-5` does **nothing**, without a warning. ESLint refuses raw colours and values in brackets, such as `p-[13px]`.

## Calling the backend

`getJson` in [client.ts](src/shared/api/client.ts) accepts only `application/json` and checks the body with a function that you pass, together with the HTTP status if it
matters. Otherwise it throws an `ApiError`:

| `kind` | Meaning | Tell the user |
|---|---|---|
| `unreachable` | No answer: network, 10 seconds without a result, connection cut, or a proxy that found no backend | Check the connection and try again |
| `problem` | A complete error in the [error format](../docs/API_CONTRACT.md#errors); decide by `code` | Text for that code, or a general one if the code is unknown |
| `invalid` | An answer that breaks the contract, for example HTML, or a status that contradicts the body | Something unexpected happened, with the request ID |

A `problem` needs the media type `application/problem+json`, the members of the contract, the same status in body and response, the same request ID in body and header, and
a code in capitals (`OUT_OF_STOCK`). A new business code needs no change in the client. On a good answer, a missing or malformed request ID is only left out:
it helps to find log lines and does not decide whether the data is right.

The error holds only the status, code and request ID after these checks. Its message is fixed. Do not log bodies, and do not store tokens: the session will be an `HttpOnly` cookie.
Requests that change data, with the CSRF header, come with the login in M2.

Use it through TanStack Query, as in [health.ts](src/features/status/api/health.ts). No automated tests exist yet; they start with M1-10.
