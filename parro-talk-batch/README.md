# ParroTalk Ops

Lightweight web console to run and schedule the scripts in `./scripts`.
FastAPI + APScheduler + SQLite, vanilla Alpine.js UI (no build step), live logs via SSE.

## Deploy (on the VPS)
```bash
cd parro-talk-batch
cp .env.example .env && nano .env      # set OPS_PASSWORD, DATABASE_URL, API keys, PARROTALK_NETWORK
docker compose up -d --build
# open http://100.89.60.10:8088  (Basic auth: OPS_USER / OPS_PASSWORD)
```
The port is bound to `BIND_ADDR` only (default `100.89.60.10`), so it is not exposed publicly.

## Add a script
Edit `jobs.yaml` (mounted read-only into the container), then `docker compose restart ops`.
Arg kinds: `int`, `float`, `text`, `secret`, `bool` (`negatable: true` for `--x/--no-x`), `select`.
Scripts run without a shell (no injection), stdin closed, in their own process group (Stop kills the group).

## Data
SQLite DB + logs live in the `ops-data` volume (`/data`). Runs older than `LOG_RETENTION_DAYS` are pruned at startup.
Runs interrupted by a restart are marked `failed`.

## Notes
- Dry run is ticked by default for write-capable jobs.
- Cron uses standard 5-field syntax in the schedule's timezone; overlap policy `skip` avoids concurrent runs of one job.
- `MAX_CONCURRENT_RUNS` limits parallel jobs; extra runs wait as `queued`.
