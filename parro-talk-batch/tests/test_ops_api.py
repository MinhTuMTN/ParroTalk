import asyncio
import base64
import importlib
import json
import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))


def _auth_header(user: str = "admin", pw: str = "secret-pass") -> dict[str, str]:
    token = base64.b64encode(f"{user}:{pw}".encode()).decode()
    return {"Authorization": f"Basic {token}"}


@pytest.fixture()
def ops_client(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("DATA_DIR", str(tmp_path))
    monkeypatch.setenv("OPS_USER", "admin")
    monkeypatch.setenv("OPS_PASSWORD", "secret-pass")
    monkeypatch.setenv("TZ", "UTC")
    monkeypatch.setenv("MAX_CONCURRENT_RUNS", "1")

    import app.db as db_mod
    import app.main as main_mod
    import app.runner as runner_mod

    db_mod.DATA_DIR = tmp_path
    db_mod.LOG_DIR = tmp_path / "logs"
    main_mod = importlib.reload(main_mod)
    runner_mod = importlib.reload(runner_mod)
    _ = runner_mod

    with TestClient(main_mod.app) as client:
        yield client, main_mod, db_mod


def test_basic_auth_and_healthz(ops_client):
    client, _, _ = ops_client
    assert client.get("/healthz").status_code == 200
    assert client.get("/api/config").status_code == 401
    assert client.get("/api/config", headers=_auth_header(pw="wrong")).status_code == 401
    r = client.get("/api/config", headers=_auth_header())
    assert r.status_code == 200
    assert r.json()["max_concurrent"] == 1


def test_schedule_retries_validation(ops_client):
    client, _, _ = ops_client
    headers = _auth_header()

    # Empty string and None retries should default to 0 instead of 500
    for raw in ("", None):
        r = client.post(
            "/api/schedules",
            headers=headers,
            json={"job_id": "backfill_edge_tts", "cron": "0 2 * * *", "retries": raw},
        )
        assert r.status_code == 200, r.text
        assert r.json()["retries"] == 0

    # Invalid retries should return 422
    for bad in ("abc", True):
        r = client.post(
            "/api/schedules",
            headers=headers,
            json={"job_id": "backfill_edge_tts", "cron": "0 2 * * *", "retries": bad},
        )
        assert r.status_code == 422


def test_toggle_schedule_preserves_db_on_invalid_cron(ops_client):
    client, _, db_mod = ops_client
    headers = _auth_header()

    sid = db_mod.execute(
        "INSERT INTO schedules(job_id,cron,timezone,args,enabled,policy,retries,created_at) "
        "VALUES('backfill_edge_tts','not a cron','UTC','{}',0,'skip',0,1.0)"
    )
    r = client.post(f"/api/schedules/{sid}/toggle", headers=headers)
    assert r.status_code == 422
    row = db_mod.one("SELECT enabled FROM schedules WHERE id=?", (sid,))
    assert row["enabled"] == 0


def test_run_schedule_now_returns_422_on_invalid_stored_args(ops_client):
    client, _, db_mod = ops_client
    headers = _auth_header()

    sid = db_mod.execute(
        "INSERT INTO schedules(job_id,cron,timezone,args,enabled,policy,retries,created_at) "
        "VALUES('backfill_edge_tts','0 2 * * *','UTC',?,1,'skip',0,1.0)",
        (json.dumps({"unknown_arg": 1}),),
    )
    r = client.post(f"/api/schedules/{sid}/run", headers=headers)
    assert r.status_code == 422


def test_stream_log_supports_last_event_id(ops_client):
    client, _, db_mod = ops_client
    headers = _auth_header()

    rid = db_mod.execute(
        "INSERT INTO runs(job_id,args,command,trigger,status,exit_code,created_at,started_at,finished_at) "
        "VALUES('backfill_edge_tts','{}','cmd','manual','success',0,1.0,1.0,2.0)"
    )
    log_file = db_mod.log_path(rid)
    log_file.write_bytes(b"line1\nline2\nline3\n")

    # Full stream
    r1 = client.get(f"/api/runs/{rid}/stream", headers=headers)
    assert r1.status_code == 200
    assert 'data: "line1\\nline2\\nline3"' in r1.text
    assert "id: 18\n" in r1.text
    assert "event: end" in r1.text

    # Resumed after "line1\n" (6 bytes)
    r2 = client.get(f"/api/runs/{rid}/stream", headers={**headers, "Last-Event-ID": "6"})
    assert r2.status_code == 200
    assert "line1" not in r2.text
    assert 'data: "line2\\nline3"' in r2.text


def test_runner_shutdown_cancels_queued_without_starting(tmp_path: Path):
    import app.db as db_mod
    from app.runner import Runner

    db_mod.DATA_DIR = tmp_path
    db_mod.LOG_DIR = tmp_path / "logs"
    db_mod.init()

    sleep_script = tmp_path / "sleep_job.py"
    sleep_script.write_text("import time; time.sleep(30)\n", encoding="utf-8")
    job = {"id": "sleep_job", "script": str(sleep_script), "args": []}

    async def scenario():
        runner = Runner(max_concurrent=1)
        r1 = runner.start(job, {}, "manual")
        r2 = runner.start(job, {}, "manual")
        # Wait until r1 has actually spawned its subprocess while r2 is queued
        for _ in range(50):
            if r1 in runner.procs:
                break
            await asyncio.sleep(0.05)
        assert r1 in runner.procs
        assert r2 not in runner.procs

        await runner.shutdown()
        return r1, r2

    try:
        r1, r2 = asyncio.run(scenario())
        row1 = db_mod.one("SELECT status FROM runs WHERE id=?", (r1,))
        row2 = db_mod.one("SELECT status, started_at FROM runs WHERE id=?", (r2,))
        assert row1["status"] == "stopped"
        assert row2["status"] == "stopped"
        assert row2["started_at"] is None
    finally:
        db_mod.close()
