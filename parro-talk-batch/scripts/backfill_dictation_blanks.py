#!/usr/bin/env python3
"""Backfill LLM-generated nested (EASY ⊆ MEDIUM ⊆ HARD) dictation blanks into Postgres."""

from __future__ import annotations

import argparse
import json
import math
import os
import re
import socket
import ssl
import sys
import time
import uuid
from collections import defaultdict
from pathlib import Path
from typing import Any, Callable, Sequence
from urllib.parse import unquote, urlparse

import requests

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from backfill_lesson_embeddings import (  # noqa: E402
    DEFAULT_MAX_RETRIES,
    EXIT_RATE_LIMITED,
    MAX_RETRY_AFTER_SECONDS,
    RateLimitExhaustedError,
    _clean_text,
    _parse_retry_after,
    connect_db,
)

BATCH_DIR = SCRIPT_DIR.parent
ROOT_DIR = Path(os.getenv("REPO_ROOT", BATCH_DIR.parent))

SCHEMA_VERSION = 2
MIN_VISIBLE_WORD_RATIO = 0.40
DEFAULT_MODEL = "deepseek-v4.1-flash-free"
DEFAULT_BATCH_SIZE = 6
DEFAULT_DELAY_MS = 200
DEFAULT_TIMEOUT = 240
DEFAULT_MAX_TOKENS = 4096
DEFAULT_MAX_VALIDATION_RETRIES = 2
LESSON_DETAIL_CACHE_PREFIX = "lessonDetailCache_v2::"

MODES = ("EASY", "MEDIUM", "HARD")

# Exact parity with Java DictationTokenizationService.WORD_PATTERN and TS WORD_TOKEN_REGEX.
WORD_PATTERN = re.compile(r"([a-zA-Z0-9]+(?:[-'\u2019][a-zA-Z0-9]+)*)")
BRACKET_ONLY_PATTERN = re.compile(r"^\[[^\]]+\]$")
PAREN_ONLY_PATTERN = re.compile(r"^\([^)]+\)$")
THINK_BLOCK_PATTERN = re.compile(r"<think>.*?</think>", re.DOTALL | re.IGNORECASE)
UNCLOSED_THINK_PATTERN = re.compile(r"<think>.*$", re.DOTALL | re.IGNORECASE)
CODE_FENCE_PATTERN = re.compile(r"```(?:json)?\s*\n?(.*?)\n?\s*```", re.DOTALL | re.IGNORECASE)

# Exact parity with Java EnglishLexiconProfiles.INTERJECTION_SINGLE_WORDS.
INTERJECTION_SINGLE_WORDS = frozenset(
    {
        "uh",
        "um",
        "er",
        "ah",
        "oh",
        "hmm",
        "hm",
        "yeah",
        "yes",
        "no",
        "ok",
        "okay",
        "hey",
        "hi",
        "bye",
        "wow",
        "music",
        "applause",
        "laughter",
    }
)


class FatalLlmError(RuntimeError):
    """Raised on non-retryable API/config errors (e.g. HTTP 400/401/403/404) to fail fast."""


def load_env_files(
    env_file: str | None = None,
    default_env_paths: Sequence[Path | str] | None = None,
) -> None:
    """Load repo .env files and optional --env-file without overriding existing shell vars."""
    from dotenv import load_dotenv

    paths = (
        list(default_env_paths)
        if default_env_paths is not None
        else [
            SCRIPT_DIR / ".env",
            BATCH_DIR / ".env",
            ROOT_DIR / "parro-talk-audio-service" / ".env",
            ROOT_DIR / ".env",
        ]
    )
    for path in paths:
        path_obj = Path(path)
        if path_obj.is_file():
            load_dotenv(path_obj, override=False)

    if env_file:
        env_path = Path(env_file)
        if not env_path.is_file():
            raise FileNotFoundError(f"Env file not found: {env_file}")
        load_dotenv(env_path, override=False)


def _encode_resp_command(*args: str) -> bytes:
    parts = [f"*{len(args)}\r\n".encode("utf-8")]
    for arg in args:
        raw = arg.encode("utf-8")
        parts.append(f"${len(raw)}\r\n".encode("utf-8"))
        parts.append(raw + b"\r\n")
    return b"".join(parts)


def _read_resp_reply(rfile) -> Any:
    line = rfile.readline()
    if not line:
        raise ConnectionError("Unexpected EOF from Redis server")
    prefix = line[:1]
    body = line[1:].rstrip(b"\r\n")
    if prefix == b"+":
        return body.decode("utf-8", errors="replace")
    if prefix == b"-":
        raise RuntimeError(f"Redis error: {body.decode('utf-8', errors='replace')}")
    if prefix == b":":
        return int(body)
    if prefix == b"$":
        length = int(body)
        if length < 0:
            return None
        data = rfile.read(length + 2)
        return data[:length].decode("utf-8", errors="replace")
    if prefix == b"*":
        count = int(body)
        if count < 0:
            return None
        return [_read_resp_reply(rfile) for _ in range(count)]
    raise RuntimeError(f"Unexpected Redis RESP reply prefix: {prefix!r}")


def evict_lesson_cache_keys(
    redis_url: str,
    lesson_ids: Sequence[str],
    *,
    timeout: float = 5.0,
) -> int:
    """Evict lessonDetailCache_v2::<lessonId> entries from Redis via minimal RESP client."""
    unique_ids: list[str] = []
    seen: set[str] = set()
    for lid in lesson_ids:
        clean_id = str(lid).strip()
        if clean_id and clean_id not in seen:
            seen.add(clean_id)
            unique_ids.append(clean_id)
    if not unique_ids:
        return 0

    parsed = urlparse(redis_url.strip())
    if parsed.scheme not in ("redis", "rediss"):
        raise ValueError(f"Unsupported REDIS_URL scheme: {parsed.scheme or 'unknown'}")
    host = parsed.hostname
    if not host:
        raise ValueError("REDIS_URL is missing hostname")
    port = parsed.port or 6379
    username = unquote(parsed.username) if parsed.username is not None else None
    password = unquote(parsed.password) if parsed.password is not None else None

    db_index = 0
    raw_path = parsed.path.lstrip("/")
    if raw_path:
        if not raw_path.isdigit():
            raise ValueError(f"Invalid Redis database index in REDIS_URL: {parsed.path!r}")
        db_index = int(raw_path)

    raw_sock = socket.create_connection((host, port), timeout=timeout)
    sock: socket.socket = raw_sock
    try:
        if parsed.scheme == "rediss":
            ctx = ssl.create_default_context()
            sock = ctx.wrap_socket(raw_sock, server_hostname=host)
        sock.settimeout(timeout)
        with sock.makefile("rb") as rfile:
            if password is not None:
                auth_cmd = ("AUTH", username, password) if username else ("AUTH", password)
                sock.sendall(_encode_resp_command(*auth_cmd))
                _read_resp_reply(rfile)
            if db_index > 0:
                sock.sendall(_encode_resp_command("SELECT", str(db_index)))
                _read_resp_reply(rfile)
            keys = [f"{LESSON_DETAIL_CACHE_PREFIX}{lid}" for lid in unique_ids]
            sock.sendall(_encode_resp_command("DEL", *keys))
            deleted = _read_resp_reply(rfile)
            return int(deleted) if isinstance(deleted, int) else 0
    finally:
        sock.close()


def normalize_token_text(text: str | None) -> str:
    """Normalize curly apostrophes to ASCII and lowercase (parity with Java/TS tokenizer)."""
    if not text:
        return ""
    return text.replace("\u2019", "'").replace("\u2018", "'").lower()


def extract_word_tokens(text: str | None) -> list[dict[str, Any]]:
    """Extract ordered word tokens with stable zero-based wordIndex."""
    if not text:
        return []
    tokens: list[dict[str, Any]] = []
    for word_index, match in enumerate(WORD_PATTERN.finditer(text)):
        word = match.group(1)
        tokens.append(
            {
                "wordIndex": word_index,
                "text": word,
                "normalized": normalize_token_text(word),
            }
        )
    return tokens


def is_suitable_segment(raw_text: str | None, words: Sequence[dict[str, Any]]) -> bool:
    """Determine whether a segment is suitable for fill-in-the-blank dictation."""
    if not raw_text or not raw_text.strip() or len(words) <= 1:
        return False
    trimmed = raw_text.strip()
    if BRACKET_ONLY_PATTERN.match(trimmed) or PAREN_ONLY_PATTERN.match(trimmed):
        return False
    if len(words) == 2 and all(w["normalized"] in INTERJECTION_SINGLE_WORDS for w in words):
        return False
    return True


def empty_payload(word_count: int) -> dict[str, Any]:
    """Return a strict SegmentBlanksPayload dict for unsuitable segments."""
    return {
        "v": SCHEMA_VERSION,
        "wordCount": word_count,
        "suitable": False,
        "levels": {
            "EASY": [],
            "MEDIUM": [],
            "HARD": [],
        },
    }


def max_blanks_by_visibility(word_count: int) -> int:
    """Return maximum allowed blank count keeping at least 40% visible (for N >= 5)."""
    if word_count <= 1:
        return 0
    if word_count < 5:
        return max(1, word_count - 1)
    return max(1, math.floor(word_count * (1.0 - MIN_VISIBLE_WORD_RATIO)))


def resolve_blank_range(word_count: int, mode: str) -> tuple[int, int]:
    """Resolve (min, max) blank count for a segment (parity with DictationBlankConfig.java)."""
    if word_count <= 1 or mode not in MODES:
        return (0, 0)

    if word_count < 5:
        max_vis = max(1, word_count - 1)
        if mode in ("EASY", "MEDIUM"):
            return (1, min(1, max_vis))
        return (1, min(word_count - 1, 2))

    if word_count <= 7:
        ranges = {"EASY": (1, 1), "MEDIUM": (2, 2), "HARD": (3, 4)}
    elif word_count <= 12:
        ranges = {"EASY": (1, 2), "MEDIUM": (3, 4), "HARD": (5, 7)}
    elif word_count <= 18:
        ranges = {"EASY": (2, 3), "MEDIUM": (4, 6), "HARD": (7, 10)}
    else:
        ranges = {"EASY": (3, 4), "MEDIUM": (6, 8), "HARD": (9, 12)}

    raw_min, raw_max = ranges[mode]
    clamped_max = min(raw_max, max_blanks_by_visibility(word_count))
    clamped_min = min(raw_min, clamped_max)
    return (clamped_min, clamped_max)


def max_consecutive_blanks(mode: str) -> int:
    """Primary max consecutive blank count for a mode."""
    if mode in ("EASY", "MEDIUM"):
        return 1
    if mode == "HARD":
        return 2
    return 0


def fallback_max_consecutive_blanks(mode: str) -> int:
    """Relaxed max consecutive blank count when primary cannot meet minimum target."""
    if mode == "EASY":
        return 1
    if mode in ("MEDIUM", "HARD"):
        return 2
    return 0


def normalize_chat_completions_url(base_url: str) -> str:
    """Normalize an OpenAI-compatible base URL to its /v1/chat/completions endpoint."""
    url = base_url.strip().rstrip("/")
    if not url:
        raise ValueError("LLM_BASE_URL must not be empty")
    if url.endswith("/chat/completions"):
        return url
    if url.endswith("/v1"):
        return f"{url}/chat/completions"
    return f"{url}/v1/chat/completions"


def _strip_reasoning_and_fences(text: str) -> str:
    cleaned = THINK_BLOCK_PATTERN.sub("", text)
    cleaned = UNCLOSED_THINK_PATTERN.sub("", cleaned).strip()
    fence_match = CODE_FENCE_PATTERN.search(cleaned)
    if fence_match:
        return fence_match.group(1).strip()
    return cleaned


def _parse_json_candidate(text: str) -> dict[str, Any]:
    try:
        parsed = json.loads(text)
    except ValueError:
        start = text.find("{")
        end = text.rfind("}")
        if start == -1 or end <= start:
            raise ValueError(f"LLM returned non-JSON content: {text[:200]}")
        try:
            parsed = json.loads(text[start : end + 1])
        except ValueError as exc:
            raise ValueError(f"Failed to parse extracted JSON: {exc}") from exc
    if not isinstance(parsed, dict):
        raise ValueError(f"Expected top-level JSON object, got {type(parsed).__name__}")
    return parsed


def _extract_json_object(raw_content: str) -> dict[str, Any]:
    no_think = UNCLOSED_THINK_PATTERN.sub("", THINK_BLOCK_PATTERN.sub("", raw_content)).strip()
    if not no_think:
        raise ValueError("LLM returned empty content")
    fence_match = CODE_FENCE_PATTERN.search(no_think)
    if fence_match:
        fenced = fence_match.group(1).strip()
        if fenced:
            try:
                return _parse_json_candidate(fenced)
            except ValueError:
                pass
    return _parse_json_candidate(no_think)


def _exceeds_consecutive_limit(selected: set[int], candidate_idx: int, max_consecutive: int) -> bool:
    left = 0
    cursor = candidate_idx - 1
    while cursor in selected:
        left += 1
        cursor -= 1
    right = 0
    cursor = candidate_idx + 1
    while cursor in selected:
        right += 1
        cursor += 1
    return (left + 1 + right) > max_consecutive


def _filter_valid_indices(raw_list: Any, word_count: int) -> tuple[list[int], int, int]:
    """Return (deduped_valid_indices, total_raw_count, invalid_count)."""
    if not isinstance(raw_list, list):
        raise ValueError(f"Expected list of indices, got {type(raw_list).__name__}")
    valid: list[int] = []
    seen: set[int] = set()
    invalid = 0
    for item in raw_list:
        if isinstance(item, bool) or not isinstance(item, int):
            invalid += 1
            continue
        if item < 0 or item >= word_count:
            invalid += 1
            continue
        if item not in seen:
            seen.add(item)
            valid.append(item)
    return valid, len(raw_list), invalid


def _select_into_tier(
    selected: set[int],
    candidates: Sequence[int],
    target_cap: int,
    max_consecutive: int,
) -> None:
    """Append candidates into selected without exceeding target_cap or consecutive limit."""
    for idx in candidates:
        if len(selected) >= target_cap:
            break
        if idx in selected:
            continue
        if _exceeds_consecutive_limit(selected, idx, max_consecutive):
            continue
        selected.add(idx)


def build_prompt_messages(
    batch_segments: Sequence[dict[str, Any]],
    *,
    lesson_title: str | None = None,
    lesson_program: str | None = None,
    feedback_note: str | None = None,
) -> list[dict[str, str]]:
    """Build system and user messages for nested dictation blank selection."""
    system_prompt = (
        "You are an expert English listening and dictation pedagogue designing fill-in-the-blank exercises.\n"
        "For each numbered segment, choose word indices to blank across three NESTED difficulty tiers:\n"
        "- easy: Core, semantically salient, clearly audible content words (key nouns, main verbs, "
        "meaningful adjectives/adverbs, important numbers or negators). Avoid rare proper nouns, pure "
        "function words (articles, prepositions, pronouns, auxiliaries), discourse fillers, and avoid "
        "index 0 when the sentence has 5 or more words unless clearly best. Max 1 consecutive blank "
        "(no adjacent blanks).\n"
        "- medium_add: Additional high-value listening targets NOT already in easy (secondary content "
        "words, phrasal verb heads/particles, collocations, meaningful tense verbs, contractions/numbers). "
        "Prefer non-adjacent blanks (max 1 consecutive; at most 2 only if needed to meet the count range).\n"
        "- hard_add: Listening-perception challenge words NOT in easy or medium_add (weak forms, "
        "contractions, consonant-vowel linking words, -ed/-s endings, subtle prepositions/articles/"
        "auxiliaries, harder vocabulary). Max 2 consecutive blanks; always leave at least 40% of words visible.\n\n"
        "Rules:\n"
        "1. Every index MUST come from the segment's indexed tokens (0:word0 1:word1 ...).\n"
        "2. Tiers are strictly incremental: medium_add must NOT repeat easy; hard_add must NOT repeat "
        "easy or medium_add.\n"
        "3. Always include all three keys (easy, medium_add, hard_add) for every segment.\n"
        "4. Order indices inside each list by pedagogical priority (most important first).\n"
        "5. Respect the requested count ranges for each segment carefully.\n"
        "6. Return ONLY valid JSON with no markdown fences, no commentary, and no thinking tags:\n"
        '{"segments": [{"id": 0, "easy": [2, 7], "medium_add": [4], "hard_add": [1, 6]}]}'
    )

    meta_lines: list[str] = []
    clean_title = _clean_text(lesson_title)
    if clean_title:
        meta_lines.append(f"Lesson Title: {clean_title}")
    clean_program = _clean_text(lesson_program)
    if clean_program:
        meta_lines.append(f"Program: {clean_program}")

    segment_lines: list[str] = []
    for seg in batch_segments:
        local_id = seg["local_id"]
        words = seg["words"]
        word_count = len(words)
        e_min, e_max = resolve_blank_range(word_count, "EASY")
        m_min, m_max = resolve_blank_range(word_count, "MEDIUM")
        h_min, h_max = resolve_blank_range(word_count, "HARD")
        add_m_min = max(0, m_min - e_max)
        add_m_max = max(0, m_max - e_min)
        add_h_min = max(0, h_min - m_max)
        add_h_max = max(0, h_max - m_min)

        raw_text = _clean_text(seg.get("text"))
        indexed_tokens = " ".join(f"{w['wordIndex']}:{w['text']}" for w in words)
        if m_max == e_max:
            med_spec = f"medium_add=0 (total {m_min}..{m_max})"
        else:
            med_spec = f"medium_add={add_m_min}..{add_m_max} (easy+medium_add total {m_min}..{m_max})"

        lines = [
            f"[id={local_id}] words={word_count} | "
            f"targets: easy={e_min}..{e_max}, {med_spec}, "
            f"hard_add={add_h_min}..{add_h_max} (grand total {h_min}..{h_max})"
        ]
        if raw_text:
            lines.append(f"Text: {raw_text}")
        lines.append(f"Tokens: {indexed_tokens}")
        segment_lines.append("\n".join(lines))

    parts: list[str] = []
    if meta_lines:
        parts.append("\n".join(meta_lines))
    parts.append("Segments to annotate:\n\n" + "\n\n".join(segment_lines))
    if feedback_note:
        parts.append(f"Correction required from previous attempt:\n{feedback_note}")

    return [
        {"role": "system", "content": system_prompt},
        {"role": "user", "content": "\n\n".join(parts)},
    ]


def validate_segment_entry(
    entry: dict[str, Any],
    words: Sequence[dict[str, Any]],
) -> dict[str, Any]:
    """Validate and lightly repair one LLM segment entry into a strict SegmentBlanksPayload."""
    word_count = len(words)
    e_min, e_max = resolve_blank_range(word_count, "EASY")
    m_min, m_max = resolve_blank_range(word_count, "MEDIUM")
    h_min, h_max = resolve_blank_range(word_count, "HARD")
    vis_cap = max_blanks_by_visibility(word_count)

    if "easy" not in entry:
        raise ValueError("Missing 'easy' field")
    if "medium_add" not in entry and "medium" not in entry:
        raise ValueError("Missing 'medium_add' (or 'medium') field")
    if "hard_add" not in entry and "hard" not in entry:
        raise ValueError("Missing 'hard_add' (or 'hard') field")

    med_is_incremental = "medium_add" in entry
    hard_is_incremental = "hard_add" in entry

    raw_easy = entry["easy"]
    raw_med = entry["medium_add"] if med_is_incremental else entry["medium"]
    raw_hard = entry["hard_add"] if hard_is_incremental else entry["hard"]

    easy_cands, easy_total, easy_invalid = _filter_valid_indices(raw_easy, word_count)
    med_cands, med_total, med_invalid = _filter_valid_indices(raw_med, word_count)
    hard_cands, hard_total, hard_invalid = _filter_valid_indices(raw_hard, word_count)

    total_raw = easy_total + med_total + hard_total
    total_invalid = easy_invalid + med_invalid + hard_invalid
    if total_raw > 0 and (total_invalid / total_raw) > 0.5:
        raise ValueError(
            f"Too many invalid indices returned ({total_invalid}/{total_raw} out-of-range or non-int)"
        )

    easy_cand_set = set(easy_cands)
    if not med_is_incremental:
        med_cands = [i for i in med_cands if i not in easy_cand_set]
    if not hard_is_incremental:
        used_set = easy_cand_set | set(med_cands)
        hard_cands = [i for i in hard_cands if i not in used_set]

    # 1. EASY (nested base tier)
    easy: set[int] = set()
    _select_into_tier(easy, easy_cands, min(e_max, vis_cap), max_consecutive_blanks("EASY"))
    if not easy:
        raise ValueError("EASY tier ended up empty after validation")

    # 2. MEDIUM (strictly contains EASY; never drops an EASY index)
    medium: set[int] = set(easy)
    med_cap = min(m_max, vis_cap)
    _select_into_tier(medium, med_cands, med_cap, max_consecutive_blanks("MEDIUM"))
    if len(medium) < m_min:
        _select_into_tier(medium, med_cands, med_cap, fallback_max_consecutive_blanks("MEDIUM"))

    # 3. HARD (strictly contains MEDIUM; never drops a MEDIUM index)
    hard: set[int] = set(medium)
    hard_cap = min(h_max, vis_cap)
    _select_into_tier(hard, hard_cands, hard_cap, max_consecutive_blanks("HARD"))

    # Strict under-fill and non-collapsing tier progression checks
    min_easy = max(1, e_min)
    if len(easy) < min_easy:
        raise ValueError(f"EASY under-filled: got {len(easy)}, expected >= {min_easy}")
    if len(medium) < m_min:
        raise ValueError(f"MEDIUM under-filled: got {len(medium)}, expected >= {m_min}")
    if (m_min > e_max or len(easy) < m_min) and len(medium) <= len(easy):
        raise ValueError(
            f"MEDIUM did not grow beyond EASY: easy={len(easy)}, medium={len(medium)}"
        )

    min_hard = max(h_min - 1, 1)
    if h_min > m_min and len(medium) < hard_cap:
        min_hard = max(min_hard, len(medium) + 1)
    if len(hard) < len(medium) or len(hard) < min_hard:
        raise ValueError(
            f"HARD under-filled or collapsed: medium={len(medium)}, hard={len(hard)}, "
            f"expected >= {max(len(medium), min_hard)}"
        )

    # Strict SegmentBlanksPayload schema: NO extra keys (Jackson FAIL_ON_UNKNOWN_PROPERTIES=true).
    return {
        "v": SCHEMA_VERSION,
        "wordCount": word_count,
        "suitable": True,
        "levels": {
            "EASY": [{"wordIndex": idx} for idx in sorted(easy)],
            "MEDIUM": [{"wordIndex": idx} for idx in sorted(medium)],
            "HARD": [{"wordIndex": idx} for idx in sorted(hard)],
        },
    }


def parse_and_validate_batch_response(
    raw_content: str,
    batch_segments: Sequence[dict[str, Any]],
) -> tuple[dict[int, dict[str, Any]], dict[int, str]]:
    """Parse LLM batch JSON and validate each segment independently.

    Returns (valid_payloads_by_local_id, errors_by_local_id).
    """
    expected_by_id = {seg["local_id"]: seg for seg in batch_segments}
    try:
        parsed = _extract_json_object(raw_content)
    except ValueError as exc:
        return {}, {local_id: str(exc) for local_id in expected_by_id}

    raw_segments = parsed.get("segments")
    if not isinstance(raw_segments, list):
        msg = "Missing or non-list 'segments' key in JSON response"
        return {}, {local_id: msg for local_id in expected_by_id}

    entries_by_id: dict[int, dict[str, Any]] = {}
    for entry in raw_segments:
        if not isinstance(entry, dict):
            continue
        entry_id = entry.get("id")
        if isinstance(entry_id, bool) or not isinstance(entry_id, int):
            continue
        if entry_id in expected_by_id and entry_id not in entries_by_id:
            entries_by_id[entry_id] = entry

    valid_payloads: dict[int, dict[str, Any]] = {}
    errors: dict[int, str] = {}
    for local_id, seg in expected_by_id.items():
        entry = entries_by_id.get(local_id)
        if entry is None:
            errors[local_id] = f"Missing segment id={local_id} in LLM response"
            continue
        try:
            valid_payloads[local_id] = validate_segment_entry(entry, seg["words"])
        except ValueError as exc:
            errors[local_id] = str(exc)

    return valid_payloads, errors


def _summarize_openai_error(resp: Any, payload: dict[str, Any] | None) -> str:
    if isinstance(payload, dict):
        err = payload.get("error")
        if isinstance(err, dict):
            msg = str(err.get("message") or err)
            code = err.get("code") or err.get("type")
            return (f"{code}: {msg}" if code else msg)[:300]
        if err:
            return str(err)[:300]
    text = str(getattr(resp, "text", "") or "").strip()
    return text[:300] or "Unknown LLM API error"


def call_llm_chat_completion(
    messages: list[dict[str, str]],
    *,
    base_url: str,
    api_key: str,
    model: str = DEFAULT_MODEL,
    temperature: float = 0.15,
    max_tokens: int = DEFAULT_MAX_TOKENS,
    timeout: int = DEFAULT_TIMEOUT,
    max_retries: int = DEFAULT_MAX_RETRIES,
    sleep_fn: Callable[[float], None] = time.sleep,
    post_fn: Callable[..., Any] = requests.post,
) -> str:
    """Call an OpenAI-compatible chat completions endpoint with retry and 429 handling."""
    if not base_url or not base_url.strip():
        raise FatalLlmError("Missing LLM_BASE_URL")
    if not api_key or not api_key.strip():
        raise FatalLlmError("Missing LLM_API_KEY")

    url = normalize_chat_completions_url(base_url)
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    body: dict[str, Any] = {
        "model": model,
        "messages": messages,
        "temperature": temperature,
        "max_tokens": max_tokens,
    }

    for attempt in range(max_retries + 1):
        try:
            resp = post_fn(url, headers=headers, json=body, timeout=timeout)
        except requests.RequestException as exc:
            if attempt >= max_retries:
                raise RuntimeError(
                    f"LLM request failed after {max_retries + 1} attempts: {exc}"
                ) from exc
            sleep_fn(float(min(2 ** (attempt + 1), 30)))
            continue

        payload: dict[str, Any] | None
        try:
            parsed = resp.json()
            payload = parsed if isinstance(parsed, dict) else None
        except ValueError:
            payload = None

        if resp.status_code == 429:
            err_summary = _summarize_openai_error(resp, payload)
            retry_after = _parse_retry_after(getattr(resp, "headers", None))
            if retry_after is not None and retry_after > MAX_RETRY_AFTER_SECONDS:
                raise RateLimitExhaustedError(
                    f"LLM rate limit reached (Retry-After={retry_after}s): {err_summary}"
                )
            if attempt >= max_retries:
                raise RateLimitExhaustedError(
                    f"LLM rate limit exhausted after {max_retries + 1} attempts: {err_summary}"
                )
            delay = (
                retry_after
                if (retry_after is not None and retry_after > 0)
                else float(min(2 ** (attempt + 1), 30))
            )
            sleep_fn(delay)
            continue

        if resp.status_code in (500, 502, 503, 504):
            err_summary = _summarize_openai_error(resp, payload)
            if attempt >= max_retries:
                raise RuntimeError(f"LLM API HTTP {resp.status_code}: {err_summary}")
            sleep_fn(float(min(2 ** (attempt + 1), 30)))
            continue

        if resp.status_code >= 400:
            err_summary = _summarize_openai_error(resp, payload)
            raise FatalLlmError(f"LLM API HTTP {resp.status_code}: {err_summary}")

        if not payload:
            if attempt >= max_retries:
                raise RuntimeError("LLM API returned non-JSON success response")
            sleep_fn(float(min(2 ** (attempt + 1), 30)))
            continue

        choices = payload.get("choices")
        if not isinstance(choices, list) or not choices:
            if attempt >= max_retries:
                raise RuntimeError("LLM API response missing 'choices' array")
            sleep_fn(float(min(2 ** (attempt + 1), 30)))
            continue
        first = choices[0]
        message = first.get("message") if isinstance(first, dict) else None
        content = message.get("content") if isinstance(message, dict) else None
        if not isinstance(content, str) or not content.strip():
            if attempt >= max_retries:
                raise RuntimeError("LLM API response missing non-empty string message.content")
            sleep_fn(float(min(2 ** (attempt + 1), 30)))
            continue
        return content

    raise RateLimitExhaustedError("LLM rate limit retries exhausted")


def generate_blanks_for_batch(
    batch_segments: Sequence[dict[str, Any]],
    call_llm_fn: Callable[[list[dict[str, str]]], str],
    *,
    lesson_title: str | None = None,
    lesson_program: str | None = None,
    max_validation_retries: int = DEFAULT_MAX_VALIDATION_RETRIES,
    on_attempt_valid: Callable[[dict[str, dict[str, Any]]], None] | None = None,
) -> tuple[dict[str, dict[str, Any]], dict[str, str]]:
    """Generate validated blank payloads for one batch of suitable segments.

    Re-indexes failed segments to 0..k-1 on retry and optionally flushes newly valid
    segments after each attempt via on_attempt_valid so partial progress is never lost.
    Returns (valid_payloads_by_segment_id, errors_by_segment_id).
    """
    remaining: list[dict[str, Any]] = [
        {
            "id": seg["id"],
            "text": seg["text"],
            "words": seg["words"] if "words" in seg else extract_word_tokens(seg["text"]),
        }
        for seg in batch_segments
    ]

    valid_by_seg_id: dict[str, dict[str, Any]] = {}
    last_errors_by_seg_id: dict[str, str] = {}
    prior_reasons_by_seg_id: dict[str, str] = {}

    for attempt in range(max_validation_retries + 1):
        if not remaining:
            break

        # Re-index remaining segments cleanly to 0..k-1 so retries never use sparse IDs.
        indexed_remaining: list[dict[str, Any]] = []
        id_map: dict[int, str] = {}
        feedback_lines: list[str] = []
        for local_id, seg in enumerate(remaining):
            seg_copy = {
                "local_id": local_id,
                "id": seg["id"],
                "text": seg["text"],
                "words": seg["words"],
            }
            indexed_remaining.append(seg_copy)
            id_map[local_id] = seg["id"]
            if seg["id"] in prior_reasons_by_seg_id:
                feedback_lines.append(f"- id={local_id}: {prior_reasons_by_seg_id[seg['id']]}")

        feedback_note = None
        if feedback_lines:
            feedback_note = (
                "The following segment IDs failed validation. Return ONLY valid JSON for these IDs "
                "and strictly follow the token indices, non-overlapping nested tiers, and count ranges:\n"
                + "\n".join(feedback_lines)
            )

        messages = build_prompt_messages(
            indexed_remaining,
            lesson_title=lesson_title,
            lesson_program=lesson_program,
            feedback_note=feedback_note,
        )
        raw_content = call_llm_fn(messages)
        valid_local, errors_local = parse_and_validate_batch_response(raw_content, indexed_remaining)

        newly_valid: dict[str, dict[str, Any]] = {}
        for local_id, payload in valid_local.items():
            seg_id = id_map[local_id]
            valid_by_seg_id[seg_id] = payload
            newly_valid[seg_id] = payload

        if newly_valid and on_attempt_valid is not None:
            on_attempt_valid(newly_valid)

        if not errors_local:
            last_errors_by_seg_id = {}
            remaining = []
            break

        last_errors_by_seg_id = {
            id_map[local_id]: reason for local_id, reason in errors_local.items()
        }
        prior_reasons_by_seg_id = dict(last_errors_by_seg_id)
        remaining = [seg for seg in remaining if seg["id"] in last_errors_by_seg_id]

    return valid_by_seg_id, last_errors_by_seg_id


def format_masked_sentence(words: Sequence[dict[str, Any]], slot_list: Sequence[dict[str, Any]]) -> str:
    """Render a sentence with blanked word tokens wrapped in [brackets] for dry-run inspection."""
    blank_set = {slot["wordIndex"] for slot in slot_list}
    return " ".join(
        f"[{w['text']}]" if w["wordIndex"] in blank_set else w["text"] for w in words
    )


def fetch_target_segments(
    conn,
    *,
    include_all: bool = False,
    force: bool = False,
    lesson_id: str | None = None,
    limit: int | None = None,
) -> list[dict[str, Any]]:
    """Fetch transcription segments needing LLM blank generation (v < 2 or NULL)."""
    conditions = ["s.is_deleted = false", "l.is_deleted = false"]
    params: list[Any] = []

    if lesson_id:
        conditions.append("l.id = %s::uuid")
        params.append(lesson_id)
    elif not include_all:
        conditions.append("l.status = 'DONE'")
        conditions.append("l.visibility_status = 'PUBLISHED'")

    if not force:
        conditions.append(
            "(s.blanks_json IS NULL OR "
            "(CASE WHEN s.blanks_json->>'v' ~ '^[0-9]+$' "
            "THEN (s.blanks_json->>'v')::int ELSE 0 END) < %s)"
        )
        params.append(SCHEMA_VERSION)

    where_clause = " AND ".join(conditions)

    if limit is not None and limit >= 0:
        if limit == 0:
            return []
        sql = f"""
            WITH target_lessons AS (
                SELECT DISTINCT l.id
                FROM public.transcription_segments s
                JOIN public.lessons l ON l.id = s.lesson_id
                WHERE {where_clause}
                ORDER BY l.id ASC
                LIMIT %s
            )
            SELECT
                s.id::text,
                s.lesson_id::text,
                s.display_order,
                s.text,
                l.title,
                l.program
            FROM public.transcription_segments s
            JOIN public.lessons l ON l.id = s.lesson_id
            JOIN target_lessons tl ON tl.id = l.id
            WHERE {where_clause}
            ORDER BY l.id ASC, s.display_order ASC, s.start_time ASC
        """
        query_params = list(params) + [limit] + list(params)
    else:
        sql = f"""
            SELECT
                s.id::text,
                s.lesson_id::text,
                s.display_order,
                s.text,
                l.title,
                l.program
            FROM public.transcription_segments s
            JOIN public.lessons l ON l.id = s.lesson_id
            WHERE {where_clause}
            ORDER BY l.id ASC, s.display_order ASC, s.start_time ASC
        """
        query_params = list(params)

    with conn.cursor() as cur:
        cur.execute(sql, tuple(query_params))
        return [
            {
                "id": str(seg_id),
                "lesson_id": str(lid),
                "display_order": display_order,
                "text": text or "",
                "title": title,
                "program": program,
            }
            for seg_id, lid, display_order, text, title, program in cur.fetchall()
        ]


def update_segment_blanks_batch(conn, rows: Sequence[tuple[str, dict[str, Any]]]) -> None:
    """Persist a batch of (segment_id, payload) updates and commit immediately."""
    if not rows:
        return
    sql = """
        UPDATE public.transcription_segments
        SET blanks_json = %s::jsonb,
            updated_at = NOW()
        WHERE id = %s::uuid
    """
    params = [(json.dumps(payload, ensure_ascii=False), seg_id) for seg_id, payload in rows]
    with conn.cursor() as cur:
        cur.executemany(sql, params)
    conn.commit()


def run_backfill(
    conn,
    call_llm_fn: Callable[[list[dict[str, str]]], str],
    *,
    batch_size: int = DEFAULT_BATCH_SIZE,
    delay_ms: int = DEFAULT_DELAY_MS,
    force: bool = False,
    dry_run: bool = False,
    include_all: bool = False,
    lesson_id: str | None = None,
    limit: int | None = None,
    max_validation_retries: int = DEFAULT_MAX_VALIDATION_RETRIES,
    evict_cache_fn: Callable[[Sequence[str]], int] | None = None,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> dict[str, Any]:
    """Run resumable LLM blank backfill across pending transcription segments."""
    started_at = time.monotonic()
    segments = fetch_target_segments(
        conn,
        include_all=include_all,
        force=force,
        lesson_id=lesson_id,
        limit=limit,
    )

    by_lesson: dict[str, list[dict[str, Any]]] = defaultdict(list)
    total_suitable = 0
    for seg in segments:
        words = extract_word_tokens(seg["text"])
        suitable = is_suitable_segment(seg["text"], words)
        if suitable:
            total_suitable += 1
        enriched = dict(seg)
        enriched["words"] = words
        enriched["suitable"] = suitable
        by_lesson[seg["lesson_id"]].append(enriched)

    total_lessons = len(by_lesson)
    total_unsuitable = len(segments) - total_suitable

    summary: dict[str, Any] = {
        "lessons": total_lessons,
        "segments": len(segments),
        "suitable": total_suitable,
        "unsuitable": total_unsuitable,
        "updated": 0,
        "would_update": 0,
        "skipped": 0,
        "failed": 0,
        "cache_evicted": 0,
        "rate_limited": 0,
        "interrupted": 0,
        "elapsed_seconds": 0.0,
    }

    if not segments:
        print("No pending segments found to process.")
        summary["elapsed_seconds"] = round(time.monotonic() - started_at, 2)
        return summary

    mode_label = "[DRY RUN] " if dry_run else ""
    print(
        f"{mode_label}Found {len(segments)} pending segment(s) across {total_lessons} lesson(s) "
        f"(suitable={total_suitable}, unsuitable={total_unsuitable})."
    )

    dry_run_samples_printed = 0
    cache_warning_emitted = False
    dirty_lessons_without_evictor: list[str] = []
    stop_early = False

    def _evict_lesson_if_dirty(target_lesson_id: str, is_dirty: bool) -> None:
        nonlocal cache_warning_emitted
        if dry_run or not is_dirty:
            return
        if evict_cache_fn is None:
            dirty_lessons_without_evictor.append(target_lesson_id)
            if not cache_warning_emitted:
                print(
                    f"WARNING: REDIS_URL is not configured; remember to evict "
                    f"'{LESSON_DETAIL_CACHE_PREFIX}<lessonId>' in Redis so learners do not "
                    f"receive stale v=1 blanks for up to 1 hour.",
                    file=sys.stderr,
                )
                cache_warning_emitted = True
            return
        try:
            summary["cache_evicted"] += evict_cache_fn([target_lesson_id])
        except Exception as exc:
            print(
                f"WARNING: Failed to evict Redis cache for lesson {target_lesson_id}: {exc}",
                file=sys.stderr,
            )

    current_lesson_id: str | None = None
    lesson_dirty = False
    try:
        for lesson_idx, (lid, lesson_segs) in enumerate(by_lesson.items(), start=1):
            if stop_early:
                break
            current_lesson_id = lid
            lesson_dirty = False
            lesson_title = lesson_segs[0].get("title")
            lesson_program = lesson_segs[0].get("program")
            suitable_segs = [s for s in lesson_segs if s["suitable"]]
            unsuitable_segs = [s for s in lesson_segs if not s["suitable"]]

            try:
                # 1. Unsuitable segments are handled locally without calling the LLM.
                if unsuitable_segs:
                    unsuitable_rows = [
                        (s["id"], empty_payload(len(s["words"]))) for s in unsuitable_segs
                    ]
                    if dry_run:
                        summary["would_update"] += len(unsuitable_rows)
                    else:
                        update_segment_blanks_batch(conn, unsuitable_rows)
                        summary["updated"] += len(unsuitable_rows)
                        lesson_dirty = True

                # 2. Chunk suitable segments into batches for LLM annotation.
                for start in range(0, len(suitable_segs), batch_size):
                    chunk = suitable_segs[start : start + batch_size]
                    seg_by_id = {s["id"]: s for s in chunk}
                    batch_no = (start // batch_size) + 1
                    total_batches = math.ceil(len(suitable_segs) / batch_size)
                    chunk_committed = 0

                    def _flush_attempt_valid(newly_valid: dict[str, dict[str, Any]]) -> None:
                        nonlocal lesson_dirty, chunk_committed, dry_run_samples_printed
                        rows_to_write = list(newly_valid.items())
                        if dry_run:
                            summary["would_update"] += len(rows_to_write)
                        else:
                            update_segment_blanks_batch(conn, rows_to_write)
                            summary["updated"] += len(rows_to_write)
                            lesson_dirty = True
                        chunk_committed += len(rows_to_write)

                        if dry_run and dry_run_samples_printed < 5:
                            for seg_id, payload in rows_to_write:
                                if dry_run_samples_printed >= 5:
                                    break
                                words = seg_by_id[seg_id]["words"]
                                print(f"[DRY RUN] Sample {seg_id}: {seg_by_id[seg_id]['text']}")
                                for mode in MODES:
                                    print(
                                        f"  {mode:6s}: "
                                        f"{format_masked_sentence(words, payload['levels'][mode])}"
                                    )
                                dry_run_samples_printed += 1

                    try:
                        valid_by_id, errors_by_id = generate_blanks_for_batch(
                            chunk,
                            call_llm_fn,
                            lesson_title=lesson_title,
                            lesson_program=lesson_program,
                            max_validation_retries=max_validation_retries,
                            on_attempt_valid=_flush_attempt_valid,
                        )
                    except RateLimitExhaustedError as exc:
                        if not dry_run:
                            conn.rollback()
                        summary["rate_limited"] = 1
                        print(
                            f"Paused due to LLM rate limit: {exc}\n"
                            f"Progress saved: updated={summary['updated']}, "
                            f"skipped={summary['skipped']}, failed={summary['failed']}. "
                            f"Re-run later to resume.",
                            file=sys.stderr,
                        )
                        stop_early = True
                        break
                    except FatalLlmError:
                        if not dry_run:
                            conn.rollback()
                        raise
                    except RuntimeError as exc:
                        if not dry_run:
                            conn.rollback()
                        remaining_failed = max(0, len(chunk) - chunk_committed)
                        summary["failed"] += remaining_failed
                        print(
                            f"{mode_label}[lesson {lesson_idx}/{total_lessons} {lid}] "
                            f"batch {batch_no}/{total_batches} FAILED "
                            f"({remaining_failed} remaining of {len(chunk)} segments): {exc}",
                            file=sys.stderr,
                        )
                        continue

                    for seg_id, reason in errors_by_id.items():
                        summary["skipped"] += 1
                        print(
                            f"{mode_label}SKIPPED segment {seg_id}: {reason}",
                            file=sys.stderr,
                        )

                    print(
                        f"{mode_label}[lesson {lesson_idx}/{total_lessons}] "
                        f"{_clean_text(lesson_title) or lid} batch {batch_no}/{total_batches}: "
                        f"ok={len(valid_by_id)} skipped={len(errors_by_id)}"
                    )

                    if delay_ms > 0 and (
                        start + batch_size < len(suitable_segs) or lesson_idx < total_lessons
                    ):
                        sleep_fn(delay_ms / 1000.0)
            finally:
                _evict_lesson_if_dirty(lid, lesson_dirty)
                current_lesson_id = None
                lesson_dirty = False
    except KeyboardInterrupt:
        if not dry_run:
            conn.rollback()
            if current_lesson_id and lesson_dirty:
                _evict_lesson_if_dirty(current_lesson_id, True)
        summary["interrupted"] = 1
        print(
            f"\nInterrupted by user. Progress saved: updated={summary['updated']}, "
            f"would_update={summary['would_update']}, skipped={summary['skipped']}, "
            f"failed={summary['failed']}.",
            file=sys.stderr,
        )

    if dirty_lessons_without_evictor:
        print(
            f"WARNING: {len(dirty_lessons_without_evictor)} updated lesson(s) need Redis cache "
            f"eviction ({LESSON_DETAIL_CACHE_PREFIX}<lessonId>).",
            file=sys.stderr,
        )

    summary["elapsed_seconds"] = round(time.monotonic() - started_at, 2)
    return summary


def build_arg_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description=(
            "Backfill LLM-generated nested (EASY ⊆ MEDIUM ⊆ HARD) dictation blanks "
            "(schema v=2) into transcription_segments.blanks_json."
        )
    )
    parser.add_argument(
        "--database-url",
        help="PostgreSQL connection URL (overrides DB_URL/DATABASE_URL env vars).",
    )
    parser.add_argument(
        "--env-file",
        help="Path to extra .env file for DATABASE_URL, LLM_BASE_URL, LLM_API_KEY, LLM_MODEL, REDIS_URL.",
    )
    parser.add_argument(
        "--redis-url",
        default=None,
        help="Redis URL for evicting lessonDetailCache_v2 after commits (overrides REDIS_URL).",
    )
    parser.add_argument(
        "--llm-base-url",
        default=None,
        help="OpenAI-compatible LLM base URL or full /v1/chat/completions URL (overrides LLM_BASE_URL).",
    )
    parser.add_argument(
        "--llm-api-key",
        default=None,
        help="LLM API key (overrides LLM_API_KEY). Prefer LLM_API_KEY env var over CLI flag.",
    )
    parser.add_argument(
        "--llm-model",
        default=None,
        help=f"LLM model name (overrides LLM_MODEL; default: {DEFAULT_MODEL}).",
    )
    parser.add_argument(
        "--lesson-id",
        default=None,
        help="Process only a specific lesson UUID (ignores DONE/PUBLISHED filter).",
    )
    parser.add_argument(
        "--limit",
        type=int,
        default=None,
        help="Maximum number of lessons to process.",
    )
    parser.add_argument(
        "--batch-size",
        type=int,
        default=DEFAULT_BATCH_SIZE,
        help=f"Suitable segments per LLM request (default: {DEFAULT_BATCH_SIZE}).",
    )
    parser.add_argument(
        "--delay-ms",
        type=int,
        default=DEFAULT_DELAY_MS,
        help=f"Delay between LLM requests in ms (default: {DEFAULT_DELAY_MS}).",
    )
    parser.add_argument(
        "--max-retries",
        type=int,
        default=DEFAULT_MAX_RETRIES,
        help=f"Max HTTP/network retries per LLM request (default: {DEFAULT_MAX_RETRIES}).",
    )
    parser.add_argument(
        "--timeout",
        type=int,
        default=DEFAULT_TIMEOUT,
        help=f"HTTP timeout per LLM request in seconds (default: {DEFAULT_TIMEOUT}).",
    )
    parser.add_argument(
        "--max-tokens",
        type=int,
        default=DEFAULT_MAX_TOKENS,
        help=f"Max completion tokens per LLM request (default: {DEFAULT_MAX_TOKENS}).",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="Re-generate blanks even for segments that already have v >= 2.",
    )
    parser.add_argument(
        "--include-all",
        action="store_true",
        help="Include non-done/non-published lessons (default: DONE + PUBLISHED unless --lesson-id is set).",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Call the LLM and preview masked output without writing to Postgres or evicting Redis.",
    )
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    parser = build_arg_parser()
    args = parser.parse_args(argv)

    if args.batch_size <= 0:
        parser.error("--batch-size must be positive")
    if args.delay_ms < 0:
        parser.error("--delay-ms must be non-negative")
    if args.max_retries < 0:
        parser.error("--max-retries must be non-negative")
    if args.timeout <= 0:
        parser.error("--timeout must be positive")
    if args.max_tokens <= 0:
        parser.error("--max-tokens must be positive")
    if args.limit is not None and args.limit < 0:
        parser.error("--limit must be non-negative")
    if args.lesson_id is not None:
        try:
            args.lesson_id = str(uuid.UUID(args.lesson_id.strip()))
        except ValueError:
            parser.error(f"--lesson-id must be a valid UUID: {args.lesson_id}")

    load_env_files(env_file=args.env_file)

    llm_base_url = (args.llm_base_url or os.getenv("LLM_BASE_URL", "")).strip()
    llm_api_key = (args.llm_api_key or os.getenv("LLM_API_KEY", "")).strip()
    llm_model = (args.llm_model or os.getenv("LLM_MODEL", "") or DEFAULT_MODEL).strip()
    redis_url = (args.redis_url if args.redis_url is not None else os.getenv("REDIS_URL", "")).strip()

    if not llm_base_url or not llm_api_key:
        raise ValueError("Missing LLM_BASE_URL or LLM_API_KEY (pass via env or CLI flags)")

    evict_cache_fn = None
    if redis_url and not args.dry_run:
        def _evict(lesson_ids: Sequence[str]) -> int:
            return evict_lesson_cache_keys(redis_url, lesson_ids)

        evict_cache_fn = _evict

    conn = connect_db(database_url=args.database_url)
    try:
        with requests.Session() as session:

            def _call_llm(messages: list[dict[str, str]]) -> str:
                return call_llm_chat_completion(
                    messages,
                    base_url=llm_base_url,
                    api_key=llm_api_key,
                    model=llm_model,
                    max_tokens=args.max_tokens,
                    timeout=args.timeout,
                    max_retries=args.max_retries,
                    post_fn=session.post,
                )

            summary = run_backfill(
                conn,
                _call_llm,
                batch_size=args.batch_size,
                delay_ms=args.delay_ms,
                force=args.force,
                dry_run=args.dry_run,
                include_all=args.include_all,
                lesson_id=args.lesson_id,
                limit=args.limit,
                evict_cache_fn=evict_cache_fn,
            )

        prefix = "[DRY RUN] " if args.dry_run else ""
        print(
            f"{prefix}Final: lessons={summary['lessons']} segments={summary['segments']} "
            f"suitable={summary['suitable']} unsuitable={summary['unsuitable']} "
            f"updated={summary['updated']} would_update={summary['would_update']} "
            f"skipped={summary['skipped']} failed={summary['failed']} "
            f"cache_evicted={summary['cache_evicted']} elapsed={summary['elapsed_seconds']}s"
        )
        if summary["rate_limited"]:
            return EXIT_RATE_LIMITED
        if summary["interrupted"]:
            return 130
        if summary["failed"] > 0:
            return 1
        if summary["skipped"] > 0 and summary["updated"] == 0 and summary["would_update"] == 0:
            return 1
        return 0
    finally:
        conn.close()


if __name__ == "__main__":
    raise SystemExit(main())
