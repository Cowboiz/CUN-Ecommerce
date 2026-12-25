# CUN Infrastructure

Local development services. For now this is one PostgreSQL 18 database, reachable only from this computer.

## First start

From the repository root, in PowerShell, with Docker Desktop running. This creates the two settings files with random passwords, if they do not exist:

```powershell
foreach ($file in '.env', '.env.backend') { if (-not (Test-Path infrastructure/$file)) { Get-Content infrastructure/$file.example | ForEach-Object { if ($_ -match '_PASSWORD=$') { $_ + [guid]::NewGuid().ToString('N') } else { $_ } } | Set-Content -Encoding ascii infrastructure/$file } }
```

```powershell
docker compose -f infrastructure/compose.yaml up -d --wait
```

`Healthy` means that the application role can log in. Then start the backend as described in [backend/README.md](../backend/README.md);
Flyway creates the rest.

## Settings files

| File | Contains | Read by |
|---|---|---|
| `.env` | Password of `cun_admin` | Compose only |
| `.env.backend` | Passwords of `cun_migration` and `cun_app`, port | Compose and the backend (profile `dev`) |

Git ignores both. Keep the administrator password out of `.env.backend` and out of the variables of the window that starts the backend.
The separation keeps it out of the configuration of the application. It is **not** protection by the operating system: any program that runs
under your Windows account can still read both files.

Nothing in this folder marks a database as a test database, and nothing should. Only `mvnw verify` and `scripts/test-database.ps1` do that, each inside its own
temporary container. Database tests refuse every database without the mark of the current run, including this one.

`compose.yaml` is the file to start. It includes `database.yaml` together with `.env.backend`.

## Daily use

| Task | Command |
|---|---|
| Start | `docker compose -f infrastructure/compose.yaml up -d --wait` |
| Status | `docker compose -f infrastructure/compose.yaml ps` |
| Log | `docker compose -f infrastructure/compose.yaml logs db` |
| Stop and free memory; data is kept | `docker compose -f infrastructure/compose.yaml down` |
| Open SQL as the application role | `docker compose -f infrastructure/compose.yaml exec db bash -c 'PGPASSWORD=$(cat /run/secrets/db_app_password) psql -h 127.0.0.1 -U cun_app cun'` |
| Test this setup on a temporary database | `pwsh -File scripts/test-database.ps1`, in an activated window |
| Test that this test notices failing Docker commands | `pwsh -File scripts/test-database-failures.ps1` |

`mvnw verify` also uses `database.yaml` (image, settings) and both scripts in `postgres/`, but not Compose, the port, the volume or the settings files.
After a change in this folder, run the two scripts above as well.

The database does not start together with Docker Desktop, and uses at most 512 MB of memory.

## Roles

| Role | Used by | May |
|---|---|---|
| `cun_admin` | Only the container, once, to create the rest | Everything. Never put this password into the backend |
| `cun_migration` | Flyway | Create and change objects in schema `cun` |
| `cun_app` | Running application | Read tables of schema `cun`, and write where a migration allows it |

The exact privileges and the reasons are in [DATABASE_DESIGN.md](../docs/DATABASE_DESIGN.md#8-roles-and-privileges).

## Data

The data is in the Docker volume `cun_db-data`. It survives stopping, restarting and removing the container.

To start again with an empty database, use the command below. **It deletes all local CUN data and cannot be undone.** Use it only in development.

```powershell
docker compose -f infrastructure/compose.yaml down --volumes
```

A new major version of PostgreSQL cannot read the old files. It needs a dump and restore, or an empty volume.

## Common problems

| Message | Cause and solution |
|---|---|
| `CUN database was not started: ...` in the log | The password named in the message is missing, too short or repeated. Correct it, then run `up -d --wait --force-recreate`: Compose does not notice that only a password changed |
| `password authentication failed for user "cun_app"` | A password was changed after the database was created. Restore the old password or, if the data is not needed, delete the volume |
| `Bind for 127.0.0.1:5432 failed` or `port is already allocated` | Another PostgreSQL uses the port. Set another `CUN_DB_PORT` in `.env.backend` |
| `.env.backend` cannot be found | Create the settings files as shown above |
| Container is unhealthy or stops at the first start | Read the log. After a failed first start the volume can be half prepared: delete it as shown above |
| Cannot connect to the Docker daemon | Start Docker Desktop |
