"""Job manifest loading and safe command building (never uses a shell)."""

from __future__ import annotations

import math
import os
import sys
from pathlib import Path
from typing import Any

import yaml

BATCH_DIR = Path(os.getenv("BATCH_DIR", Path(__file__).resolve().parent.parent))
ROOT = Path(os.getenv("REPO_ROOT", BATCH_DIR.parent))
MANIFEST = Path(os.getenv("JOBS_MANIFEST", BATCH_DIR / "jobs.yaml"))


class ArgError(ValueError):
    pass


def load_jobs() -> dict[str, dict[str, Any]]:
    data = yaml.safe_load(MANIFEST.read_text(encoding="utf-8")) or {}
    return {j["id"]: j for j in data.get("jobs", [])}


def strip_secrets(job: dict[str, Any], values: dict[str, Any]) -> dict[str, Any]:
    secret = {a["name"] for a in job.get("args", []) if a["kind"] == "secret"}
    return {k: v for k, v in values.items() if k not in secret}


def missing_env(job: dict[str, Any]) -> list[str]:
    """Return [] if any requires_env alternative is fully set, else the alternatives as hints."""
    alts = job.get("requires_env") or []
    for alt in alts:
        if all(os.getenv(v.strip()) for v in alt.split(",")):
            return []
    return [alt.replace(",", " + ") for alt in alts]


def public_job(job: dict[str, Any]) -> dict[str, Any]:
    out = {k: v for k, v in job.items() if k not in ("fixed_args", "requires_env")}
    out["missing_env"] = missing_env(job)
    return out


def _coerce(arg: dict[str, Any], raw: Any) -> Any:
    kind = arg["kind"]
    if raw is None or (isinstance(raw, str) and raw.strip() == ""):
        return None
    try:
        if kind == "int":
            if isinstance(raw, bool):
                raise ArgError(f"{arg['name']}: invalid int")
            return int(raw)
        if kind == "float":
            if isinstance(raw, bool):
                raise ArgError(f"{arg['name']}: invalid float")
            val_f = float(raw)
            if not math.isfinite(val_f):
                raise ArgError(f"{arg['name']}: invalid float")
            return val_f
        if kind == "bool":
            if isinstance(raw, str):
                return raw.lower() in ("1", "true", "yes", "on")
            return bool(raw)
        if kind == "select":
            if raw not in arg.get("choices", []):
                raise ArgError(f"{arg['name']}: invalid choice")
            return raw
    except (TypeError, ValueError) as e:
        if isinstance(e, ArgError):
            raise
        raise ArgError(f"{arg['name']}: invalid {kind}") from e
    value = str(raw).strip()
    if "\n" in value or "\r" in value or "\x00" in value:
        raise ArgError(f"{arg['name']}: must be single line")
    return value


def build_command(job: dict[str, Any], values: dict[str, Any]) -> tuple[list[str], list[str]]:
    """Return (argv, display_argv). display masks secret values."""
    spec = {a["name"]: a for a in job.get("args", [])}
    unknown = set(values) - set(spec)
    if unknown:
        raise ArgError(f"unknown args: {', '.join(sorted(unknown))}")

    argv = [sys.executable, "-u", job["script"]]
    shown = list(argv)
    argv += job.get("fixed_args", [])
    shown += job.get("fixed_args", [])
    positionals: list[tuple[str, str]] = []

    for name, arg in spec.items():
        val = _coerce(arg, values.get(name))
        if val is None and arg["kind"] != "bool":
            fb = arg.get("fallback_env")
            if fb and os.getenv(fb):
                val = _coerce(arg, os.environ[fb])
            else:
                continue
        secret = arg["kind"] == "secret"
        if arg["kind"] == "bool":
            if val is None:
                continue
            if arg.get("negatable"):
                flag = arg["flag"] if val else "--no-" + arg["flag"].lstrip("-")
                argv.append(flag)
                shown.append(flag)
            elif val:
                argv.append(arg["flag"])
                shown.append(arg["flag"])
            continue
        if arg.get("positional"):
            positionals.append((str(val), "****" if secret else str(val)))
            continue
        # --flag=value so values starting with "-" can't be parsed as extra flags
        argv.append(f"{arg['flag']}={val}")
        shown.append(f"{arg['flag']}={'****' if secret else val}")

    if positionals:
        argv.append("--")
        shown.append("--")
    for real, masked in positionals:
        argv.append(real)
        shown.append(masked)
    return argv, shown
