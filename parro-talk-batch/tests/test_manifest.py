import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from app.manifest import ArgError, build_command, load_jobs, strip_secrets  # noqa: E402

JOBS = load_jobs()


def tail(job_id, values):
    argv, shown = build_command(JOBS[job_id], values)
    return argv[3:], shown[3:]


def test_all_scripts_exist():
    batch_dir = Path(__file__).resolve().parent.parent
    for job in JOBS.values():
        assert (batch_dir / job["script"]).is_file(), job["script"]


def test_flags_and_bools():
    argv, _ = tail("backfill_edge_tts", {"limit": "500", "dry_run": True, "concurrency": 4})
    assert argv == ["--concurrency=4", "--limit=500", "--dry-run"]


def test_negatable_bool():
    argv, _ = tail("backfill_word_forms", {"only_empty": False})
    assert argv == ["--no-only-empty"]
    argv, _ = tail("backfill_word_forms", {"only_empty": True})
    assert argv == ["--only-empty"]


def test_dash_value_cannot_inject_flag():
    argv, _ = tail("backfill_lesson_embeddings", {"search": "--force"})
    assert argv == ["--search=--force"]


def test_secret_positional_masked_and_separated(monkeypatch):
    monkeypatch.delenv("GROQ_API_KEYS", raising=False)
    argv, shown = tail("check_groq_keys", {"keys": "gsk_a,gsk_b"})
    assert argv[-2:] == ["--", "gsk_a,gsk_b"]
    assert shown[-1] == "****" and "gsk_a" not in " ".join(shown)
    assert "--no-clipboard" in argv


def test_secret_env_fallback(monkeypatch):
    monkeypatch.setenv("GROQ_API_KEYS", "gsk_env")
    argv, shown = tail("check_groq_keys", {})
    assert argv[-1] == "gsk_env" and shown[-1] == "****"


def test_validation_errors():
    with pytest.raises(ArgError):
        build_command(JOBS["backfill_edge_tts"], {"limit": "abc"})
    with pytest.raises(ArgError):
        build_command(JOBS["backfill_edge_tts"], {"nope": 1})
    with pytest.raises(ArgError):
        build_command(JOBS["retry_lessons_gradually"], {"visibility": "PUBLIC"})
    with pytest.raises(ArgError):
        build_command(JOBS["backfill_lesson_embeddings"], {"search": "a\nb"})
    with pytest.raises(ArgError):
        build_command(JOBS["backfill_edge_tts"], {"limit": True})
    with pytest.raises(ArgError):
        build_command(JOBS["check_groq_keys"], {"timeout": True})
    with pytest.raises(ArgError):
        build_command(JOBS["check_groq_keys"], {"timeout": "nan"})
    with pytest.raises(ArgError):
        build_command(JOBS["check_groq_keys"], {"timeout": "inf"})


def test_fallback_env_is_validated(monkeypatch):
    monkeypatch.setenv("GROQ_API_KEYS", "line1\nline2")
    with pytest.raises(ArgError):
        build_command(JOBS["check_groq_keys"], {})


def test_strip_secrets():
    assert strip_secrets(JOBS["check_groq_keys"], {"keys": "x", "timeout": 3}) == {"timeout": 3}


def test_retry_checkpoint_goes_to_data_volume():
    argv, _ = tail("retry_lessons_gradually", {})
    assert "--checkpoint=/data/retry_lessons_checkpoint.json" in argv


def test_missing_env(monkeypatch):
    from app.manifest import missing_env
    job = JOBS["retry_lessons_gradually"]
    for v in ("PARROTALK_ADMIN_TOKEN", "PARROTALK_ADMIN_EMAIL", "PARROTALK_ADMIN_PASSWORD"):
        monkeypatch.delenv(v, raising=False)
    assert missing_env(job)
    monkeypatch.setenv("PARROTALK_ADMIN_EMAIL", "a@b")
    assert missing_env(job)
    monkeypatch.setenv("PARROTALK_ADMIN_PASSWORD", "x")
    assert missing_env(job) == []


def test_backfill_dictation_blanks_manifest():
    job = JOBS["backfill_dictation_blanks"]
    args = {a["name"]: a for a in job["args"]}
    assert job["requires_env"] == ["LLM_BASE_URL,LLM_API_KEY"]
    assert args["limit"]["default"] == 1
    assert args["batch_size"]["default"] == 6
    assert args["timeout"]["default"] == 240
    assert args["dry_run"]["default"] is True
    assert "redis_url" in args
    assert "llm_api_key" not in args
    argv, _ = tail("backfill_dictation_blanks", {"limit": 1, "batch_size": 6, "timeout": 240, "dry_run": True})
    assert argv == ["--limit=1", "--batch-size=6", "--dry-run", "--timeout=240"]
