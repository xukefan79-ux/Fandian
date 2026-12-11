#!/bin/bash
# Usage: restore-db.sh new_database verified-backup.sql
# This requires CREATE DATABASE permission on the target MySQL instance.
set -euo pipefail
destination=${1:?new database}
backup=${2:?backup}
[[ "$destination" =~ ^[A-Za-z_][A-Za-z0-9_]{0,63}$ ]] || exit 2
[[ "$(tail -n 1 "$backup")" == "-- campus-meals-backup-complete-v1" ]] || { echo '备份缺少完成标记' >&2; exit 2; }
script_dir=$(cd "$(dirname "$0")" && pwd)
# Intentionally omit IF NOT EXISTS. Existing schemas cannot be overwritten.
mysql --execute="CREATE DATABASE \`$destination\` CHARACTER SET utf8mb4"
mysql --default-character-set=utf8mb4 "$destination" < "$backup"
mysql --default-character-set=utf8mb4 "$destination" < "$script_dir/../src/main/resources/schema.sql"
