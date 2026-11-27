#!/usr/bin/env bash
set -euo pipefail
umask 077
if [[ $# != 1 || $1 != *.sql.gz ]]; then
  echo "Usage: $0 /secure/path/backup.sql.gz" >&2
  exit 2
fi
backup_output=$1
if [[ -e "$backup_output" ]]; then echo "Refusing to overwrite an existing backup" >&2; exit 2; fi
backup_temp=$(mktemp "${backup_output}.partial.XXXXXX")
trap 'rm -f "$backup_temp"' EXIT
# Credentials stay inside the database container, outside command-line arguments.
docker compose exec -T mysql sh -c 'export MYSQL_PWD="$MYSQL_PASSWORD"; exec mysqldump --user="$MYSQL_USER" --single-transaction --quick --no-tablespaces --set-gtid-purged=OFF --hex-blob "$MYSQL_DATABASE"' | gzip > "$backup_temp"
gzip -t "$backup_temp"
ln "$backup_temp" "$backup_output"
echo "Backup written to $backup_output"
