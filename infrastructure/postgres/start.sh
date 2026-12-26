#!/usr/bin/env bash
# Checks the passwords, then starts PostgreSQL as the official image does. With "health": the health check.
set -euo pipefail

secret() {
  cat "/run/secrets/db_$1_password" 2>/dev/null || true
}

if [[ "${1:-}" == health ]]; then
  PGPASSWORD="$(secret app)" exec psql -h 127.0.0.1 -U cun_app -d cun -qAtc 'SELECT 1'
fi

fail() {
  echo "CUN database was not started: $1 See infrastructure/README.md." >&2
  exit 1
}

seen=" "
for role in admin migration app; do
  variable="CUN_DB_${role^^}_PASSWORD"
  file=infrastructure/.env.backend
  [[ "$role" != admin ]] || file=infrastructure/.env
  value="$(secret "$role")"
  [[ -n "$value" ]] || fail "$variable is not set in $file."
  [[ "$value" =~ ^[A-Za-z0-9]{16,}$ ]] || fail "$variable needs at least 16 characters, only letters and digits."
  [[ "$seen" != *" $value "* ]] || fail "$variable repeats another password."
  seen+="$value "
done

# Error messages in the log without DETAIL, HINT and CONTEXT: these quote values, such as the email address of a duplicate.
exec docker-entrypoint.sh postgres -c log_error_verbosity=terse
