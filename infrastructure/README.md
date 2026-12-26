# CUN Infrastructure

Runs CUN in containers on this computer: nginx with the frontend, the backend, and PostgreSQL 18. For daily programming, start only the database.
This is a base for a later deployment, **not** a production system: there is no HTTPS, backup or monitoring.

```text
Browser -> 127.0.0.1:8088 -> web (nginx) -> backend (Spring Boot) -> db (PostgreSQL) <- 127.0.0.1:5432, for development
                             static files   no port on the computer
```

## First start

From the repository root, in PowerShell, with Docker Desktop running. This creates the two settings files with random passwords, if they do not exist:

```powershell
foreach ($file in '.env', '.env.backend') { if (-not (Test-Path infrastructure/$file)) { Get-Content infrastructure/$file.example | ForEach-Object { if ($_ -match '_PASSWORD=$') { $_ + [guid]::NewGuid().ToString('N') } else { $_ } } | Set-Content -Encoding ascii infrastructure/$file } }
```

**Complete system.** Builds the images from the current files and opens <http://localhost:8088>. The first build takes some minutes:

```powershell
docker compose -f infrastructure/compose.yaml up -d --build --wait
```

**Development.** Only the database; then start the [backend](../backend/README.md) and the [frontend](../frontend/README.md) by hand, with live reload on
<http://localhost:5173>:

```powershell
docker compose -f infrastructure/compose.yaml up -d --wait db
```

Both use the same database volume. The command returns when every service is healthy: the application role can log in to `db`, `backend` answers health with 200, `web` serves the page.

The image build runs no tests. Before you hand out an image, run `mvnw clean verify` and `npm run test:run` on the same commit.

## Settings files

| File | Contains | Read by |
|---|---|---|
| `.env` | Password of `cun_admin` | Compose only |
| `.env.backend` | Passwords of `cun_migration` and `cun_app`, ports `CUN_DB_PORT` and `CUN_WEB_PORT` | Compose and the backend (profile `dev`) |

Git ignores both. Keep the administrator password out of `.env.backend` and out of the variables of the window that starts the backend.
The separation keeps it out of the configuration of the application. It is **not** protection by the operating system: any program that runs
under your Windows account can still read both files.

Nothing in this folder marks a database as a test database, and nothing should. Only `mvnw verify` and `scripts/test-database.ps1` do that, each inside its own
temporary container. Database tests refuse every database without the mark of the current run, including this one.

`compose.yaml` is the file to start. It includes `database.yaml` and `app.yaml` together with `.env.backend`.

In containers, Compose gives each password as a file in `/run/secrets`. The backend container gets two of them, and Spring reads every file there as a setting
(`SPRING_CONFIG_IMPORT=configtree:/run/secrets/`). So `docker inspect` shows no password. The frontend image gets none.

## Daily use

| Task | Command |
|---|---|
| Start only the database | `docker compose -f infrastructure/compose.yaml up -d --wait db` |
| Start everything, with the current code | `docker compose -f infrastructure/compose.yaml up -d --build --wait` |
| Check through nginx | `curl.exe -i http://localhost:8088/api/actuator/health` |
| Status | `docker compose -f infrastructure/compose.yaml ps` |
| Log of `db`, `backend` or `web` | `docker compose -f infrastructure/compose.yaml logs backend` |
| Stop everything and free memory; data is kept | `docker compose -f infrastructure/compose.yaml down` |
| Open SQL as the application role | `docker compose -f infrastructure/compose.yaml exec db bash -c 'PGPASSWORD=$(cat /run/secrets/db_app_password) psql -h 127.0.0.1 -U cun_app cun'` |
| Test the complete system in a temporary copy | `pwsh -File scripts/test-stack.ps1` |
| Test that this test notices mistakes | `pwsh -File scripts/test-stack-failures.ps1` |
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

## nginx

[nginx.conf](nginx/nginx.conf) decides by the address:

| Address | Answer |
|---|---|
| `/api` and below | From the backend, unchanged: path, status, body, cookies, CSRF header, request ID |
| `/assets/...` | File with a hash in its name; browsers keep it for a year. Missing: 404 |
| Other file names, such as `/x.js` | The file, or 404. Never the start page |
| Everything else | `index.html`, which browsers check each time. React Router shows the page or "not found" |

- **502** without `X-Request-ID` comes from nginx: the backend is not running. The page itself still opens.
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

The data is in the Docker volume `cun_db-data`. It survives stopping, restarting and removing the container.

### A second copy of the repository

The project is called `cun` in every copy on this computer, so all copies share containers and this volume. A second copy with its own new passwords cannot log in, and
`down --volumes` there deletes the data of the first copy. Give the second copy its own name **before the first Compose command, in every window**:

```powershell
$env:COMPOSE_PROJECT_NAME = 'cun-second'
```

Its volume is then `cun-second_db-data`. To run both copies at the same time, also change `CUN_DB_PORT` and `CUN_WEB_PORT` in its `.env.backend`. The test scripts always use names of their own.

### Empty the database

To start again with an empty database, use the command below. **It deletes all local CUN data and cannot be undone.** Use it only in development.

```powershell
docker compose -f infrastructure/compose.yaml down --volumes
```

To remove only the images of CUN: `docker compose -f infrastructure/compose.yaml down --rmi local`. The data stays.

A new major version of PostgreSQL cannot read the old files. It needs a dump and restore, or an empty volume.

## Common problems

| Message | Cause and solution |
|---|---|
| `CUN database was not started: ...` in the log | The password named in the message is missing, too short or repeated. Correct it, then run `up -d --wait --force-recreate`: Compose does not notice that only a password changed |
| `password authentication failed for user "cun_app"` | A password was changed after the database was created, or this is a [second copy](#a-second-copy-of-the-repository) of the repository. Restore the old password or, if the data is not needed, delete the volume |
| `Bind for 127.0.0.1:5432 failed` or `port is already allocated` | Another PostgreSQL uses the port. Set another `CUN_DB_PORT` in `.env.backend` |
| `Bind for 127.0.0.1:8088 failed` | Another program uses the port. Set `CUN_WEB_PORT` in `.env.backend` |
| `dependency failed to start` or `container ... exited` | Read the log of the named service. It does not restart by itself, so the first error stays visible |
| The page says "Backend chưa sẵn sàng" | The backend runs, the database does not: `up -d --wait db`. The backend recovers by itself. Rarely the first check after that still fails; it needed up to 7 seconds. Press the button again |
| The page says "Không kết nối được backend" | `ps` and `logs backend` |
| The image build does not find a file, or a setting is missing in the container | `.dockerignore` allows files by name. Add the new file there; `test-stack.ps1 -Part Images` names it |
| The page shows old code | Images contain the code of the last build. Add `--build` |
| `.env.backend` cannot be found | Create the settings files as shown above |
| Container is unhealthy or stops at the first start | Read the log. After a failed first start the volume can be half prepared: delete it as shown above |
| Cannot connect to the Docker daemon | Start Docker Desktop |
