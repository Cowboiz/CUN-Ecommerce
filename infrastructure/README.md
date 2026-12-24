# CUN Infrastructure

Local development services. For now this is one PostgreSQL 18 database, reachable only from this computer.

## First start

From the repository root, in PowerShell, with Docker Desktop running. This creates `infrastructure/.env` with random passwords, if it does not exist:

```powershell
if (-not (Test-Path infrastructure/.env)) { Get-Content infrastructure/.env.example | ForEach-Object { if ($_ -match '_PASSWORD=$') { $_ + [guid]::NewGuid().ToString('N') } else { $_ } } | Set-Content -Encoding ascii infrastructure/.env }
```

```powershell
docker compose -f infrastructure/compose.yaml up -d --wait
```

`Healthy` means that the application role can log in. Then start the backend as described in [backend/README.md](../backend/README.md);
Flyway creates the rest.

## Daily use

| Task | Command |
|---|---|
| Start | `docker compose -f infrastructure/compose.yaml up -d --wait` |
| Status | `docker compose -f infrastructure/compose.yaml ps` |
| Log | `docker compose -f infrastructure/compose.yaml logs db` |
| Stop and free memory; data is kept | `docker compose -f infrastructure/compose.yaml down` |
| Open SQL as the application role | `docker compose -f infrastructure/compose.yaml exec db bash -c 'PGPASSWORD=$(cat /run/secrets/db_app_password) psql -h 127.0.0.1 -U cun_app cun'` |
| Test everything on a temporary database | `pwsh -File scripts/test-database.ps1`, in an activated window |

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
| `CUN database was not started: ...` in the log | A password in `.env` is missing, too short or repeated. Correct it, then run `up -d --wait --force-recreate`: Compose does not notice that only a password changed |
| `password authentication failed for user "cun_app"` | `.env` was changed after the database was created. Restore the old password or, if the data is not needed, delete the volume |
| `Bind for 127.0.0.1:5432 failed` or `port is already allocated` | Another PostgreSQL uses the port. Set another `CUN_DB_PORT` in `.env` |
| Container is unhealthy or stops at the first start | Read the log. After a failed first start the volume can be half prepared: delete it as shown above |
| Cannot connect to the Docker daemon | Start Docker Desktop |
