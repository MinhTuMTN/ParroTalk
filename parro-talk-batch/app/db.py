"""Tiny SQLite layer (runs + schedules)."""

from __future__ import annotations

import os
import sqlite3
import threading
import time
from pathlib import Path
from typing import Any

DATA_DIR = Path(os.getenv("DATA_DIR", "/data"))
LOG_DIR = DATA_DIR / "logs"
_lock = threading.Lock()
_conn: sqlite3.Connection | None = None

SCHEMA = """
CREATE TABLE IF NOT EXISTS runs (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  job_id TEXT NOT NULL,
  args TEXT NOT NULL DEFAULT '{}',
  command TEXT NOT NULL,
  trigger TEXT NOT NULL,
  schedule_id INTEGER,
  attempt INTEGER NOT NULL DEFAULT 1,
  status TEXT NOT NULL,
  exit_code INTEGER,
  created_at REAL NOT NULL,
  started_at REAL,
  finished_at REAL
);
CREATE INDEX IF NOT EXISTS idx_runs_job ON runs(job_id, id DESC);
CREATE TABLE IF NOT EXISTS schedules (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  job_id TEXT NOT NULL,
  cron TEXT NOT NULL,
  timezone TEXT NOT NULL,
  args TEXT NOT NULL DEFAULT '{}',
  enabled INTEGER NOT NULL DEFAULT 1,
  policy TEXT NOT NULL DEFAULT 'skip',
  retries INTEGER NOT NULL DEFAULT 0,
  created_at REAL NOT NULL
);
"""


def init() -> None:
    global _conn
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    LOG_DIR.mkdir(parents=True, exist_ok=True)
    _conn = sqlite3.connect(DATA_DIR / "ops.db", check_same_thread=False)
    _conn.row_factory = sqlite3.Row
    _conn.execute("PRAGMA journal_mode=WAL")
    _conn.execute("PRAGMA synchronous=NORMAL")
    _conn.execute("PRAGMA busy_timeout=5000")
    _conn.executescript(SCHEMA)
    _conn.commit()


def close() -> None:
    global _conn
    with _lock:
        if _conn is not None:
            _conn.close()
            _conn = None


def query(sql: str, params: tuple | list = ()) -> list[dict[str, Any]]:
    with _lock:
        return [dict(r) for r in _conn.execute(sql, params).fetchall()]  # type: ignore[union-attr]


def one(sql: str, params: tuple | list = ()) -> dict[str, Any] | None:
    rows = query(sql, params)
    return rows[0] if rows else None


def execute(sql: str, params: tuple | list = ()) -> int:
    with _lock:
        cur = _conn.execute(sql, params)  # type: ignore[union-attr]
        _conn.commit()  # type: ignore[union-attr]
        return cur.lastrowid or 0


def now() -> float:
    return time.time()


def log_path(run_id: int) -> Path:
    return LOG_DIR / f"{run_id}.log"
