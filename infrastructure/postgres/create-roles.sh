#!/usr/bin/env bash
# Runs once, when the volume is empty. Later changes to the schema belong in Flyway migrations.
set -euo pipefail

PGPASSWORD="$(cat /run/secrets/db_admin_password)"
MIGRATION_PASSWORD="$(cat /run/secrets/db_migration_password)"
APP_PASSWORD="$(cat /run/secrets/db_app_password)"
export PGPASSWORD MIGRATION_PASSWORD APP_PASSWORD

psql -v ON_ERROR_STOP=1 --no-psqlrc -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<'SQL'
\getenv migration_password MIGRATION_PASSWORD
\getenv app_password APP_PASSWORD
-- A failing statement would otherwise be written to the log together with the password.
SET log_min_error_statement = panic;

CREATE ROLE cun_migration LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'migration_password';
CREATE ROLE cun_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'app_password';

-- By default every role may connect to every database and create temporary tables.
REVOKE ALL ON DATABASE cun, postgres, template1 FROM PUBLIC;
GRANT CONNECT ON DATABASE cun TO cun_migration, cun_app;

-- CUN does not use the public schema.
REVOKE ALL ON SCHEMA public FROM PUBLIC;

-- Flyway owns the schema. The first migration gives the application access.
CREATE SCHEMA cun AUTHORIZATION cun_migration;
ALTER ROLE cun_migration IN DATABASE cun SET search_path = cun;
ALTER ROLE cun_app IN DATABASE cun SET search_path = cun;
SQL
