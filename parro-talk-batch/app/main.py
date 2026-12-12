"""ParroTalk Ops — lightweight script runner / scheduler (FastAPI + APScheduler + SQLite)."""

from __future__ import annotations

import asyncio
import base64
import json
import logging
import os
import secrets
import shlex
import time
from contextlib import asynccontextmanager
from datetime import datetime
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from apscheduler.schedulers.asyncio import AsyncIOScheduler
from apscheduler.triggers.cron import CronTrigger
from fastapi import Body, FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, Response, StreamingResponse
from fastapi.staticfiles import StaticFiles

from . import db
from .manifest import ArgError, build_command, load_jobs, public_job, strip_secrets
from .runner import Runner

log = logging.getLogger("ops")
logging.basicConfig(level=logging.INFO)

USER = os.getenv("OPS_USER", "admin")
PASSWORD = os.getenv("OPS_PASSWORD", "")
DEFAULT_TZ = os.getenv("TZ", "Asia/Ho_Chi_Minh")
MAX_CONCURRENT = max(1, int(os.getenv("MAX_CONCURRENT_RUNS", "2")))
RETENTION_DAYS = max(1, int(os.getenv("LOG_RETENTION_DAYS", "30")))
STATIC = Path(__file__).resolve().parent.parent / "static"

JOBS = load_jobs()
scheduler = AsyncIOScheduler()
runner: Runner


def _prune() -> None:
    cutoff = time.time() - RETENTION_DAYS * 86400
    for r in db.query("SELECT id FROM runs WHERE created_at < ? AND status NOT IN ('queued','running')", (cutoff,)):
        db.log_path(r["id"]).unlink(missing_ok=True)
        db.execute("DELETE FROM runs WHERE id=?", (r["id"],))


def _trigger(cron: str, tz: str) -> CronTrigger:
    try:
        return CronTrigger.from_crontab(cron.strip(), timezone=ZoneInfo(tz))
    except (ValueError, ZoneInfoNotFoundError, KeyError) as e:
        raise HTTPException(422, f"invalid cron/timezone: {e}") from e


async def _fire(schedule_id: int) -> None:
    s = db.one("SELECT * FROM schedules WHERE id=?", (schedule_id,))
    if not s or not s["enabled"] or s["job_id"] not in JOBS:
        return
    if s["policy"] == "skip" and runner.has_active(s["job_id"]):
        log.info("schedule %s skipped: job already running", schedule_id)
        return
    try:
        runner.start(JOBS[s["job_id"]], json.loads(s["args"]), "cron", schedule_id, 1, s["retries"])
    except ArgError as e:
        log.error("schedule %s invalid args: %s", schedule_id, e)


def _sync_schedule(s: dict[str, Any]) -> None:
    jid = f"s{s['id']}"
    if scheduler.get_job(jid):
        scheduler.remove_job(jid)
    if s["enabled"]:
        scheduler.add_job(_fire, _trigger(s["cron"], s["timezone"]), args=[s["id"]], id=jid, misfire_grace_time=300,
                          coalesce=True, max_instances=1)


def _schedule_out(s: dict[str, Any]) -> dict[str, Any]:
    job = scheduler.get_job(f"s{s['id']}")
    last = db.one("SELECT id,status,created_at,started_at,finished_at FROM runs WHERE schedule_id=? ORDER BY id DESC LIMIT 1",
                  (s["id"],))
    return {**s, "enabled": bool(s["enabled"]), "args": json.loads(s["args"]),
            "next_run": job.next_run_time.timestamp() if job and job.next_run_time else None, "last_run": last}


@asynccontextmanager
async def lifespan(_: FastAPI):
    global runner
    if not PASSWORD.strip():
        raise RuntimeError("OPS_PASSWORD must be set")
    db.init()
    db.execute("UPDATE runs SET status='failed', finished_at=? WHERE status IN ('queued','running')", (db.now(),))
    _prune()
    runner = Runner(MAX_CONCURRENT)
    scheduler.start()
    scheduler.add_job(_prune, CronTrigger(hour=3, minute=17, timezone=ZoneInfo(DEFAULT_TZ)), id="_prune")
    for s in db.query("SELECT * FROM schedules"):
        try:
            _sync_schedule(s)
        except HTTPException as e:
            log.error("schedule %s not loaded: %s", s["id"], e.detail)
    yield
    await runner.shutdown()
    scheduler.shutdown(wait=False)
    db.close()


app = FastAPI(title="ParroTalk Ops", lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)


@app.middleware("http")
async def basic_auth(request: Request, call_next):
    if request.url.path == "/healthz":
        return await call_next(request)
    header = request.headers.get("authorization", "")
    ok = False
    if header.lower().startswith("basic "):
        try:
            user, _, pw = base64.b64decode(header[6:]).decode().partition(":")
            ok = secrets.compare_digest(user, USER) & secrets.compare_digest(pw, PASSWORD)
        except Exception:
            ok = False
    if not ok:
        return Response("Unauthorized", 401, headers={"WWW-Authenticate": 'Basic realm="ParroTalk Ops"'})
    return await call_next(request)


@app.get("/healthz")
async def healthz():
    return {"ok": True}


# ---------- jobs ----------
@app.get("/api/config")
async def config():
    return {"timezone": DEFAULT_TZ, "max_concurrent": MAX_CONCURRENT, "retention_days": RETENTION_DAYS}


@app.get("/api/jobs")
async def list_jobs():
    out = []
    for j in JOBS.values():
        last = db.one("SELECT id,status,started_at,finished_at FROM runs WHERE job_id=? ORDER BY id DESC LIMIT 1",
                      (j["id"],))
        out.append({**public_job(j), "last_run": last})
    return out


def _job(job_id: str) -> dict[str, Any]:
    if job_id not in JOBS:
        raise HTTPException(404, "job not found")
    return JOBS[job_id]


@app.get("/api/jobs/{job_id}")
async def get_job(job_id: str):
    return public_job(_job(job_id))


@app.post("/api/jobs/{job_id}/preview")
async def preview(job_id: str, args: dict = Body(default={})):
    try:
        _, shown = build_command(_job(job_id), args)
    except ArgError as e:
        raise HTTPException(422, str(e)) from e
    return {"command": shlex.join(shown)}


@app.post("/api/jobs/{job_id}/run")
async def run_job(job_id: str, args: dict = Body(default={})):
    try:
        run_id = runner.start(_job(job_id), args, "manual")
    except ArgError as e:
        raise HTTPException(422, str(e)) from e
    return {"run_id": run_id}


# ---------- runs ----------
@app.get("/api/runs")
async def list_runs(limit: int = 50, job: str | None = None, status: str | None = None):
    sql, p = "SELECT * FROM runs WHERE 1=1", []
    if job:
        sql += " AND job_id=?"; p.append(job)
    if status:
        sql += " AND status=?"; p.append(status)
    sql += " ORDER BY id DESC LIMIT ?"; p.append(max(1, min(limit, 500)))
    return [{**r, "args": json.loads(r["args"])} for r in db.query(sql, p)]


def _run(run_id: int) -> dict[str, Any]:
    r = db.one("SELECT * FROM runs WHERE id=?", (run_id,))
    if not r:
        raise HTTPException(404, "run not found")
    return {**r, "args": json.loads(r["args"])}


@app.get("/api/runs/{run_id}")
async def get_run(run_id: int):
    return _run(run_id)


@app.post("/api/runs/{run_id}/stop")
async def stop_run(run_id: int):
    _run(run_id)
    return {"stopped": await runner.stop(run_id)}


@app.get("/api/runs/{run_id}/log")
async def download_log(run_id: int):
    _run(run_id)
    p = db.log_path(run_id)
    if not p.exists():
        raise HTTPException(404, "no log")
    return FileResponse(p, media_type="text/plain", filename=f"run-{run_id}.log")


@app.get("/api/runs/{run_id}/stream")
async def stream_log(run_id: int, request: Request):
    _run(run_id)
    path = db.log_path(run_id)

    try:
        start_pos = max(0, int(request.headers.get("last-event-id", "0") or 0))
    except ValueError:
        start_pos = 0

    async def gen():
        pos = start_pos
        buf = b""
        idle_ticks = 0
        while True:
            if await request.is_disconnected():
                return
            if path.exists():
                with open(path, "rb") as f:
                    f.seek(pos)
                    chunk = f.read(1 << 16)
                if chunk:
                    pos += len(chunk)
                    buf += chunk
                    idle_ticks = 0
                    *lines, buf = buf.split(b"\n")
                    if lines:
                        text = "\n".join(l.decode("utf-8", "replace").rstrip("\r") for l in lines)
                        emitted_pos = pos - len(buf)
                        yield f"id: {emitted_pos}\ndata: {json.dumps(text)}\n\n"
                    continue
            r = db.one("SELECT status FROM runs WHERE id=?", (run_id,))
            if not r or r["status"] not in ("queued", "running"):
                if path.exists() and path.stat().st_size > pos:
                    continue
                if buf:
                    text = buf.decode("utf-8", "replace").rstrip("\r")
                    yield f"id: {pos}\ndata: {json.dumps(text)}\n\n"
                yield f"event: end\ndata: {json.dumps(r['status'] if r else 'unknown')}\n\n"
                return
            idle_ticks += 1
            if idle_ticks >= 30:
                idle_ticks = 0
                yield ": keepalive\n\n"
            await asyncio.sleep(0.5)

    return StreamingResponse(gen(), media_type="text/event-stream", headers={"Cache-Control": "no-cache",
                                                                             "X-Accel-Buffering": "no"})


# ---------- schedules ----------
def _validate_schedule(body: dict[str, Any]) -> dict[str, Any]:
    job = _job(body.get("job_id", ""))
    cron, tz = str(body.get("cron", "")).strip(), body.get("timezone") or DEFAULT_TZ
    _trigger(cron, tz)
    # secrets are never persisted in schedules; scripts fall back to env vars instead
    args = strip_secrets(job, body.get("args") or {})
    try:
        build_command(job, args)
    except ArgError as e:
        raise HTTPException(422, str(e)) from e
    policy = body.get("policy", "skip")
    if policy not in ("skip", "allow"):
        raise HTTPException(422, "policy must be skip|allow")
    raw_retries = body.get("retries", 0)
    if raw_retries in (None, ""):
        retries = 0
    elif isinstance(raw_retries, bool):
        raise HTTPException(422, "retries must be an integer")
    else:
        try:
            retries = max(0, min(int(raw_retries), 10))
        except (TypeError, ValueError) as e:
            raise HTTPException(422, "retries must be an integer") from e
    return {"job_id": job["id"], "cron": cron, "timezone": tz, "args": json.dumps(args),
            "enabled": 1 if body.get("enabled", True) else 0, "policy": policy,
            "retries": retries}


@app.get("/api/schedules")
async def list_schedules():
    return [_schedule_out(s) for s in db.query("SELECT * FROM schedules ORDER BY id")]


@app.post("/api/schedules/preview")
async def preview_schedule(body: dict = Body(...)):
    tz = body.get("timezone") or DEFAULT_TZ
    trig = _trigger(str(body.get("cron", "")), tz)
    out, prev, now = [], None, datetime.now(ZoneInfo(tz))
    for _ in range(5):
        prev = trig.get_next_fire_time(prev, prev or now)
        if prev is None:
            break
        out.append(prev.timestamp())
    return {"next": out}


@app.post("/api/schedules")
async def create_schedule(body: dict = Body(...)):
    v = _validate_schedule(body)
    sid = db.execute("INSERT INTO schedules(job_id,cron,timezone,args,enabled,policy,retries,created_at) "
                     "VALUES(?,?,?,?,?,?,?,?)",
                     (v["job_id"], v["cron"], v["timezone"], v["args"], v["enabled"], v["policy"], v["retries"],
                      db.now()))
    s = db.one("SELECT * FROM schedules WHERE id=?", (sid,))
    _sync_schedule(s)  # type: ignore[arg-type]
    return _schedule_out(s)  # type: ignore[arg-type]


@app.put("/api/schedules/{sid}")
async def update_schedule(sid: int, body: dict = Body(...)):
    if not db.one("SELECT 1 FROM schedules WHERE id=?", (sid,)):
        raise HTTPException(404, "schedule not found")
    v = _validate_schedule(body)
    db.execute("UPDATE schedules SET job_id=?,cron=?,timezone=?,args=?,enabled=?,policy=?,retries=? WHERE id=?",
               (v["job_id"], v["cron"], v["timezone"], v["args"], v["enabled"], v["policy"], v["retries"], sid))
    s = db.one("SELECT * FROM schedules WHERE id=?", (sid,))
    _sync_schedule(s)  # type: ignore[arg-type]
    return _schedule_out(s)  # type: ignore[arg-type]


@app.post("/api/schedules/{sid}/toggle")
async def toggle_schedule(sid: int):
    s = db.one("SELECT * FROM schedules WHERE id=?", (sid,))
    if not s:
        raise HTTPException(404, "schedule not found")
    new_enabled = 0 if s["enabled"] else 1
    if new_enabled:
        _trigger(s["cron"], s["timezone"])
    db.execute("UPDATE schedules SET enabled=? WHERE id=?", (new_enabled, sid))
    s = db.one("SELECT * FROM schedules WHERE id=?", (sid,))
    _sync_schedule(s)  # type: ignore[arg-type]
    return _schedule_out(s)  # type: ignore[arg-type]


@app.post("/api/schedules/{sid}/run")
async def run_schedule_now(sid: int):
    s = db.one("SELECT * FROM schedules WHERE id=?", (sid,))
    if not s:
        raise HTTPException(404, "schedule not found")
    try:
        rid = runner.start(_job(s["job_id"]), json.loads(s["args"]), "manual", sid, 1, 0)
    except ArgError as e:
        raise HTTPException(422, str(e)) from e
    return {"run_id": rid}


@app.delete("/api/schedules/{sid}")
async def delete_schedule(sid: int):
    if scheduler.get_job(f"s{sid}"):
        scheduler.remove_job(f"s{sid}")
    db.execute("DELETE FROM schedules WHERE id=?", (sid,))
    return {"ok": True}


# ---------- overview ----------
@app.get("/api/stats")
async def stats():
    since = time.time() - 86400
    sched_jobs = [j for j in scheduler.get_jobs() if j.id.startswith("s")]
    nxt = [j.next_run_time for j in sched_jobs if j.next_run_time]
    nxt_t = min(nxt).timestamp() if nxt else None
    return {
        "active_schedules": len(sched_jobs),
        "running": db.one("SELECT COUNT(*) c FROM runs WHERE status IN ('queued','running')")["c"],  # type: ignore[index]
        "runs_24h": db.one("SELECT COUNT(*) c FROM runs WHERE created_at>?", (since,))["c"],  # type: ignore[index]
        "failures_24h": db.one("SELECT COUNT(*) c FROM runs WHERE status='failed' AND created_at>?", (since,))["c"],  # type: ignore[index]
        "next_run": nxt_t,
        "now": time.time(),
    }


app.mount("/", StaticFiles(directory=STATIC, html=True), name="static")
