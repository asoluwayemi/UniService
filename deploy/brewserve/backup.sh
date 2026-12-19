#!/usr/bin/env bash
# Backs up the uniservice database (custom format, checked by reading it back) and the uploaded files.   deploy/brewserve/backup.sh
# Keeps KEEP_DAYS days (default 30) in BACKUP_DIR (default ~/backups/uniservice). Copy that folder off the machine too.
set -euo pipefail
cd "$(dirname "$0")/../.."
compose() { docker compose -f docker-compose.brewserve.yml --env-file .env.production "$@"; }
DEST="${BACKUP_DIR:-$HOME/backups/uniservice}"; KEEP_DAYS="${KEEP_DAYS:-30}"; STAMP="$(date +%Y%m%d_%H%M)"
mkdir -p "$DEST"; DB="$DEST/uniservice_$STAMP.dump"; FILES="$DEST/uploads_$STAMP.tar.gz"
trap 'rm -f "$DB" "$FILES"' ERR
compose exec -T postgres pg_dump -U uniservice -Fc uniservice > "$DB"
[ "$(stat -c %s "$DB")" -gt 10000 ] || { echo "Database backup is suspiciously small." >&2; exit 1; }
compose exec -T postgres pg_restore -l < "$DB" > /dev/null   # must be readable
VOL="$(docker inspect "$(compose ps -q uniservice)" --format '{{range .Mounts}}{{if eq .Destination "/data"}}{{.Name}}{{end}}{{end}}')"
[ -z "$VOL" ] || docker run --rm -v "$VOL":/data:ro -v "$DEST":/backup alpine tar czf "/backup/uploads_$STAMP.tar.gz" -C /data uploads
find "$DEST" -type f \( -name 'uniservice_*.dump' -o -name 'uploads_*.tar.gz' \) -mtime +"$KEEP_DAYS" -delete
echo "Backup written: $DB"
