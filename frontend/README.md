# CUN Frontend

React application. At this stage it has the design tokens, routing, an API client, login, registration, password reset, profile and addresses, and one technical page that shows whether the
backend answers. There is no shop screen yet.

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
| Test again after each change | `npm test` |
| Test once, with an exit code | `npm run test:run` |
| Test in a real browser (Edge or Chrome) | `npm run test:browser` |
| Write the types after a change of `docs/openapi.json` | `npm run api:types` |
| Check types | `npm run typecheck`; `npm run typecheck:browser` |
| Check code rules | `npm run lint` |
| Check formatting; fix it | `npm run format:check`; `npm run format` |
| Check types and build into `dist/` | `npm run build` |
| Try the build on <http://localhost:4173> | `npm run preview` |

To see the page connected, start the [database](../infrastructure/README.md) and the [backend](../backend/README.md) first.
`npm ci` refuses another Node.js major version (`EBADENGINE`): activate the environment.

`/api` is forwarded to `http://localhost:8080` ([vite.config.ts](vite.config.ts)), by `dev` and `preview`. The browser sees one origin, so the backend needs no
CORS, and cookies work as they do behind nginx.

[Dockerfile](Dockerfile) puts `dist/` into an nginx image; the [complete system](../infrastructure/README.md) serves it on <http://localhost:8088>. The build runs the type check, not the
tests. Never pass a secret to it: everything in `dist/` is public. Vite and Node.js are not in the final image.
A new type of source file, such as `.svg`, must be allowed in [.dockerignore](.dockerignore).

## Structure

[ARCHITECTURE.md](../docs/ARCHITECTURE.md#6-frontend) owns the rules. Present today:

```text
src/
├── main.tsx            Starts React
├── app/                App.tsx (providers), router.tsx, layouts/, pages/ (not found, error)
├── features/status/    The technical page and its query
├── features/auth/      Login, registration, password reset, route guards, account menu
├── features/account/   Profile, password change, addresses
└── shared/
    ├── api/            client.ts (requests and errors), csrf.ts, generated/ (types, do not edit)
    ├── session/        Who is logged in, for all tabs
    ├── lib/            Zod, rules for fields and passwords, texts for errors
    ├── theme/theme.css Design tokens, the only file with raw values
    └── ui/             Button, TextField, PasswordField, Alert and others
test/                   Help for tests: MSW server, model of the backend, rendering, setup, tests with real connections
browser/                Tests in a real browser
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

The error holds only the status, code, request ID, names of refused fields and waiting time after these checks. Its message is fixed. Do not log bodies, and do not store tokens.

### Changes and data of the user

`sendJson` needs the CSRF token, and only the [session coordinator](../docs/ARCHITECTURE.md#session-in-the-browser) gives it. So no request with a change can leave past it:

```tsx
const coordinator = useCoordinator();
await coordinator.send(requestPasswordReset({ email })); // a change
await coordinator.change((send) => send(login({ email, password }))); // starts, ends or replaces the session
await coordinator.read(() => getAddresses()); // data of the user
```

Pages below `RequireLogin` use [useAccount and useAccountQuery](src/shared/session/account.tsx) instead. They bind the work to the account for which the page was drawn, and read again after a new session.

Never call `change`, `send` or `refresh` inside the work that you pass to `change`: it would wait for itself. A query for data that belongs to nobody gets `meta: { public: true }`; all
others are removed when the session changes. The mark is forbidden for data that depends on the account, the role or a right.

`refresh` never fails, so it proves nothing. `read` does: it fails when nobody can confirm the session. Follow the
[rules for a query with data of the user](../docs/ARCHITECTURE.md#session-in-the-browser). Decide by an error code only with `hasCode`, and add a new code to `STATUS_OF` in
[client.ts](src/shared/api/client.ts). Do not use `useMutation` for passwords, because its cache keeps them.

Use it through TanStack Query, as in [health.ts](src/features/status/api/health.ts).

## Tests

A test lies next to its file as `*.test.ts(x)`. Vitest runs it in jsdom, a simulated browser without layout. Find elements as a user does: by role, label or text.

```tsx
backendAnswers(() => answer({ status: 503, body: { status: 'DOWN' } }));
const user = renderWithQueries(<StatusPage />);
await user.click(await screen.findByRole('button', { name: 'Kiểm tra lại' }));
```

- MSW answers at the network boundary, so the real `client.ts` runs. There are **no default answers**: a request that the test did not announce fails the test, and
  nothing reaches a real backend.
- [client.test.ts](src/shared/api/client.test.ts) holds the contract cases. A mock cannot break a connection in the middle, so
  [test/transport](test/transport/client.test.ts) uses a real server on this computer for that, for the timeout and for cancelling.
- Answers, pages, globals and the query cache are new for each test ([setup.ts](test/setup.ts)).
- ESLint refuses test code in production code.

`renderApp('/login')` with `startBrowser()` runs the whole application against a [model of the backend](test/fakeBackend.ts) with sessions and CSRF tokens. The [browser tests](../docs/TESTING_STRATEGY.md#tests-in-a-real-browser) use the same model.

These tests do not prove that the backend really answers like this. After a change of the client, the proxy, the theme or a page, also run `npm run test:browser` and follow the [browser checklist](../docs/TESTING_STRATEGY.md#browser-checklist).
