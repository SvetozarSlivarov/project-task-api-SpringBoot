#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 2 || $2 != --confirm-restore=* ]]; then
  echo "Usage: $0 backup.sql.gz --confirm-restore=DATABASE" >&2
  echo "Restore overwrites tables. Stop the API and verify the target first." >&2
  exit 2
fi
restore_database="${2#--confirm-restore=}"
[[ "$restore_database" =~ ^[a-zA-Z0-9_]+$ ]] || { echo "Invalid database name" >&2; exit 2; }
gzip -t "$1"
actual_database=$(docker compose exec -T mysql printenv MYSQL_DATABASE | tr -d '\r')
[[ "$actual_database" == "$restore_database" ]] || { echo "Target database does not match confirmation" >&2; exit 2; }
gzip -dc "$1" | docker compose exec -T mysql sh -c 'export MYSQL_PWD="$MYSQL_PASSWORD"; exec mysql --user="$MYSQL_USER" "$MYSQL_DATABASE"'
echo "Restored $restore_database. Start the matching API version and verify Flyway and readiness."
