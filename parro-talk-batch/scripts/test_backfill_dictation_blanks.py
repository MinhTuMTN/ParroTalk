#!/usr/bin/env python3
"""Unit tests for scripts/backfill_dictation_blanks.py."""

from __future__ import annotations

import json
import os
import socket
import sys
import threading
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest
import requests

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import backfill_dictation_blanks as bdb  # noqa: E402
from backfill_lesson_embeddings import RateLimitExhaustedError  # noqa: E402


def _make_response(
    status_code: int,
    payload: dict | None = None,
    headers: dict | None = None,
    text: str = "",
):
    resp = MagicMock()
    resp.status_code = status_code
    resp.headers = headers or {}
    resp.text = text
    if payload is not None:
        resp.json.return_value = payload
    else:
        resp.json.side_effect = ValueError("No JSON body")
    return resp


def _make_mock_conn(rows: list[tuple]):
    cur = MagicMock()
    cur.fetchall.return_value = rows
    cur_cm = MagicMock()
    cur_cm.__enter__.return_value = cur
    cur_cm.__exit__.return_value = False
    conn = MagicMock()
    conn.cursor.return_value = cur_cm
    return conn, cur


def _slot_indices(payload: dict, mode: str) -> list[int]:
    return [slot["wordIndex"] for slot in payload["levels"][mode]]


def _max_consecutive_run(indices: list[int]) -> int:
    run = best = 0
    prev = None
    for idx in sorted(indices):
        run = run + 1 if prev is not None and idx == prev + 1 else 1
        best = max(best, run)
        prev = idx
    return best


def _assert_strict_schema(payload: dict, expected_word_count: int) -> None:
    assert set(payload.keys()) == {"v", "wordCount", "suitable", "levels"}
    assert payload["v"] == 2
    assert payload["wordCount"] == expected_word_count
    assert set(payload["levels"].keys()) == {"EASY", "MEDIUM", "HARD"}
    for mode in ("EASY", "MEDIUM", "HARD"):
        slots = payload["levels"][mode]
        assert isinstance(slots, list)
        for slot in slots:
            assert set(slot.keys()) == {"wordIndex"}
            assert isinstance(slot["wordIndex"], int) and not isinstance(slot["wordIndex"], bool)


def _make_seg(local_id: int, text: str, seg_id: str | None = None) -> dict:
    return {
        "local_id": local_id,
        "id": seg_id or f"seg-{local_id}",
        "text": text,
        "words": bdb.extract_word_tokens(text),
    }


def _read_resp_command(rfile) -> list[str]:
    header = rfile.readline()
    if not header or not header.startswith(b"*"):
        return []
    count = int(header[1:].strip())
    args: list[str] = []
    for _ in range(count):
        len_line = rfile.readline()
        length = int(len_line[1:].strip())
        data = rfile.read(length + 2)[:length]
        args.append(data.decode("utf-8"))
    return args


def _run_fake_redis_server(replies: list[bytes]):
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.bind(("127.0.0.1", 0))
    server.listen(1)
    port = server.getsockname()[1]
    received_commands: list[list[str]] = []

    def serve() -> None:
        conn, _ = server.accept()
        with conn, conn.makefile("rb") as rfile:
            for reply in replies:
                cmd = _read_resp_command(rfile)
                if not cmd:
                    break
                received_commands.append(cmd)
                conn.sendall(reply)
        server.close()

    thread = threading.Thread(target=serve, daemon=True)
    thread.start()
    return port, received_commands, thread


def test_tokenizer_parity_with_java_and_ts():
    text = "Don't worry, my co-worker said I\u2019m fine!"
    words = bdb.extract_word_tokens(text)
    assert [w["wordIndex"] for w in words] == list(range(7))
    assert [w["text"] for w in words] == ["Don't", "worry", "my", "co-worker", "said", "I\u2019m", "fine"]
    assert [w["normalized"] for w in words] == ["don't", "worry", "my", "co-worker", "said", "i'm", "fine"]

    assert bdb.extract_word_tokens(None) == []
    assert bdb.extract_word_tokens("") == []
    assert bdb.extract_word_tokens("... ! ?") == []


def test_is_suitable_segment():
    for unsuitable in ("[Music]", "(Applause)", "...", "Uh.", "Uh oh!"):
        words = bdb.extract_word_tokens(unsuitable)
        assert bdb.is_suitable_segment(unsuitable, words) is False, f"Expected unsuitable: {unsuitable}"

    short3 = "Coffee tastes amazing."
    words = bdb.extract_word_tokens(short3)
    assert len(words) == 3
    assert bdb.is_suitable_segment(short3, words) is True


def test_resolve_blank_range_matches_java_config():
    assert bdb.resolve_blank_range(0, "EASY") == (0, 0)
    assert bdb.resolve_blank_range(1, "HARD") == (0, 0)

    assert bdb.resolve_blank_range(2, "EASY") == (1, 1)
    assert bdb.resolve_blank_range(2, "MEDIUM") == (1, 1)
    assert bdb.resolve_blank_range(2, "HARD") == (1, 1)
    assert bdb.resolve_blank_range(3, "EASY") == (1, 1)
    assert bdb.resolve_blank_range(3, "MEDIUM") == (1, 1)
    assert bdb.resolve_blank_range(3, "HARD") == (1, 2)
    assert bdb.resolve_blank_range(4, "HARD") == (1, 2)

    assert bdb.resolve_blank_range(6, "EASY") == (1, 1)
    assert bdb.resolve_blank_range(6, "MEDIUM") == (2, 2)
    assert bdb.resolve_blank_range(6, "HARD") == (3, 3)

    assert bdb.resolve_blank_range(10, "EASY") == (1, 2)
    assert bdb.resolve_blank_range(10, "MEDIUM") == (3, 4)
    assert bdb.resolve_blank_range(10, "HARD") == (5, 6)

    assert bdb.resolve_blank_range(15, "EASY") == (2, 3)
    assert bdb.resolve_blank_range(15, "MEDIUM") == (4, 6)
    assert bdb.resolve_blank_range(15, "HARD") == (7, 9)

    assert bdb.resolve_blank_range(22, "EASY") == (3, 4)
    assert bdb.resolve_blank_range(22, "MEDIUM") == (6, 8)
    assert bdb.resolve_blank_range(22, "HARD") == (9, 12)


def test_normalize_chat_completions_url():
    assert (
        bdb.normalize_chat_completions_url("http://example.local:8080")
        == "http://example.local:8080/v1/chat/completions"
    )
    assert (
        bdb.normalize_chat_completions_url("http://example.local:8080/v1/")
        == "http://example.local:8080/v1/chat/completions"
    )
    assert (
        bdb.normalize_chat_completions_url("http://example.local:8080/v1/chat/completions/")
        == "http://example.local:8080/v1/chat/completions"
    )


def test_load_env_files_reads_all_keys_without_overriding_shell(tmp_path, monkeypatch):
    env_file = tmp_path / "custom.env"
    env_file.write_text(
        "\n".join(
            [
                "DATABASE_URL=postgresql://u:p@db:5432/parrotalk",
                "LLM_BASE_URL=http://llm.local:8080/v1",
                "LLM_API_KEY=secret-from-file",
                "LLM_MODEL=model-from-file",
                "REDIS_URL=redis://redis.local:6379/2",
            ]
        ),
        encoding="utf-8",
    )
    for var in ("DATABASE_URL", "LLM_BASE_URL", "LLM_API_KEY", "REDIS_URL"):
        monkeypatch.delenv(var, raising=False)
    monkeypatch.setenv("LLM_MODEL", "shell-override-model")

    bdb.load_env_files(env_file=str(env_file), default_env_paths=[])

    assert os.environ["DATABASE_URL"] == "postgresql://u:p@db:5432/parrotalk"
    assert os.environ["LLM_BASE_URL"] == "http://llm.local:8080/v1"
    assert os.environ["LLM_API_KEY"] == "secret-from-file"
    assert os.environ["REDIS_URL"] == "redis://redis.local:6379/2"
    assert os.environ["LLM_MODEL"] == "shell-override-model"

    with pytest.raises(FileNotFoundError):
        bdb.load_env_files(env_file=str(tmp_path / "missing.env"), default_env_paths=[])


def test_evict_lesson_cache_keys_resp_plain_auth_select_and_error():
    # Plain DEL
    port, cmds, t = _run_fake_redis_server([b":2\r\n"])
    deleted = bdb.evict_lesson_cache_keys(f"redis://127.0.0.1:{port}", ["lid-1", "lid-2", "lid-1"])
    t.join(timeout=2)
    assert deleted == 2
    assert cmds == [["DEL", "lessonDetailCache_v2::lid-1", "lessonDetailCache_v2::lid-2"]]

    # AUTH + SELECT + DEL
    port2, cmds2, t2 = _run_fake_redis_server([b"+OK\r\n", b"+OK\r\n", b":1\r\n"])
    deleted2 = bdb.evict_lesson_cache_keys(f"redis://alice:s%40cret@127.0.0.1:{port2}/3", ["lid-9"])
    t2.join(timeout=2)
    assert deleted2 == 1
    assert cmds2 == [
        ["AUTH", "alice", "s@cret"],
        ["SELECT", "3"],
        ["DEL", "lessonDetailCache_v2::lid-9"],
    ]

    # Redis error reply raises RuntimeError
    port3, _, t3 = _run_fake_redis_server([b"-NOAUTH Authentication required.\r\n"])
    with pytest.raises(RuntimeError, match="NOAUTH"):
        bdb.evict_lesson_cache_keys(f"redis://127.0.0.1:{port3}", ["lid-1"])
    t3.join(timeout=2)

    assert bdb.evict_lesson_cache_keys("redis://127.0.0.1:1", []) == 0


def test_build_prompt_messages_includes_raw_text_tokens_and_dynamic_med_spec():
    segs = [
        _make_seg(0, "Coffee tastes amazing."),
        _make_seg(1, "Wait, did she really say that?"),
    ]
    msgs = bdb.build_prompt_messages(segs, lesson_title="Morning Chat", lesson_program="BBC")
    user_content = msgs[1]["content"]
    assert "Lesson Title: Morning Chat" in user_content
    assert "Text: Coffee tastes amazing." in user_content
    assert "Tokens: 0:Coffee 1:tastes 2:amazing" in user_content
    assert "medium_add=0 (total 1..1)" in user_content
    assert "Text: Wait, did she really say that?" in user_content


def test_format_masked_sentence():
    words = bdb.extract_word_tokens("Students discuss complex ideas.")
    assert bdb.format_masked_sentence(words, [{"wordIndex": 1}, {"wordIndex": 3}]) == (
        "Students [discuss] complex [ideas]"
    )


def test_parse_clean_incremental_json_with_strict_schema():
    seg = _make_seg(0, "My colleague actually brought fifteen fresh notebooks to the office.")
    raw = json.dumps(
        {
            "segments": [
                {"id": 0, "easy": [4, 6], "medium_add": [1, 9], "hard_add": [2, 7]},
            ]
        }
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw, [seg])
    assert errors == {}
    payload = valid[0]
    _assert_strict_schema(payload, 10)
    easy = set(_slot_indices(payload, "EASY"))
    med = set(_slot_indices(payload, "MEDIUM"))
    hard = set(_slot_indices(payload, "HARD"))
    assert easy == {4, 6}
    assert med == {1, 4, 6, 9}
    assert hard == {1, 2, 4, 6, 7, 9}
    assert easy.issubset(med)
    assert med.issubset(hard)
    assert _slot_indices(payload, "HARD") == sorted(hard)


def test_parse_strips_think_blocks_unclosed_think_and_prose_wrapped_fences():
    seg = _make_seg(0, "Students discuss complex ideas every morning.")
    raw_fenced = (
        "<think>\nLet me pick the best content words...\n</think>\n"
        "Here is the result {note}:\n"
        "```json\n"
        '{"segments": [{"id": 0, "easy": [2], "medium_add": [0], "hard_add": [4]}]}\n'
        "```\nHope this helps {again}!"
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw_fenced, [seg])
    assert errors == {}
    _assert_strict_schema(valid[0], 6)
    assert _slot_indices(valid[0], "EASY") == [2]
    assert _slot_indices(valid[0], "MEDIUM") == [0, 2]
    assert _slot_indices(valid[0], "HARD") == [0, 2, 4]

    # Unclosed <think> tail stripped cleanly
    raw_unclosed = (
        '{"segments": [{"id": 0, "easy": [2], "medium_add": [0], "hard_add": [4]}]}'
        "\n<think>unclosed reasoning..."
    )
    valid2, errors2 = bdb.parse_and_validate_batch_response(raw_unclosed, [seg])
    assert errors2 == {}
    assert _slot_indices(valid2[0], "HARD") == [0, 2, 4]


def test_parse_fallback_cumulative_and_mixed_schema():
    seg = _make_seg(0, "My colleague actually brought fifteen fresh notebooks to the office.")
    raw_cum = json.dumps(
        {
            "segments": [
                {"id": 0, "easy": [4, 6], "medium": [1, 4, 6, 9], "hard": [1, 2, 4, 6, 7, 9]}
            ]
        }
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw_cum, [seg])
    assert errors == {}
    assert _slot_indices(valid[0], "EASY") == [4, 6]
    assert _slot_indices(valid[0], "MEDIUM") == [1, 4, 6, 9]
    assert _slot_indices(valid[0], "HARD") == [1, 2, 4, 6, 7, 9]

    # Mixed keys: cumulative medium + incremental hard_add resolved independently
    raw_mixed = json.dumps(
        {
            "segments": [
                {"id": 0, "easy": [4, 6], "medium": [1, 4, 6, 9], "hard_add": [2, 7]}
            ]
        }
    )
    valid_m, errors_m = bdb.parse_and_validate_batch_response(raw_mixed, [seg])
    assert errors_m == {}
    assert _slot_indices(valid_m[0], "MEDIUM") == [1, 4, 6, 9]
    assert _slot_indices(valid_m[0], "HARD") == [1, 2, 4, 6, 7, 9]


def test_light_repair_dedup_out_of_range_overfill_and_consecutive():
    seg = _make_seg(0, "My colleague actually brought fifteen fresh notebooks to the office.")
    raw = json.dumps(
        {
            "segments": [
                {
                    "id": 0,
                    "easy": [4, 4, 5, 6, 99, 9],  # repaired -> [4, 6]
                    "medium_add": [1, 3, 8, 9],  # 3 adjacent to 4 skipped -> takes 1, 8
                    "hard_add": [2, 3, 7, 9],  # 2 makes (1,2) len=2 ok; 3 blocked (1,2,3); 7 makes (6,7,8) blocked; 9 makes (8,9) len=2 ok
                }
            ]
        }
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw, [seg])
    assert errors == {}
    payload = valid[0]
    _assert_strict_schema(payload, 10)
    assert _slot_indices(payload, "EASY") == [4, 6]
    assert _slot_indices(payload, "MEDIUM") == [1, 4, 6, 8]
    hard = _slot_indices(payload, "HARD")
    assert hard == [1, 2, 4, 6, 8, 9]
    assert _max_consecutive_run(hard) <= 2


def test_medium_relaxes_consecutive_without_dropping_easy():
    seg = _make_seg(0, "Students discuss complex ideas every morning.")
    raw = json.dumps(
        {"segments": [{"id": 0, "easy": [2], "medium_add": [3], "hard_add": [0]}]}
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw, [seg])
    assert errors == {}
    assert _slot_indices(valid[0], "EASY") == [2]
    assert _slot_indices(valid[0], "MEDIUM") == [2, 3]
    assert _slot_indices(valid[0], "HARD") == [0, 2, 3]


def test_strict_validation_rejects_missing_keys_collapsed_tiers_and_booleans():
    seg6 = _make_seg(0, "Students discuss complex ideas every morning.")  # E=1..1, M=2..2, H=3..3
    seg8 = _make_seg(1, "One two three four five six seven eight.")  # E=1..2, M=3..4, H=4..4, vis_cap=4
    seg10 = _make_seg(2, "My colleague actually brought fifteen fresh notebooks to the office.")  # E=1..2, M=3..4, H=5..6

    # Missing medium_add / hard_add keys must fail
    valid, errors = bdb.parse_and_validate_batch_response(
        json.dumps({"segments": [{"id": 0, "easy": [2]}]}), [seg6]
    )
    assert valid == {} and "medium_add" in errors[0]

    valid, errors = bdb.parse_and_validate_batch_response(
        json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [0]}]}), [seg6]
    )
    assert valid == {} and "hard_add" in errors[0]

    # Collapsed EASY == MEDIUM == HARD on N=6 rejected
    valid, errors = bdb.parse_and_validate_batch_response(
        json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [], "hard_add": []}]}), [seg6]
    )
    assert valid == {} and 0 in errors

    # Collapsed MEDIUM == HARD on N=10 rejected (medium=4, hard=4 < hard_cap=6)
    valid, errors = bdb.parse_and_validate_batch_response(
        json.dumps(
            {"segments": [{"id": 2, "easy": [4, 6], "medium_add": [1, 9], "hard_add": []}]}
        ),
        [seg10],
    )
    assert valid == {} and "HARD" in errors[2]

    # Legitimate N=8 where MEDIUM already hits vis_cap=4 -> HARD == MEDIUM == 4 allowed
    valid, errors = bdb.parse_and_validate_batch_response(
        json.dumps(
            {"segments": [{"id": 1, "easy": [0, 3], "medium_add": [5, 7], "hard_add": []}]}
        ),
        [seg8],
    )
    assert errors == {}
    assert _slot_indices(valid[1], "MEDIUM") == [0, 3, 5, 7]
    assert _slot_indices(valid[1], "HARD") == [0, 3, 5, 7]

    # Boolean index rejected
    valid, errors = bdb.parse_and_validate_batch_response(
        json.dumps({"segments": [{"id": 0, "easy": [True], "medium_add": [0], "hard_add": [4]}]}),
        [seg6],
    )
    assert valid == {} and 0 in errors


def test_severe_validation_errors_are_rejected():
    seg0 = _make_seg(0, "My colleague actually brought fifteen fresh notebooks to the office.")
    seg1 = _make_seg(1, "Students discuss complex ideas every morning.")

    raw = json.dumps(
        {"segments": [{"id": 0, "easy": [4, 6], "medium_add": [1, 9], "hard_add": [2, 7]}]}
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw, [seg0, seg1])
    assert 0 in valid and 1 in errors

    raw_bad_idx = json.dumps(
        {"segments": [{"id": 1, "easy": [99, 100], "medium_add": [101], "hard_add": [0]}]}
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw_bad_idx, [seg1])
    assert valid == {} and "Too many invalid indices" in errors[1]

    raw_empty_easy = json.dumps(
        {"segments": [{"id": 1, "easy": [], "medium_add": [0], "hard_add": [2]}]}
    )
    valid, errors = bdb.parse_and_validate_batch_response(raw_empty_easy, [seg1])
    assert valid == {} and "EASY tier ended up empty" in errors[1]

    valid, errors = bdb.parse_and_validate_batch_response("not json at all", [seg0])
    assert valid == {} and 0 in errors


def test_call_llm_retries_errors_empty_content_and_fails_fast_on_4xx():
    sleeps: list[float] = []
    responses = [
        requests.ConnectionError("boom"),
        _make_response(429, {"error": {"message": "rate limited"}}, headers={"Retry-After": "1"}),
        _make_response(502, text="Bad gateway"),
        _make_response(200, text="<html>oops</html>"),  # non-JSON 200
        _make_response(200, {"choices": []}),  # empty choices
        _make_response(200, {"choices": [{"message": {"content": None}}]}),  # null content
        _make_response(200, {"choices": [{"message": {"content": '{"segments": []}'}}]}),
    ]
    post_fn = MagicMock(side_effect=responses)
    content = bdb.call_llm_chat_completion(
        [{"role": "user", "content": "hi"}],
        base_url="http://example.local:8080",
        api_key="test-key",
        max_retries=6,
        sleep_fn=sleeps.append,
        post_fn=post_fn,
    )
    assert content == '{"segments": []}'
    assert post_fn.call_count == 7
    sent_body = post_fn.call_args.kwargs["json"]
    assert sent_body["max_tokens"] == bdb.DEFAULT_MAX_TOKENS

    # 400/401/403/404 fail fast without retry
    for code in (400, 401, 403, 404):
        post_4xx = MagicMock(return_value=_make_response(code, {"error": {"message": "bad"}}))
        with pytest.raises(bdb.FatalLlmError):
            bdb.call_llm_chat_completion(
                [{"role": "user", "content": "hi"}],
                base_url="http://example.local:8080",
                api_key="bad-key",
                sleep_fn=lambda _: None,
                post_fn=post_4xx,
            )
        assert post_4xx.call_count == 1

    # Retry-After exceeding MAX_RETRY_AFTER_SECONDS raises immediately
    post_ra = MagicMock(
        return_value=_make_response(
            429,
            {"error": {"message": "daily quota"}},
            headers={"Retry-After": str(bdb.MAX_RETRY_AFTER_SECONDS + 10)},
        )
    )
    with pytest.raises(RateLimitExhaustedError):
        bdb.call_llm_chat_completion(
            [{"role": "user", "content": "hi"}],
            base_url="http://example.local:8080",
            api_key="test-key",
            sleep_fn=lambda _: None,
            post_fn=post_ra,
        )
    assert post_ra.call_count == 1


def test_validation_retry_reindexes_to_zero_and_flushes_progress():
    segs = [
        _make_seg(0, "Students discuss complex ideas every morning.", seg_id="uuid-0"),
        _make_seg(1, "Coffee tastes amazing.", seg_id="uuid-1"),
    ]
    flushed: list[list[str]] = []
    prompts_seen: list[str] = []

    def fake_llm(messages: list[dict[str, str]]) -> str:
        prompts_seen.append(messages[1]["content"])
        if len(prompts_seen) == 1:
            return json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [0], "hard_add": [4]}]})
        # Retry re-indexes remaining uuid-1 to [id=0]
        assert "[id=0]" in messages[1]["content"]
        assert "Coffee tastes amazing." in messages[1]["content"]
        assert "[id=1]" not in messages[1]["content"]
        return json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [], "hard_add": [0]}]})

    valid, errors = bdb.generate_blanks_for_batch(
        segs,
        fake_llm,
        on_attempt_valid=lambda batch: flushed.append(list(batch.keys())),
    )
    assert errors == {}
    assert set(valid.keys()) == {"uuid-0", "uuid-1"}
    assert flushed == [["uuid-0"], ["uuid-1"]]


def test_run_backfill_preserves_attempt0_on_retry_failure_and_evicts_cache():
    rows = [
        ("seg-music", "lesson-1", 0, "[Music]", "Lesson One", "BBC"),
        ("seg-good", "lesson-1", 1, "Students discuss complex ideas every morning.", "Lesson One", "BBC"),
        ("seg-bad", "lesson-1", 2, "My colleague actually brought fifteen fresh notebooks to the office.", "Lesson One", "BBC"),
    ]
    conn, cur = _make_mock_conn(rows)
    evicted: list[str] = []

    def fail_on_retry(messages: list[dict[str, str]]) -> str:
        if "Correction required" in messages[1]["content"]:
            raise RuntimeError("timeout on retry")
        return json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [0], "hard_add": [4]}]})

    summary = bdb.run_backfill(
        conn,
        fail_on_retry,
        batch_size=10,
        delay_ms=0,
        dry_run=False,
        evict_cache_fn=lambda ids: (evicted.extend(ids) or len(ids)),
    )
    assert summary["updated"] == 2  # seg-music + seg-good committed before retry crashed
    assert summary["failed"] == 1  # only seg-bad counted as failed
    assert summary["cache_evicted"] == 1
    assert evicted == ["lesson-1"]
    assert cur.executemany.call_count == 2
    assert conn.commit.call_count == 2


def test_run_backfill_dry_run_and_error_paths():
    rows = [
        ("seg-1", "lesson-1", 0, "Students discuss complex ideas every morning.", "Lesson One", "BBC"),
        ("seg-2", "lesson-2", 0, "Coffee tastes amazing.", "Lesson Two", "BBC"),
    ]

    # Empty pending set
    conn_empty, _ = _make_mock_conn([])
    s_empty = bdb.run_backfill(conn_empty, lambda _: "", dry_run=False)
    assert s_empty["segments"] == 0 and s_empty["updated"] == 0

    # Dry-run: updated stays 0, would_update increments, no DB write or cache eviction
    conn_dry, cur_dry = _make_mock_conn(rows[:1])
    evict_mock = MagicMock(return_value=1)
    s_dry = bdb.run_backfill(
        conn_dry,
        lambda _: json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [0], "hard_add": [4]}]}),
        delay_ms=0,
        dry_run=True,
        evict_cache_fn=evict_mock,
    )
    assert s_dry["updated"] == 0 and s_dry["would_update"] == 1
    assert cur_dry.executemany.call_count == 0
    assert evict_mock.call_count == 0

    # RuntimeError on lesson-1 continues to lesson-2; delay_ms called between lessons
    sleeps: list[float] = []
    calls = {"n": 0}

    def flakey_llm(_):
        calls["n"] += 1
        if calls["n"] == 1:
            raise RuntimeError("transient error")
        return json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [], "hard_add": [0]}]})

    conn_cont, _ = _make_mock_conn(rows)
    s_cont = bdb.run_backfill(
        conn_cont, flakey_llm, batch_size=1, delay_ms=50, sleep_fn=sleeps.append
    )
    assert s_cont["failed"] == 1 and s_cont["updated"] == 1

    # RateLimitExhaustedError pauses cleanly
    conn_rl, _ = _make_mock_conn(rows)
    s_rl = bdb.run_backfill(
        conn_rl,
        MagicMock(side_effect=RateLimitExhaustedError("429")),
        batch_size=1,
        delay_ms=0,
    )
    assert s_rl["rate_limited"] == 1 and s_rl["updated"] == 0

    # KeyboardInterrupt during sleep_fn is caught cleanly and evicts dirty lesson
    evicted_int: list[str] = []
    conn_int, _ = _make_mock_conn(rows)
    s_int = bdb.run_backfill(
        conn_int,
        lambda _: json.dumps({"segments": [{"id": 0, "easy": [2], "medium_add": [0], "hard_add": [4]}]}),
        batch_size=1,
        delay_ms=100,
        evict_cache_fn=lambda ids: (evicted_int.extend(ids) or len(ids)),
        sleep_fn=MagicMock(side_effect=KeyboardInterrupt()),
    )
    assert s_int["interrupted"] == 1
    assert s_int["updated"] == 1
    assert evicted_int == ["lesson-1"]

    # FatalLlmError propagates
    conn_fatal, _ = _make_mock_conn(rows[:1])
    with pytest.raises(bdb.FatalLlmError):
        bdb.run_backfill(conn_fatal, MagicMock(side_effect=bdb.FatalLlmError("401")))


def test_fetch_target_segments_sql_filters():
    conn, cur = _make_mock_conn([])

    bdb.fetch_target_segments(conn, include_all=False, force=False, lesson_id=None, limit=None)
    sql_default, params_default = cur.execute.call_args[0]
    assert "l.status = 'DONE'" in sql_default
    assert "l.visibility_status = 'PUBLISHED'" in sql_default
    assert "blanks_json IS NULL" in sql_default
    assert params_default == (2,)

    bdb.fetch_target_segments(conn, include_all=False, force=False, lesson_id=None, limit=5)
    sql_lim, params_lim = cur.execute.call_args[0]
    assert "WITH target_lessons AS" in sql_lim
    assert params_lim == (2, 5, 2)

    assert bdb.fetch_target_segments(conn, limit=0) == []

    bdb.fetch_target_segments(conn, include_all=True, force=True, lesson_id=None, limit=5)
    sql_force, params_force = cur.execute.call_args[0]
    assert "visibility_status" not in sql_force
    assert "l.status" not in sql_force
    assert "blanks_json IS NULL" not in sql_force
    assert params_force == (5,)

    bdb.fetch_target_segments(conn, include_all=False, force=False, lesson_id="lesson-uuid-1", limit=None)
    sql_lesson, params_lesson = cur.execute.call_args[0]
    assert "visibility_status" not in sql_lesson
    assert "l.status" not in sql_lesson
    assert "l.id = %s::uuid" in sql_lesson
    assert params_lesson == ("lesson-uuid-1", 2)


def test_main_cli_uuid_validation_and_exit_codes(monkeypatch):
    monkeypatch.setenv("LLM_BASE_URL", "http://llm.local:8080")
    monkeypatch.setenv("LLM_API_KEY", "test-key")

    with pytest.raises(SystemExit) as exc:
        bdb.main(["--lesson-id", "not-a-uuid"])
    assert exc.value.code == 2

    def _run_main_with_summary(summary: dict, extra_args: list[str] = ()) -> int:
        fake_conn = MagicMock()
        with (
            patch.object(bdb, "load_env_files"),
            patch.object(bdb, "connect_db", return_value=fake_conn),
            patch.object(bdb, "run_backfill", return_value=summary),
        ):
            return bdb.main(list(extra_args))

    base = {
        "lessons": 1, "segments": 1, "suitable": 1, "unsuitable": 0,
        "updated": 1, "would_update": 0, "skipped": 0, "failed": 0,
        "cache_evicted": 0, "rate_limited": 0, "interrupted": 0, "elapsed_seconds": 0.1,
    }
    assert _run_main_with_summary(dict(base)) == 0
    assert _run_main_with_summary({**base, "updated": 0, "skipped": 1}) == 1  # 100% validation fail
    assert _run_main_with_summary({**base, "failed": 1}) == 1
    assert _run_main_with_summary({**base, "rate_limited": 1}) == bdb.EXIT_RATE_LIMITED
    assert _run_main_with_summary({**base, "interrupted": 1}) == 130
