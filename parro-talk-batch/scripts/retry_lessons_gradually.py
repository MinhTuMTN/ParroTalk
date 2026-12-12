#!/usr/bin/env python3
"""Gradually retry existing lessons on ParroTalk Production within Groq quota limits.

Features:
- Authenticates as Admin via POST /api/auth/login (or uses PARROTALK_ADMIN_TOKEN).
- Inspects live Groq API key statuses via GET /api/admin/ai-keys to calculate
  safe daily audio/lesson capacity based on active key count.
- Fetches COMPLETED lessons (prioritizing PUBLIC before HIDDEN) and skips any
  lesson already recorded in the local checkpoint JSON or updated on/after --cutoff.
- Runs strictly sequentially (1 lesson at a time, no multi-threading) with polling
  and inter-lesson cooldown to avoid Groq anti-abuse triggers.
- Stops immediately if any Groq key shows signs of account lock / permanent
  quarantine, or if all Groq keys enter rate-limit cooldown.
"""

from __future__ import annotations

import argparse
import getpass
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any

DEFAULT_BASE_URL = "https://api.parrotalk.fun"
DEFAULT_CUTOFF = "2026-12-04T00:00:00"
DEFAULT_CHECKPOINT_PATH = Path(__file__).resolve().parent / ".retry_lessons_checkpoint.json"

# Groq Free Tier per-key limits:
# - Whisper: ~7,200 audio-sec/hour and ~28,800 audio-sec/day per key
# - LLM (openai/gpt-oss-120b): ~200,000 tokens/day per key
GROQ_WHISPER_AUDIO_SEC_PER_KEY_PER_DAY = 28_800
GROQ_WHISPER_AUDIO_SEC_PER_KEY_PER_HOUR = 7_200
GROQ_TPD_PER_KEY = 200_000
DEFAULT_SAFETY_RATIO = 0.60
DEFAULT_MAX_LESSONS_PER_KEY_PER_DAY = 58

ACCOUNT_LOCK_KEYWORDS = (
    "organization_restricted",
    "account_deactivated",
    "deactivated",
    "suspended",
    "terminated",
    "banned",
    "invalid_api_key",
    "unauthorized",
    "forbidden",
    "revoked",
)


class AccountLockDetectedError(RuntimeError):
    """Raised immediately when an AI key appears locked, revoked, or permanently quarantined."""


class AllKeysRateLimitedError(RuntimeError):
    """Raised when every configured Groq key is rate-limited or in cooldown."""


@dataclass(frozen=True)
class KeyHealthSummary:
    provider_name: str
    total_keys: int
    active_keys: int
    cooldown_keys: int
    disabled_keys: int
    locked_keys: list[dict[str, Any]]
    cooldown_details: list[dict[str, Any]]


def _is_account_lock_error(last_error: str | None, status: str | None) -> bool:
    status_upper = (status or "").upper()
    err_lower = (last_error or "").lower()
    if "PERMANENT" in status_upper:
        return True
    return any(kw in err_lower for kw in ACCOUNT_LOCK_KEYWORDS)


def analyze_groq_keys(providers: list[dict[str, Any]]) -> KeyHealthSummary:
    """Summarize Groq key health and detect locked/quarantined or rate-limited keys."""
    groq = next(
        (p for p in providers if str(p.get("providerName", "")).lower() == "groq"),
        None,
    )
    if not groq:
        return KeyHealthSummary(
            provider_name="groq",
            total_keys=0,
            active_keys=0,
            cooldown_keys=0,
            disabled_keys=0,
            locked_keys=[],
            cooldown_details=[],
        )

    keys = groq.get("keys") or []
    active = 0
    cooldown = 0
    disabled = 0
    locked: list[dict[str, Any]] = []
    cooldown_details: list[dict[str, Any]] = []

    for item in keys:
        if item.get("disabled"):
            disabled += 1
            continue

        status = str(item.get("status") or "").upper()
        last_error = item.get("lastError")
        rem = item.get("quarantineRemainingSeconds") or 0

        if _is_account_lock_error(last_error, status):
            locked.append(item)
            continue

        if status in {"COOLDOWN", "RATE_LIMITED", "QUARANTINED"} or rem > 0:
            cooldown += 1
            cooldown_details.append(item)
            continue

        if status in {"HEALTHY", "ACTIVE", "AVAILABLE", "OK", ""}:
            active += 1
        else:
            # Unknown non-healthy status without permanent lock keywords -> treat as cooldown
            cooldown += 1
            cooldown_details.append(item)

    return KeyHealthSummary(
        provider_name="groq",
        total_keys=len(keys),
        active_keys=active,
        cooldown_keys=cooldown,
        disabled_keys=disabled,
        locked_keys=locked,
        cooldown_details=cooldown_details,
    )


def calculate_recommended_budget(
    active_keys: int,
    safety_ratio: float = DEFAULT_SAFETY_RATIO,
) -> dict[str, int]:
    """Calculate daily audio, lesson, and Groq LLM token budget from active Groq key count."""
    if active_keys <= 0 or safety_ratio <= 0:
        return {"max_minutes": 0, "max_lessons": 0, "hourly_minutes": 0, "max_groq_tokens": 0}
    max_seconds = int(active_keys * GROQ_WHISPER_AUDIO_SEC_PER_KEY_PER_DAY * safety_ratio)
    hourly_seconds = int(active_keys * GROQ_WHISPER_AUDIO_SEC_PER_KEY_PER_HOUR * safety_ratio)
    return {
        "max_minutes": max_seconds // 60,
        "max_lessons": int(active_keys * DEFAULT_MAX_LESSONS_PER_KEY_PER_DAY * safety_ratio),
        "hourly_minutes": hourly_seconds // 60,
        "max_groq_tokens": int(active_keys * GROQ_TPD_PER_KEY * safety_ratio),
    }


def parse_iso_datetime(value: str | None) -> datetime | None:
    if not value:
        return None
    cleaned = value.strip()
    if cleaned.endswith("Z"):
        cleaned = cleaned[:-1] + "+00:00"
    try:
        dt = datetime.fromisoformat(cleaned)
        return dt.replace(tzinfo=None)
    except ValueError:
        return None


def filter_and_prioritize_lessons(
    lessons: list[dict[str, Any]],
    *,
    completed_ids: set[str],
    failed_ids: set[str],
    cutoff: datetime | None,
    retry_failed: bool = False,
    visibility_filter: str | None = None,
) -> list[dict[str, Any]]:
    """Keep COMPLETED lessons needing retry, ordered PUBLIC first then oldest updatedAt."""
    selected: list[dict[str, Any]] = []
    seen: set[str] = set()

    for lesson in lessons:
        lid = str(lesson.get("id") or "")
        if not lid or lid in seen:
            continue
        seen.add(lid)

        if str(lesson.get("status") or "").upper() != "DONE":
            continue

        vis = str(lesson.get("visibilityStatus") or "").upper()
        if visibility_filter and vis != visibility_filter.upper():
            continue

        if lid in completed_ids:
            continue
        if not retry_failed and lid in failed_ids:
            continue

        if cutoff is not None:
            updated_at = parse_iso_datetime(lesson.get("updatedAt"))
            if updated_at is not None and updated_at >= cutoff:
                continue

        selected.append(lesson)

    def sort_key(item: dict[str, Any]) -> tuple[int, str]:
        vis = str(item.get("visibilityStatus") or "").upper()
        vis_rank = 0 if vis == "PUBLISHED" else 1
        updated = str(item.get("updatedAt") or item.get("createdAt") or "")
        return (vis_rank, updated)

    selected.sort(key=sort_key)
    return selected


def load_checkpoint(path: Path) -> dict[str, Any]:
    if not path.exists():
        return {"completed": {}, "failed": {}, "runs": []}
    with path.open("r", encoding="utf-8") as fh:
        data = json.load(fh)
    data.setdefault("completed", {})
    data.setdefault("failed", {})
    data.setdefault("runs", [])
    return data


def save_checkpoint(path: Path, data: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = path.with_suffix(path.suffix + ".tmp")
    with tmp_path.open("w", encoding="utf-8") as fh:
        json.dump(data, fh, indent=2, ensure_ascii=False)
    tmp_path.replace(path)


class ParroTalkClient:
    """Minimal stdlib HTTP client for ParroTalk Admin & Audio endpoints."""

    def __init__(self, base_url: str, token: str | None = None, timeout: int = 30) -> None:
        self.base_url = base_url.rstrip("/")
        self.token = token
        self.timeout = timeout

    def _request(self, method: str, path: str, body: dict[str, Any] | None = None) -> Any:
        url = f"{self.base_url}{path}"
        headers = {
            "Accept": "application/json",
            "User-Agent": "parrotalk-lesson-retry/1.0",
        }
        data: bytes | None = None
        if body is not None:
            headers["Content-Type"] = "application/json"
            data = json.dumps(body).encode("utf-8")
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"

        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                raw = resp.read().decode("utf-8")
                return json.loads(raw) if raw else {}
        except urllib.error.HTTPError as exc:
            err_body = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"HTTP {exc.code} on {method} {path}: {err_body}") from exc
        except urllib.error.URLError as exc:
            raise RuntimeError(f"Network error on {method} {path}: {exc.reason}") from exc

    def login(self, email: str, password: str) -> str:
        payload = self._request("POST", "/api/auth/login", {"email": email, "password": password})
        result = payload.get("result") or {}
        token = result.get("token")
        if not token:
            raise RuntimeError("Login succeeded but response did not include result.token")
        self.token = token
        return token

    def get_ai_keys(self) -> list[dict[str, Any]]:
        payload = self._request("GET", "/api/admin/ai-keys")
        return payload.get("result") or []

    def list_all_admin_lessons(self, page_size: int = 50) -> list[dict[str, Any]]:
        all_items: list[dict[str, Any]] = []
        page = 0
        while True:
            qs = urllib.parse.urlencode({"page": page, "size": page_size})
            resp = self._request("GET", f"/api/admin/lessons?{qs}")
            content = resp.get("content") or []
            all_items.extend(content)
            total_pages = int(resp.get("totalPages") or 0)
            page += 1
            if page >= total_pages or not content:
                break
        return all_items

    def get_lesson_detail(self, lesson_id: str) -> dict[str, Any]:
        return self._request("GET", f"/api/admin/lessons/{lesson_id}")

    def retry_lesson(self, lesson_id: str) -> dict[str, Any]:
        return self._request("GET", f"/api/audio/retry/{lesson_id}")

    def get_groq_total_tokens(self) -> int:
        payload = self._request("GET", "/api/admin/ai-usage/models")
        models = payload.get("result") or []
        return sum(
            int(item.get("totalTokens") or 0)
            for item in models
            if str(item.get("provider") or "").lower() == "groq"
        )


def assert_groq_keys_safe(client: ParroTalkClient) -> KeyHealthSummary:
    """Fetch /api/admin/ai-keys and raise immediately on account lock or total exhaustion."""
    providers = client.get_ai_keys()
    summary = analyze_groq_keys(providers)
    if summary.locked_keys:
        details = "; ".join(
            f"{k.get('maskedApiKey')} ({k.get('status')}: {k.get('lastError')})"
            for k in summary.locked_keys
        )
        raise AccountLockDetectedError(f"Detected locked/quarantined Groq key(s): {details}")
    if summary.total_keys > 0 and summary.active_keys == 0:
        raise AllKeysRateLimitedError(
            f"All {summary.total_keys} Groq key(s) are currently in cooldown or disabled."
        )
    return summary


def wait_for_lesson_completion(
    client: ParroTalkClient,
    lesson_id: str,
    *,
    poll_interval: int,
    timeout_seconds: int,
) -> dict[str, Any]:
    """Poll lesson status sequentially until DONE + translation COMPLETED, or FAILED."""
    deadline = time.monotonic() + timeout_seconds
    last_step = ""
    while time.monotonic() < deadline:
        detail = client.get_lesson_detail(lesson_id)
        status = str(detail.get("status") or "").upper()
        progress = detail.get("progress", 0)
        if status == "FAILED":
            return detail
        if status == "DONE":
            total_segments = int(detail.get("totalSegments") or 0)
            summary = detail.get("translationSummary") or {}
            tr_status = str(summary.get("status") or "").upper()
            if total_segments == 0 or tr_status in {"COMPLETED", "FAILED"}:
                return detail
            tr_count = int(summary.get("translatedCount") or 0)
            step_msg = f"DONE -> translation: {tr_status or 'PENDING'} ({tr_count}/{total_segments})"
        else:
            step_msg = f"{status} ({progress}%)"
        if step_msg != last_step:
            print(f"    -> status: {step_msg}")
            last_step = step_msg
        time.sleep(poll_interval)
    raise TimeoutError(f"Lesson {lesson_id} did not finish within {timeout_seconds}s")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Gradually retry existing ParroTalk lessons within Groq quota limits."
    )
    parser.add_argument("--base-url", default=os.getenv("PARROTALK_BASE_URL", DEFAULT_BASE_URL))
    parser.add_argument("--email", default=os.getenv("PARROTALK_ADMIN_EMAIL"))
    parser.add_argument("--password", default=os.getenv("PARROTALK_ADMIN_PASSWORD"))
    parser.add_argument("--token", default=os.getenv("PARROTALK_ADMIN_TOKEN"))
    parser.add_argument("--cutoff", default=DEFAULT_CUTOFF, help="Skip lessons with updatedAt >= cutoff (ISO)")
    parser.add_argument("--no-cutoff", action="store_true", help="Do not filter by updatedAt")
    parser.add_argument("--visibility", choices=["PUBLISHED", "HIDDEN"], default=None)
    parser.add_argument("--safety-ratio", type=float, default=DEFAULT_SAFETY_RATIO, help="Fraction of Groq daily limit to use (e.g. 0.90)")
    parser.add_argument("--max-lessons", type=int, default=None, help="Max lessons for this run")
    parser.add_argument("--max-minutes", type=int, default=None, help="Max total audio minutes for this run")
    parser.add_argument("--max-groq-tokens", type=int, default=None, help="Max Groq LLM tokens to spend in this run")
    parser.add_argument("--delay-seconds", type=int, default=15, help="Cooldown between lessons")
    parser.add_argument("--poll-interval", type=int, default=5, help="Seconds between status polls")
    parser.add_argument("--lesson-timeout", type=int, default=900, help="Max seconds to wait per lesson")
    parser.add_argument("--max-consecutive-failures", type=int, default=2)
    parser.add_argument("--retry-failed", action="store_true", help="Also retry lessons previously marked failed")
    parser.add_argument("--checkpoint", type=Path, default=DEFAULT_CHECKPOINT_PATH)
    parser.add_argument("--save-diff", type=Path, default=None, help="Save before/after segments JSON for review")
    parser.add_argument("--dry-run", action="store_true", help="Show quota math and lesson queue without retrying")
    return parser


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    client = ParroTalkClient(args.base_url, token=args.token)

    if not client.token:
        email = args.email or input("Admin email: ").strip()
        password = args.password or getpass.getpass("Admin password: ")
        print(f"Logging in to {args.base_url} as {email}...")
        client.login(email, password)

    print("Checking Groq API keys on Production...")
    try:
        key_summary = assert_groq_keys_safe(client)
    except AccountLockDetectedError as exc:
        print(f"[STOP - ACCOUNT LOCK] {exc}", file=sys.stderr)
        return 2
    except AllKeysRateLimitedError as exc:
        print(f"[STOP - RATE LIMITED] {exc}", file=sys.stderr)
        return 3

    budget = calculate_recommended_budget(key_summary.active_keys, safety_ratio=args.safety_ratio)
    eff_max_lessons = args.max_lessons if args.max_lessons is not None else budget["max_lessons"]
    eff_max_minutes = args.max_minutes if args.max_minutes is not None else budget["max_minutes"]
    eff_max_groq_tokens = args.max_groq_tokens if args.max_groq_tokens is not None else budget["max_groq_tokens"]

    print(
        f"Groq Keys: total={key_summary.total_keys}, active={key_summary.active_keys}, "
        f"cooldown={key_summary.cooldown_keys}, disabled={key_summary.disabled_keys}"
    )
    print(
        f"Recommended daily budget ({key_summary.active_keys} active key(s), {int(args.safety_ratio * 100)}% limit): "
        f"~{budget['max_minutes']} audio min/day (~{budget['hourly_minutes']} min/hour), "
        f"~{budget['max_lessons']} lessons/day, ~{budget['max_groq_tokens']:,} Groq tokens/day"
    )
    print(
        f"Active run limits: max_lessons={eff_max_lessons}, max_minutes={eff_max_minutes}, "
        f"max_groq_tokens={eff_max_groq_tokens:,}"
    )

    checkpoint = load_checkpoint(args.checkpoint)
    completed_ids = set(checkpoint["completed"].keys())
    failed_ids = set(checkpoint["failed"].keys())
    cutoff = None if args.no_cutoff else parse_iso_datetime(args.cutoff)

    print("Fetching lesson list from /api/admin/lessons...")
    all_lessons = client.list_all_admin_lessons()
    queue = filter_and_prioritize_lessons(
        all_lessons,
        completed_ids=completed_ids,
        failed_ids=failed_ids,
        cutoff=cutoff,
        retry_failed=args.retry_failed,
        visibility_filter=args.visibility,
    )

    public_count = sum(1 for item in queue if str(item.get("visibilityStatus")).upper() == "PUBLISHED")
    hidden_count = len(queue) - public_count
    total_queue_min = sum((item.get("duration") or 0) for item in queue) / 60.0
    print(
        f"Pending retry queue: {len(queue)} lessons "
        f"(PUBLISHED={public_count}, HIDDEN={hidden_count}, total={total_queue_min:.1f} audio min)"
    )

    # Select today's slice
    batch: list[dict[str, Any]] = []
    acc_seconds = 0
    max_seconds = eff_max_minutes * 60
    for item in queue:
        if len(batch) >= eff_max_lessons:
            break
        dur = int(item.get("duration") or 0)
        if batch and max_seconds > 0 and (acc_seconds + dur) > max_seconds:
            break
        batch.append(item)
        acc_seconds += dur

    print(f"Selected for this run: {len(batch)} lessons (~{acc_seconds / 60.0:.1f} audio min)")
    if args.dry_run:
        for idx, item in enumerate(batch, 1):
            dur_min = (item.get("duration") or 0) / 60.0
            print(
                f"  [{idx}] {item['id']} | {item.get('visibilityStatus')} | "
                f"{dur_min:.1f}m | updatedAt={item.get('updatedAt')} | {item.get('title')}"
            )
        return 0

    baseline_groq_tokens = client.get_groq_total_tokens()
    print(f"Baseline Groq usage counter: {baseline_groq_tokens:,} tokens")

    consecutive_failures = 0
    processed_count = 0
    diff_records: list[dict[str, Any]] = []

    for idx, item in enumerate(batch, 1):
        lid = str(item["id"])
        title = item.get("title") or "(untitled)"
        dur = int(item.get("duration") or 0)
        print(f"\n[{idx}/{len(batch)}] Retrying {lid} ({item.get('visibilityStatus')}, {dur/60.0:.1f}m): {title}")

        try:
            assert_groq_keys_safe(client)
            before_segments: list[dict[str, Any]] | None = None
            if args.save_diff is not None:
                before_detail = client.get_lesson_detail(lid)
                before_segments = before_detail.get("segments") or []

            client.retry_lesson(lid)
            detail = wait_for_lesson_completion(
                client,
                lid,
                poll_interval=args.poll_interval,
                timeout_seconds=args.lesson_timeout,
            )
            status = str(detail.get("status") or "").upper()
            tr_status = str((detail.get("translationSummary") or {}).get("status") or "").upper()
            after_keys = assert_groq_keys_safe(client)

            if status == "DONE" and tr_status != "FAILED":
                consecutive_failures = 0
                processed_count += 1
                used_tokens = max(0, client.get_groq_total_tokens() - baseline_groq_tokens)
                checkpoint["completed"][lid] = {
                    "title": title,
                    "visibilityStatus": item.get("visibilityStatus"),
                    "duration": dur,
                    "oldTotalSegments": item.get("totalSegments"),
                    "newTotalSegments": detail.get("totalSegments"),
                    "translationStatus": tr_status,
                    "retriedAt": datetime.now().isoformat(timespec="seconds"),
                }
                checkpoint["failed"].pop(lid, None)
                save_checkpoint(args.checkpoint, checkpoint)
                if args.save_diff is not None:
                    diff_records.append(
                        {
                            "lessonId": lid,
                            "title": title,
                            "duration": dur,
                            "beforeSegmentCount": len(before_segments or []),
                            "afterSegmentCount": len(detail.get("segments") or []),
                            "beforeSegments": before_segments or [],
                            "afterSegments": detail.get("segments") or [],
                        }
                    )
                    save_checkpoint(args.save_diff, {"lessons": diff_records})
                print(
                    f"  [OK] DONE + translation={tr_status or 'N/A'} "
                    f"(segments: {item.get('totalSegments')} -> {detail.get('totalSegments')}, "
                    f"Groq tokens spent: {used_tokens:,}/{eff_max_groq_tokens:,}, "
                    f"active keys: {after_keys.active_keys}/{after_keys.total_keys})"
                )
                if eff_max_groq_tokens > 0 and used_tokens >= eff_max_groq_tokens:
                    print(
                        f"\n[STOP - TOKEN BUDGET REACHED] Spent {used_tokens:,} >= {eff_max_groq_tokens:,} Groq tokens. "
                        "Stopping safely for today."
                    )
                    return 0
            else:
                consecutive_failures += 1
                checkpoint["failed"][lid] = {
                    "title": title,
                    "status": status,
                    "translationStatus": tr_status,
                    "currentStep": detail.get("currentStep"),
                    "failedAt": datetime.now().isoformat(timespec="seconds"),
                }
                save_checkpoint(args.checkpoint, checkpoint)
                print(
                    f"  [FAILED] Lesson ended with status={status}, translation={tr_status}, "
                    f"step={detail.get('currentStep')}"
                )
        except AccountLockDetectedError as exc:
            print(f"\n[STOP - ACCOUNT LOCK] {exc}", file=sys.stderr)
            return 2
        except AllKeysRateLimitedError as exc:
            print(f"\n[STOP - ALL KEYS RATE LIMITED] {exc}", file=sys.stderr)
            return 3
        except Exception as exc:
            consecutive_failures += 1
            checkpoint["failed"][lid] = {
                "title": title,
                "error": str(exc),
                "failedAt": datetime.now().isoformat(timespec="seconds"),
            }
            save_checkpoint(args.checkpoint, checkpoint)
            print(f"  [ERROR] {exc}", file=sys.stderr)
            try:
                assert_groq_keys_safe(client)
            except AccountLockDetectedError as lock_exc:
                print(f"\n[STOP - ACCOUNT LOCK] {lock_exc}", file=sys.stderr)
                return 2
            except AllKeysRateLimitedError as rl_exc:
                print(f"\n[STOP - ALL KEYS RATE LIMITED] {rl_exc}", file=sys.stderr)
                return 3

        if consecutive_failures >= args.max_consecutive_failures:
            print(
                f"\n[STOP] Reached {consecutive_failures} consecutive failures. Stopping safely.",
                file=sys.stderr,
            )
            return 1

        if idx < len(batch) and args.delay_seconds > 0:
            print(f"  Sleeping {args.delay_seconds}s before next lesson...")
            time.sleep(args.delay_seconds)

    print(f"\nDone! Successfully retried {processed_count}/{len(batch)} lessons in this run.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
