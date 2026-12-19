#!/usr/bin/env bash
# Loads a database dump into the uniservice database.   deploy/brewserve/restore.sh /path/to/file.dump
# It REPLACES what is in the database, so it asks first and keeps the old database under another name.
set -euo pipefail
cd "$(dirname "$0")/../.."
compose() { docker compose -f docker-compose.brewserve.yml --env-file .env.production "$@"; }
FILE="${1:?give the .dump file}"; [ -f "$FILE" ] || { echo "No such file" >&2; exit 1; }
read -r -p "Replace the uniservice database with $FILE? The old one is kept as uniservice_old_<date>. Type yes: " A; [ "$A" = yes ] || exit 1
OLD="uniservice_old_$(date +%Y%m%d_%H%M)"
compose stop uniservice
compose exec -T postgres psql -U uniservice -d postgres -c "ALTER DATABASE uniservice RENAME TO $OLD" -c "CREATE DATABASE uniservice OWNER uniservice"
compose exec -T postgres pg_restore -U uniservice -d uniservice --no-owner --role=uniservice < "$FILE"
compose exec -T postgres psql -U uniservice -d uniservice -Atc "select 'migrations up to V' || max(version::int) from flyway_schema_history where success"
compose start uniservice; echo "Restored. The previous database is $OLD."
