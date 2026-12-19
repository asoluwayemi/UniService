#!/usr/bin/env bash
# Deploys new code on BREWSERVE: backup, rebuild, restart, wait until healthy.   deploy/brewserve/update.sh
# Put the new code in place first (deploy/brewserve/push-from-windows.ps1 copies a git commit here), then run this.
set -euo pipefail
cd "$(dirname "$0")/../.."
compose() { docker compose -f docker-compose.brewserve.yml --env-file .env.production "$@"; }
[ -f .env.production ] || { echo "Missing .env.production (copy deploy/brewserve/env.example)." >&2; exit 1; }
VERSION="$(cat VERSION 2>/dev/null || echo unknown)"; echo "==> Deploying $VERSION"
if [ -n "$(compose ps -q postgres 2>/dev/null)" ]; then echo "==> Backing up before changing anything"; ./deploy/brewserve/backup.sh; fi
echo "==> Building and restarting"; compose build; compose up -d
echo "==> Waiting for the server to report healthy (up to 4 minutes)"
for i in $(seq 1 48); do
  if [ "$(docker inspect --format '{{.State.Health.Status}}' "$(compose ps -q uniservice)")" = healthy ]; then
    echo "Healthy. Deployed $VERSION."; docker image prune -f >/dev/null; exit 0; fi
  sleep 5
done
echo "Not healthy. Recent log:" >&2; compose logs --tail=80 uniservice >&2 || true
echo "If a new migration ran, restore the backup taken at the start of this run (deploy/brewserve/restore.sh), then redeploy the previous commit." >&2
exit 1
