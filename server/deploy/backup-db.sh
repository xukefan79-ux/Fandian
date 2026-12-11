#!/bin/bash
# Usage: backup-db.sh database private-output.sql
# Authenticate with a private MySQL option file or mysql_config_editor.
set -euo pipefail
umask 077
database=${1:?database}
output=${2:?destination}
[[ "$database" =~ ^[A-Za-z_][A-Za-z0-9_]{0,63}$ ]] || exit 2
# Shell refuses to replace an existing backup.
tables=(users stores dishes meals food_diary menu_imports dish_menu_sources)
# Support the existing 1.3.0 schema and include memory contents on upgraded databases.
memory_table=$(mysql --batch --skip-column-names "$database" --execute="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='companion_memories'")
if [[ "$memory_table" == 1 ]]; then tables+=(companion_memories); fi
room_tables=$(mysql --batch --skip-column-names "$database" --execute="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('meal_rooms','room_candidates','room_members')")
if [[ "$room_tables" == 3 ]]; then
  tables+=(meal_rooms room_candidates room_members)
elif [[ "$room_tables" != 0 ]]; then
  echo '选餐房间数据表不完整，请检查数据库' >&2
  exit 1
fi
set -o noclobber
mysqldump --single-transaction --quick --hex-blob --skip-add-drop-table --no-tablespaces \
  --skip-triggers --set-gtid-purged=OFF --default-character-set=utf8mb4 \
  "$database" "${tables[@]}" > "$output"
# A partial dump must never qualify for restore.
printf '\n-- campus-meals-backup-complete-v1\n' >> "$output"
