"""Run scripts as subprocesses with a concurrency limit, log files and stop support."""

from __future__ import annotations

import asyncio
import json
import os
import shlex
import signal
from typing import Any

from . import db
from .manifest import BATCH_DIR, build_command

ACTIVE = ("queued", "running")


class Runner:
    def __init__(self, max_concurrent: int) -> None:
        self.sem = asyncio.Semaphore(max_concurrent)
        self.tasks: dict[int, asyncio.Task] = {}
        self.procs: dict[int, asyncio.subprocess.Process] = {}
        self.stopping: set[int] = set()

    def has_active(self, job_id: str) -> bool:
        return db.one(
            "SELECT 1 FROM runs WHERE job_id=? AND status IN ('queued','running') LIMIT 1", (job_id,)
        ) is not None

    def start(
        self,
        job: dict[str, Any],
        values: dict[str, Any],
        trigger: str,
        schedule_id: int | None = None,
        attempt: int = 1,
        retries: int = 0,
    ) -> int:
        argv, shown = build_command(job, values)
        args_spec = job.get("args", [])
        masked_values = {
            k: ("****" if next((a for a in args_spec if a["name"] == k), {}).get("kind") == "secret" and v else v)
            for k, v in values.items()
        }
        run_id = db.execute(
            "INSERT INTO runs(job_id,args,command,trigger,schedule_id,attempt,status,created_at) "
            "VALUES(?,?,?,?,?,?,'queued',?)",
            (job["id"], json.dumps(masked_values), shlex.join(shown), trigger, schedule_id, attempt, db.now()),
        )
        task = asyncio.create_task(self._run(run_id, job, values, argv, trigger, schedule_id, attempt, retries))
        self.tasks[run_id] = task
        task.add_done_callback(lambda _t, rid=run_id: (self.tasks.pop(rid, None), self.stopping.discard(rid)))
        return run_id

    async def _run(self, run_id, job, values, argv, trigger, schedule_id, attempt, retries) -> None:
        status, code = "failed", None
        try:
            async with self.sem:
                if run_id in self.stopping:
                    raise asyncio.CancelledError
                db.execute("UPDATE runs SET status='running', started_at=? WHERE id=?", (db.now(), run_id))
                env = {**os.environ, "PYTHONUNBUFFERED": "1"}
                with open(db.log_path(run_id), "ab", buffering=0) as log:
                    log.write(f"$ {db_command(run_id)}\n".encode())
                    try:
                        proc_kwargs: dict[str, Any] = {
                            "cwd": str(BATCH_DIR),
                            "env": env,
                            "stdin": asyncio.subprocess.DEVNULL,
                            "stdout": log,
                            "stderr": asyncio.subprocess.STDOUT,
                        }
                        if os.name == "posix":
                            proc_kwargs["start_new_session"] = True
                        proc = await asyncio.create_subprocess_exec(*argv, **proc_kwargs)
                    except OSError as e:
                        log.write(f"[ops] failed to start: {e}\n".encode())
                        code = 127
                    else:
                        self.procs[run_id] = proc
                        code = await proc.wait()
                        self.procs.pop(run_id, None)
                    log.write(f"\n[ops] exit code {code}\n".encode())
                status = "stopped" if run_id in self.stopping else ("success" if code == 0 else "failed")
        except asyncio.CancelledError:
            status = "stopped"
        finally:
            self.stopping.discard(run_id)
            db.execute(
                "UPDATE runs SET status=?, exit_code=?, finished_at=? WHERE id=?", (status, code, db.now(), run_id)
            )
        if status == "failed" and attempt <= retries:
            try:
                await asyncio.sleep(5)
            except asyncio.CancelledError:
                return
            if run_id not in self.stopping:
                self.start(job, values, trigger, schedule_id, attempt + 1, retries)

    async def stop(self, run_id: int) -> bool:
        proc = self.procs.get(run_id)
        task = self.tasks.get(run_id)
        if proc is None and task is None:
            return False
        self.stopping.add(run_id)
        if proc is not None:
            self._signal(proc, signal.SIGTERM)
            try:
                await asyncio.wait_for(proc.wait(), 10)
            except asyncio.TimeoutError:
                self._signal(proc, signal.SIGKILL)
        elif task is not None:
            task.cancel()
        return True

    @staticmethod
    def _signal(proc: asyncio.subprocess.Process, sig: int) -> None:
        try:
            if os.name == "posix" and hasattr(os, "killpg"):
                os.killpg(proc.pid, sig)
            elif sig == getattr(signal, "SIGKILL", None):
                proc.kill()
            else:
                proc.terminate()
        except ProcessLookupError:
            pass

    async def shutdown(self) -> None:
        # Cancel queued or retry-sleeping tasks first so releasing the semaphore cannot start new procs.
        for rid, task in list(self.tasks.items()):
            self.stopping.add(rid)
            if rid not in self.procs:
                task.cancel()
        for rid in list(self.procs):
            await self.stop(rid)
        if self.tasks:
            await asyncio.gather(*list(self.tasks.values()), return_exceptions=True)


def db_command(run_id: int) -> str:
    row = db.one("SELECT command FROM runs WHERE id=?", (run_id,))
    return row["command"] if row else ""
