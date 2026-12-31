# CUN Infrastructure

Runs CUN in containers on this computer: nginx with the frontend, the backend, PostgreSQL 18, and Mailpit, which catches all emails. For daily programming, start only the database and Mailpit.
This is a base for a later deployment, **not** a production system: there is no HTTPS, backup or monitoring.

```text
Browser -> 127.0.0.1:8088 -> web (nginx) -> backend (Spring Boot) -> db (PostgreSQL) <- 127.0.0.1:5432, for development
                             static files   no port on the computer
                                            -> mail (Mailpit) <- 127.0.0.1:8025, page with all emails
```

## First start

From the repository root, in PowerShell 7. This gives your copy of the repository its own Compose project and random passwords. It changes nothing when they exist:

```powershell
pwsh -File scripts/init-workspace.ps1
```

Did you already use CUN before M1-09 was merged? Then do [this once](#a-copy-from-before-this-change) to keep your database. Now start Docker Desktop and choose:

**Complete system.** Builds the images from the current files and opens <http://localhost:8088>. The first build takes some minutes:

```powershell
docker compose -f infrastructure/compose.yaml up -d --build --wait
```

**Development.** Only the database and Mailpit; then start the [backend](../backend/README.md) and the [frontend](../frontend/README.md) by hand, with live reload on
<http://localhost:5173>:

```powershell
docker compose -f infrastructure/compose.yaml up -d --wait db mail
```

Both use the same database volume. The command returns when every service is healthy: the application role can log in to `db`, `backend` answers health with 200, `web` serves the page.

The image build runs no tests. Before you hand out an image, run `mvnw clean verify` and `npm run test:run` on the same commit.

## Settings files

| File | Contains | Read by |
|---|---|---|
| `.env` | Project of this copy (`CUN_PROJECT`), password of `cun_admin` | Compose and the scripts only |
| `.env.backend` | Passwords of `cun_migration` and `cun_app`, ports `CUN_DB_PORT`, `CUN_WEB_PORT`, `CUN_SMTP_PORT` and `CUN_MAIL_PORT` | Compose and the backend (profile `dev`) |

Git ignores both, and the empty-looking `.env.workspace-...` next to them ([why](#which-copy-owns-which-data)). Keep the administrator password out of `.env.backend` and out of the variables of the window that starts the backend.
The separation keeps it out of the configuration of the application. It is **not** protection by the operating system: any program that runs
under your Windows account can still read both files.

Nothing in this folder marks a database as a test database, and nothing should. Only `mvnw verify` and `scripts/test-database.ps1` do that, each inside its own
temporary container. Database tests refuse every database without the mark of the current run, including this one.

`compose.yaml` is the file to start. It includes `database.yaml`, `mail.yaml` and `app.yaml` together with `.env.backend` and the identity file.

In containers, Compose gives each password as a file in `/run/secrets`. The backend container gets two of them, and Spring reads every file there as a setting
(`SPRING_CONFIG_IMPORT=configtree:/run/secrets/`). So `docker inspect` shows no password. The frontend image gets none.

## Daily use

| Task | Command |
|---|---|
| Start only the database and Mailpit | `docker compose -f infrastructure/compose.yaml up -d --wait db mail` |
| Start everything, with the current code | `docker compose -f infrastructure/compose.yaml up -d --build --wait` |
| Check through nginx | `curl.exe -i http://localhost:8088/api/actuator/health` |
| Status | `docker compose -f infrastructure/compose.yaml ps` |
| Log of `db`, `backend`, `web` or `mail` | `docker compose -f infrastructure/compose.yaml logs backend` |
| Stop everything and free memory; data is kept | `docker compose -f infrastructure/compose.yaml down` |
| Open SQL as the application role | `docker compose -f infrastructure/compose.yaml exec db bash -c 'PGPASSWORD=$(cat /run/secrets/db_app_password) psql -h 127.0.0.1 -U cun_app cun'` |
| Test the complete system in a temporary copy | `pwsh -File scripts/test-stack.ps1` |
| Test that this test notices mistakes | `pwsh -File scripts/test-stack-failures.ps1` |
| Empty the database of this copy, with a confirmation | `pwsh -File scripts/reset-database.ps1` |
| Test that copies never share data, with temporary copies | `pwsh -File scripts/test-workspaces.ps1` |
| Test the database setup on a temporary database | `pwsh -File scripts/test-database.ps1`, in an activated window |
| Test that this test notices failing Docker commands | `pwsh -File scripts/test-database-failures.ps1` |

`mvnw verify` also uses `database.yaml` (image, settings) and both scripts in `postgres/`, but not Compose, the port, the volume or the settings files.
After a change in this folder or in a Dockerfile, run the scripts above as well.

Nothing starts together with Docker Desktop.

| Service | Memory limit | Measured without load | Image |
|---|---|---|---|
| `db` | 512 MB | about 55 MB | 316 MB |
| `backend` | 1 GB, half of it for the Java heap | about 225 MB | 286 MB |
| `web` | 128 MB | about 4 MB | 21 MB |
| `mail` | 128 MB | about 10 MB | 27 MB |

## Emails

<http://localhost:8025> shows every email that CUN sends. Nothing is delivered, whatever the address is, and the emails disappear with the container.

- Whoever opens this page can use every reset link in it. So it listens on this computer only, answers only to the name `localhost`, and must not run on a server.
- [mailpit/Dockerfile](mailpit/Dockerfile) takes only the program out of the published image. For another version, change the number there; Dependabot proposes it.
- The complete system writes links to <http://localhost:8088>, or the port in `CUN_WEB_PORT`. The link opens the page for the new password there.

## First admin

The account must exist already: register it first. The command needs your terminal, the password of the account and the code that it sends to its address. With the complete system running:

```powershell
docker compose -f infrastructure/compose.yaml run --rm backend --cun.command=grant-first-admin
```

It shows the account, its registration and the database, and changes something only after you type `GRANT ADMIN`. It works once: with an admin in the database it refuses. Three mistakes end it. Afterwards, log in again.
Exit code 0 means that the role was granted, 1 that nothing was changed, 2 an unknown command.

## nginx

[nginx.conf](nginx/nginx.conf) decides by the address:

| Address | Answer |
|---|---|
| `/api` and below | From the backend, unchanged: path, status, body, cookies, CSRF header, request ID |
| `/api/v1/auth/register` | The same, but at most 6 requests at once and then one every 12 seconds per address. Bodies have at most 64 KiB. Over that, nginx answers 429 or 413 itself, in the [error format](../docs/API_CONTRACT.md#errors) |
| `/api/v1/auth/login` | The same, but at most 11 requests at once and then one every 6 seconds per address. Same limit for the body |
| `/api/v1/auth/password-reset-requests` | As for registration |
| `/api/v1/auth/password-resets` | As for login |
| `/assets/...` | File with a hash in its name; browsers keep it for a year. Missing: 404 |
| Other file names, such as `/x.js` | The file, or 404. Never the start page |
| Everything else | `index.html`, which browsers check each time. React Router shows the page or "not found" |

- **502** without `X-Request-ID` comes from nginx: the backend is not running. The page itself still opens.
- **429** comes from nginx (`Retry-After: 12` for registration and requests for a link, `6` for login and use of a link) or from the backend, which counts registrations, failed logins and requests for a link. In the access log, `upstreamStatus` is empty if it was nginx. nginx forgets its counts at a restart, the backend does not.
- **413** for these four addresses comes from nginx, before the backend is asked. The limit is set only for these addresses. An address for uploads gets its own `client_max_body_size` and its own answer; without one, nginx refuses over 1 MiB with an HTML page.
- In Docker Desktop all browsers of this computer have the same address, so they share the limits of nginx and those per address in the backend.
- **Cookies.** This setup uses plain HTTP on this computer, so `app.yaml` activates the profile `local-http`: cookie `CUN_SESSION` without `Secure`. A server must not use this profile (M9).
- nginx replaces `X-Forwarded-For`, and the backend trusts it. Never publish a port of the backend, and do not put another proxy in front without changing both.
- After the backend container is replaced, 502 can last a few seconds longer than the start of the backend (measured: up to 3.4).
- An answer that breaks off stays incomplete for the browser. The access log of nginx still shows its status 200; the reason is in the log of the backend, under the same request ID.
- The logs contain no query string, cookie or header. For that reason the error log of nginx is almost silent: its messages quote the query string.

## Go back to an earlier version

Containers are replaced, never changed. Check out the earlier commit and run the command for the complete system again. The data stays. Database migrations are **not**
undone: go back only to a version that works with the current schema, or write a new migration.

## Roles

| Role | Used by | May |
|---|---|---|
| `cun_admin` | Only the container, once, to create the rest | Everything. Never put this password into the backend |
| `cun_migration` | Flyway | Create and change objects in schema `cun` |
| `cun_app` | Running application | Read tables of schema `cun`, and write where a migration allows it |

The exact privileges and the reasons are in [DATABASE_DESIGN.md](../docs/DATABASE_DESIGN.md#8-roles-and-privileges).

## Data

The data is in the Docker volume `<project>_db-data`, for example `cun-1a2b3c4d5e6f_db-data`. It survives stopping, restarting and removing the container. `docker compose down` keeps it.

### Which copy owns which data

| Term | Meaning here |
|---|---|
| Compose project | Name in front of all containers, networks and the volume. Same name means same containers and same data, whatever the folder |
| Identity of this copy | `CUN_PROJECT` in `.env`, and the file `.env.workspace-<project>` with the path of the folder. Git ignores both, so a new clone has none |
| Ownership of a volume | Docker stores the project name on it, not the folder. The scripts compare both |

Both parts are files, so every new window finds the same project. There is no default: Compose refuses a copy without identity, and a name for which this copy has no identity file.

- **A second copy:** clone it and run `init-workspace.ps1` there. To run both at the same time, change all four ports in its `.env.backend`.
- **Never copy** the `.env*` files to another copy. For a copied or moved folder, `init-workspace.ps1` explains what to do. Stop CUN before you move a folder.
- **Never set `COMPOSE_PROJECT_NAME`.** With this variable `up` is refused, but `ps`, `stop` and `down` of Compose ignore the refusal and act on the project of that name; `down --volumes` would delete its
  data. No file of CUN can prevent this. `activate-dev.ps1` therefore removes the variable from its window, and `init-workspace.ps1` warns about it.

### A copy from before this change

Until M1-09 every copy used the project `cun`. Compose now refuses to start such a copy until you decide. In the **one** copy whose passwords belong to that database:

```powershell
pwsh -File scripts/init-workspace.ps1 -ExistingProject cun
```

It adds one line to `.env` and creates the identity file. Passwords, the volume `cun_db-data` and its content stay; nothing is renamed or copied. For any other old copy, delete its `.env` and `.env.backend` and run the script
without the parameter: it gets a new, empty database.

### Empty the database

**This deletes all data of this copy and cannot be undone.** Use it only in development:

```powershell
pwsh -File scripts/reset-database.ps1
```

It shows folder, project, volume and its age, and deletes only after you type the name of the project. It refuses when the volume or a container on it belongs to another folder, or when a variable of the window names another project.
Do not use `docker compose down --volumes` instead: it asks nothing. The scripts prevent mistakes. They cannot stop somebody who gives Docker the command to delete a volume.

To remove only the images of CUN: `docker compose -f infrastructure/compose.yaml down --rmi local`. The data stays.

A new major version of PostgreSQL cannot read the old files. It needs a dump and restore, or an empty volume.

## Common problems

| Message | Cause and solution |
|---|---|
| `CUN database was not started: ...` in the log | The password named in the message is missing, too short or repeated. Correct it, then run `up -d --wait --force-recreate`: Compose does not notice that only a password changed |
| `this copy of the repository has no identity yet` | Run `pwsh -File scripts/init-workspace.ps1`. It never guesses which old database is yours |
| `.env.workspace-...: The system cannot find the file` or `not found` | The name of the project does not belong to this copy. Look for `COMPOSE_PROJECT_NAME` or `CUN_PROJECT` in the window (`Remove-Item Env:COMPOSE_PROJECT_NAME`) and for `-p` in the command |
| `password authentication failed for user "cun_app"` | The passwords of this copy do not belong to this database. **Do not delete the volume yet:** first find out whose it is. `docker volume inspect <project>_db-data` shows project and age; look for another copy of the repository with the same project. Restore the right settings files. Only if the data is yours and not needed: [reset it](#empty-the-database) |
| `Bind for 127.0.0.1:5432 failed` or `port is already allocated` | Another PostgreSQL uses the port. Set another `CUN_DB_PORT` in `.env.backend` |
| `Bind for 127.0.0.1:8088 failed`, `:1025` or `:8025` | Another program uses the port. Set `CUN_WEB_PORT`, `CUN_SMTP_PORT` or `CUN_MAIL_PORT` in `.env.backend` |
| No email arrives | `logs backend` has a line "Reset link not sent" with the reason, but without the address |
| `This command needs an interactive terminal` | Type the command for the first admin yourself in a window, without `-T`, a pipe or a file |
| `dependency failed to start` or `container ... exited` | Read the log of the named service. It does not restart by itself, so the first error stays visible |
| The page says "Backend chưa sẵn sàng" | The backend runs, the database does not: `up -d --wait db`. The backend recovers by itself. Rarely the first check after that still fails; it needed up to 7 seconds. Press the button again |
| The page says "Không kết nối được backend" | `ps` and `logs backend` |
| The image build does not find a file, or a setting is missing in the container | `.dockerignore` allows files by name. Add the new file there; `test-stack.ps1 -Part Images` names it |
| The page shows old code | Images contain the code of the last build. Add `--build` |
| `.env.backend` cannot be found | Run `pwsh -File scripts/init-workspace.ps1` |
| `SHOW log_error_verbosity` says `default`, or the log of the database has `DETAIL:` lines | The container is from before M2-01, and its log can contain email addresses. Replace it once: `docker compose -f infrastructure/compose.yaml up -d --wait --force-recreate db`. The data stays |
| Container is unhealthy or stops at the first start | Read the log. After a failed first start the volume can be half prepared: [reset it](#empty-the-database) |
| Cannot connect to the Docker daemon | Start Docker Desktop |
