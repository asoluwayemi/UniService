# UniService on BREWSERVE (theuniservice.com)

```
visitor -> Cloudflare -> tunnel brewserv -> BREWSERVE http://127.0.0.1:8098 -> uniservice (jar + pages) -> postgres 16
```

BREWSERVE (Ubuntu, `israel@192.168.0.52`) already runs the `brewserv` Cloudflare tunnel, Flemis (8096) and EventMerchants (8094).
UniService lives in `~/uniservice` as a Docker Compose stack (project name `uniservice`): `docker-compose.brewserve.yml`, built
from the `Dockerfile` in the repo root. Port 8098 is bound to 127.0.0.1, so only the tunnel reaches it.

## Files
- `Dockerfile`: builds the frontend, puts it inside the jar, runs the jar on Java 21 as a non-root user. Healthy = the public
  vacancies endpoint answers, which needs the database.
- `docker-compose.brewserve.yml`: `postgres` (volume `uniservice_pgdata`) and `uniservice` (uploads in volume `uniservice_appdata`).
- `deploy/brewserve/env.example`: copy to `~/uniservice/.env.production` (chmod 600) and fill in. Secrets live only there.
- `deploy/brewserve/update.sh`: backup (when a database exists), rebuild, restart, wait for healthy.
- `deploy/brewserve/backup.sh` / `restore.sh`: database dump plus uploads; restore keeps the old database under another name.
- `deploy/brewserve/push-from-windows.ps1`: from the Windows machine, copies a committed version (default `origin/develop`)
  to the server and runs `update.sh`.

## Deploy a new version
Push to GitHub, then on the Windows machine:
```powershell
powershell -File deploy\brewserve\push-from-windows.ps1
```

## Cloudflare
Zero Trust > Networks > Tunnels > `brewserv` > Public hostnames: `theuniservice.com` and `www.theuniservice.com` ->
`http://localhost:8098`. Adding them also creates the DNS records.

## First start on an empty database
The migrations create sample records and a SYSTEM_ADMIN account `developer@uniservice.local` whose seed password is published
in `V22__seed_developer_account.sql`. Before the site is public, give that account a new random password (and disable the
sample accounts from `V18`), then sign in and change it from the profile page.

## Backups
Add to `crontab -e` on BREWSERVE:
```
30 2 * * * $HOME/uniservice/deploy/brewserve/backup.sh >> $HOME/backups/uniservice-backup.log 2>&1
```
