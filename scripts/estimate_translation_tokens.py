#!/usr/bin/env python3
"""Estimate token usage and cost to (re-)translate all lessons in PostgreSQL across multiple LLM models.

Mirrors the exact batching, context window, system prompt, and JSON payload format
of com.parrotalk.backend.service.TranslationService.
"""

from __future__ import annotations

import argparse
import json
import math
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Sequence

import tiktoken

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from backfill_lesson_embeddings import connect_db, load_env_files  # noqa: E402

DEFAULT_BATCH_SIZE = 20
DEFAULT_CONTEXT_WINDOW = 3
DEFAULT_TARGET_LANGUAGE = "vi"
DEFAULT_VI_TO_EN_TOKEN_RATIO = 1.25
DEFAULT_USD_TO_VND = 25_500

# Exact SYSTEM_PROMPT from TranslationService.java
SYSTEM_PROMPT = """You are an expert English translator for a language-learning dictation app.
Input is a JSON object with:
- "lessonTitle": optional title/topic of the lesson
- "targetLanguage": target language name (default Vietnamese)
- "contextBefore": read-only preceding segments (DO NOT translate)
- "segments": array of {"index":<int>,"text":"<source>"} to translate
- "contextAfter": read-only following segments (DO NOT translate)

Rules:
1. Read lessonTitle, contextBefore, segments, and contextAfter together as one continuous passage to understand the topic, speaker roles, pronouns, idioms, and tone.
2. Translate ONLY the items in "segments" into natural, idiomatic, learner-friendly targetLanguage that flows smoothly across consecutive segments.
3. Keep strict 1:1 alignment: each output item must translate its own segment's meaning without moving facts from another segment or leaving any item blank. When one English sentence spans consecutive segments, translate each part naturally so they read cohesively in order.
4. Keep proper names, numbers, times, and places accurate.
5. Output ONLY a JSON array with no markdown, code blocks, comments, or reasoning.
Each item: {"index":<int>,"text":"<translation>"} matching every index in "segments"."""

LANGUAGE_NAMES: dict[str, str] = {
    "vi": "Vietnamese",
    "en": "English",
    "ja": "Japanese",
    "ko": "Korean",
    "zh": "Chinese",
}


@dataclass(frozen=True)
class ModelSpec:
    """Tokenization and pricing specification for a candidate LLM."""

    provider: str
    model: str
    tiktoken_encoding: str
    input_token_multiplier: float
    output_token_multiplier: float
    input_price_per_1m_usd: float
    output_price_per_1m_usd: float
    notes: str = ""


# Reference pricing (USD per 1M tokens) — update as provider pricing changes.
# Multipliers adjust tiktoken counts for non-OpenAI tokenizers (especially Vietnamese UTF-8 output).
DEFAULT_MODELS: list[ModelSpec] = [
    ModelSpec(
        provider="Gemini",
        model="gemini-2.5-flash-lite",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.03,
        output_token_multiplier=1.08,
        input_price_per_1m_usd=0.10,
        output_price_per_1m_usd=0.40,
        notes="Rẻ nhất hệ Gemini",
    ),
    ModelSpec(
        provider="Gemini",
        model="gemini-2.5-flash",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.03,
        output_token_multiplier=1.08,
        input_price_per_1m_usd=0.30,
        output_price_per_1m_usd=2.50,
        notes="Cân bằng chất lượng/giá",
    ),
    ModelSpec(
        provider="Gemini",
        model="gemini-2.5-pro",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.03,
        output_token_multiplier=1.08,
        input_price_per_1m_usd=1.25,
        output_price_per_1m_usd=10.00,
        notes="Chất lượng cao, đắt",
    ),
    ModelSpec(
        provider="Groq",
        model="openai/gpt-oss-120b",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.00,
        output_token_multiplier=1.00,
        input_price_per_1m_usd=0.15,
        output_price_per_1m_usd=0.60,
        notes="Đang cấu hình trong app",
    ),
    ModelSpec(
        provider="Groq",
        model="llama-3.3-70b-versatile",
        tiktoken_encoding="cl100k_base",
        input_token_multiplier=1.05,
        output_token_multiplier=1.20,
        input_price_per_1m_usd=0.59,
        output_price_per_1m_usd=0.79,
        notes="Llama 3.3 trên Groq",
    ),
    ModelSpec(
        provider="OpenAI",
        model="gpt-4.1-nano",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.00,
        output_token_multiplier=1.00,
        input_price_per_1m_usd=0.10,
        output_price_per_1m_usd=0.40,
        notes="Exact tiktoken",
    ),
    ModelSpec(
        provider="OpenAI",
        model="gpt-4o-mini",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.00,
        output_token_multiplier=1.00,
        input_price_per_1m_usd=0.15,
        output_price_per_1m_usd=0.60,
        notes="Exact tiktoken",
    ),
    ModelSpec(
        provider="OpenAI",
        model="gpt-4.1-mini",
        tiktoken_encoding="o200k_base",
        input_token_multiplier=1.00,
        output_token_multiplier=1.00,
        input_price_per_1m_usd=0.40,
        output_price_per_1m_usd=1.60,
        notes="Exact tiktoken",
    ),
    ModelSpec(
        provider="Anthropic",
        model="claude-haiku-4-5",
        tiktoken_encoding="cl100k_base",
        input_token_multiplier=1.08,
        output_token_multiplier=1.18,
        input_price_per_1m_usd=1.00,
        output_price_per_1m_usd=5.00,
        notes="Claude 4.5 Haiku",
    ),
    ModelSpec(
        provider="Anthropic",
        model="claude-haiku-5-5",
        tiktoken_encoding="cl100k_base",
        input_token_multiplier=1.08,
        output_token_multiplier=1.18,
        input_price_per_1m_usd=0.10,
        output_price_per_1m_usd=0.50,
        notes="Claude 5.5 Haiku (<=100K tier)",
    ),
    ModelSpec(
        provider="DeepSeek",
        model="deepseek-chat (V3)",
        tiktoken_encoding="cl100k_base",
        input_token_multiplier=1.05,
        output_token_multiplier=1.15,
        input_price_per_1m_usd=0.27,
        output_price_per_1m_usd=1.10,
        notes="Giá tốt, dịch tự nhiên",
    ),
]


@dataclass
class SegmentRow:
    segment_id: str
    lesson_id: str
    lesson_title: str | None
    display_order: int
    text: str
    existing_translation: str | None


@dataclass
class BatchPayload:
    lesson_id: str
    user_json: str
    source_texts: list[str]
    existing_translations: list[str | None]


def resolve_language_name(code: str | None) -> str:
    if not code or not code.strip():
        return "Vietnamese"
    return LANGUAGE_NAMES.get(code.strip().lower(), code.strip())


def build_batches_for_lesson(
    lesson_id: str,
    lesson_title: str | None,
    segments: Sequence[SegmentRow],
    target_language_name: str,
    batch_size: int = DEFAULT_BATCH_SIZE,
    context_window: int = DEFAULT_CONTEXT_WINDOW,
    missing_only: bool = False,
) -> list[BatchPayload]:
    """Build exact TranslationService JSON request payloads for one lesson."""
    if not segments:
        return []

    pos_by_id = {seg.segment_id: idx for idx, seg in enumerate(segments)}
    target_segments = (
        [seg for seg in segments if not (seg.existing_translation and seg.existing_translation.strip())]
        if missing_only
        else list(segments)
    )
    if not target_segments:
        return []

    batches: list[BatchPayload] = []
    for start in range(0, len(target_segments), batch_size):
        batch = target_segments[start : start + batch_size]
        first_pos = pos_by_id[batch[0].segment_id]
        last_pos = pos_by_id[batch[-1].segment_id]

        context_before = [
            seg.text for seg in segments[max(0, first_pos - context_window) : first_pos]
        ]
        context_after = [
            seg.text
            for seg in segments[min(len(segments), last_pos + 1) : min(len(segments), last_pos + 1 + context_window)]
        ]

        payload_obj = {
            "lessonTitle": lesson_title,
            "targetLanguage": target_language_name,
            "contextBefore": context_before,
            "segments": [
                {"index": i, "text": seg.text} for i, seg in enumerate(batch)
            ],
            "contextAfter": context_after,
        }
        user_json = json.dumps(payload_obj, separators=(",", ":"), ensure_ascii=False)
        batches.append(
            BatchPayload(
                lesson_id=lesson_id,
                user_json=user_json,
                source_texts=[seg.text for seg in batch],
                existing_translations=[seg.existing_translation for seg in batch],
            )
        )
    return batches


def fetch_lesson_segments(conn: Any, target_language: str, limit: int | None = None) -> list[SegmentRow]:
    """Fetch active lessons and their active segments (+ optional stored translation)."""
    lesson_limit_clause = ""
    params: list[Any] = [target_language]
    if limit is not None and limit > 0:
        lesson_limit_clause = """
        AND l.id IN (
            SELECT id FROM lessons
            WHERE is_deleted = false
            ORDER BY created_at ASC
            LIMIT %s
        )
        """
        params.append(limit)

    sql = f"""
        SELECT
            ts.id::text AS segment_id,
            l.id::text AS lesson_id,
            l.title AS lesson_title,
            ts.display_order,
            ts.text,
            st.translated_text
        FROM transcription_segments ts
        JOIN lessons l ON l.id = ts.lesson_id
        LEFT JOIN segment_translations st
            ON st.segment_id = ts.id
           AND st.target_language = %s
           AND st.is_deleted = false
        WHERE l.is_deleted = false
          AND ts.is_deleted = false
          {lesson_limit_clause}
        ORDER BY l.created_at ASC, l.id ASC, ts.display_order ASC
    """
    with conn.cursor() as cur:
        cur.execute(sql, params)
        rows = cur.fetchall()

    return [
        SegmentRow(
            segment_id=row[0],
            lesson_id=row[1],
            lesson_title=row[2],
            display_order=row[3],
            text=row[4] or "",
            existing_translation=row[5],
        )
        for row in rows
    ]


def compute_calibrated_output_ratio(
    segments: Sequence[SegmentRow],
    encoding_name: str = "o200k_base",
) -> tuple[float, int]:
    """Measure actual translated_text / source_text token ratio from existing translations."""
    enc = tiktoken.get_encoding(encoding_name)
    src_tokens = 0
    tgt_tokens = 0
    matched = 0
    for seg in segments:
        if seg.existing_translation and seg.existing_translation.strip():
            src_tokens += len(enc.encode(seg.text))
            tgt_tokens += len(enc.encode(seg.existing_translation.strip()))
            matched += 1
    if matched == 0 or src_tokens == 0:
        return DEFAULT_VI_TO_EN_TOKEN_RATIO, 0
    return tgt_tokens / src_tokens, matched


def estimate_batch_tokens(
    batches: Sequence[BatchPayload],
    encoding_name: str,
    calibrated_ratio: float,
    chat_overhead_tokens_per_request: int = 12,
) -> tuple[int, int]:
    """Return raw (input_tokens, output_tokens) using the given tiktoken encoding."""
    enc = tiktoken.get_encoding(encoding_name)
    system_tokens = len(enc.encode(SYSTEM_PROMPT))

    total_input = 0
    total_output = 0

    for batch in batches:
        total_input += system_tokens + len(enc.encode(batch.user_json)) + chat_overhead_tokens_per_request

        # Build output JSON array: use actual stored translation if available, else estimate via ratio
        out_items: list[dict[str, Any]] = []
        estimated_extra_tokens = 0
        for idx, (src_text, existing_trans) in enumerate(
            zip(batch.source_texts, batch.existing_translations)
        ):
            if existing_trans and existing_trans.strip():
                out_items.append({"index": idx, "text": existing_trans.strip()})
            else:
                out_items.append({"index": idx, "text": ""})
                estimated_extra_tokens += max(1, round(len(enc.encode(src_text)) * calibrated_ratio))

        out_json = json.dumps(out_items, separators=(",", ":"), ensure_ascii=False)
        total_output += len(enc.encode(out_json)) + estimated_extra_tokens

    return total_input, total_output


def format_int(n: int) -> str:
    return f"{n:,}"


def evaluate_models(
    batches: Sequence[BatchPayload],
    segments: Sequence[SegmentRow],
    models: Sequence[ModelSpec] = DEFAULT_MODELS,
    usd_to_vnd: float = DEFAULT_USD_TO_VND,
) -> list[dict[str, Any]]:
    """Compute token and cost estimates across all configured models."""
    by_encoding: dict[str, tuple[int, int]] = {}
    ratios_by_encoding: dict[str, float] = {}

    for spec in models:
        if spec.tiktoken_encoding not in by_encoding:
            ratio, _ = compute_calibrated_output_ratio(segments, spec.tiktoken_encoding)
            ratios_by_encoding[spec.tiktoken_encoding] = ratio
            by_encoding[spec.tiktoken_encoding] = estimate_batch_tokens(
                batches, spec.tiktoken_encoding, ratio
            )

    results: list[dict[str, Any]] = []
    for spec in models:
        raw_in, raw_out = by_encoding[spec.tiktoken_encoding]
        est_in = math.ceil(raw_in * spec.input_token_multiplier)
        est_out = math.ceil(raw_out * spec.output_token_multiplier)
        total_tok = est_in + est_out
        in_cost = (est_in / 1_000_000) * spec.input_price_per_1m_usd
        out_cost = (est_out / 1_000_000) * spec.output_price_per_1m_usd
        total_cost = in_cost + out_cost
        results.append(
            {
                "provider": spec.provider,
                "model": spec.model,
                "input_tokens": est_in,
                "output_tokens": est_out,
                "total_tokens": total_tok,
                "input_cost_usd": in_cost,
                "output_cost_usd": out_cost,
                "total_cost_usd": total_cost,
                "total_cost_vnd": total_cost * usd_to_vnd,
                "notes": spec.notes,
            }
        )
    return results


def print_report(
    segments: Sequence[SegmentRow],
    batches: Sequence[BatchPayload],
    results: Sequence[dict[str, Any]],
    target_language: str,
    missing_only: bool,
    calibrated_ratio: float,
    matched_count: int,
    usd_to_vnd: float,
) -> None:
    lesson_ids = {s.lesson_id for s in segments}
    translated_count = sum(1 for s in segments if s.existing_translation and s.existing_translation.strip())

    print("=" * 108)
    print("PARROTALK - UOC TINH TOKEN & CHI PHI DICH LAI TOAN BO LESSON")
    print("=" * 108)
    print(f"Che do               : {'Chi dich segment con thieu' if missing_only else 'Dich lai TOAN BO lesson'}")
    print(f"Ngon ngu dich        : {resolve_language_name(target_language)} ({target_language})")
    print(f"Tong so lesson       : {format_int(len(lesson_ids))}")
    print(f"Tong so segment      : {format_int(len(segments))} (da co ban dich: {format_int(translated_count)})")
    print(f"Tong so API request  : {format_int(len(batches))} (batch_size={DEFAULT_BATCH_SIZE}, context={DEFAULT_CONTEXT_WINDOW})")
    if matched_count > 0:
        print(
            f"Ty le output/input   : {calibrated_ratio:.2f}x (hieu chuan tu {format_int(matched_count)} ban dich san co trong DB)"
        )
    else:
        print(f"Ty le output/input   : {calibrated_ratio:.2f}x (mac dinh vi DB chua co ban dich)")
    print(f"Ty gia tham khao     : 1 USD = {format_int(int(usd_to_vnd))} VND")
    print("-" * 108)

    header = (
        f"{'Provider':<10} {'Model':<26} {'Input Tok':>12} {'Output Tok':>12} "
        f"{'Total Tok':>12} {'Cost (USD)':>11} {'Cost (VND)':>13}"
    )
    print(header)
    print("-" * 108)

    sorted_results = sorted(results, key=lambda r: r["total_cost_usd"])
    for r in sorted_results:
        print(
            f"{r['provider']:<10} {r['model']:<26} "
            f"{format_int(r['input_tokens']):>12} {format_int(r['output_tokens']):>12} "
            f"{format_int(r['total_tokens']):>12} "
            f"${r['total_cost_usd']:>9.4f} {format_int(round(r['total_cost_vnd'])):>13}"
        )
    print("=" * 108)
    print("Luu y:")
    print("- OpenAI (gpt-4o-mini, gpt-4.1-*) va gpt-oss-120b dung tiktoken o200k_base chinh xac.")
    print("- Gemini / Llama / Claude / DeepSeek duoc uoc luong qua tiktoken + he so tokenizer tieng Viet.")
    print("- Gia USD/1M tokens la gia API tham khao; neu dung free tier (Gemini/Groq), chi phi = $0 nhung bi gioi han RPD/RPM.")


def parse_args(argv: Sequence[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Estimate token usage and cost to re-translate all lessons in PostgreSQL across models."
    )
    parser.add_argument("--database-url", help="PostgreSQL connection URL (overrides DATABASE_URL env)")
    parser.add_argument("--env-file", help="Path to extra .env file")
    parser.add_argument("--target-language", default=DEFAULT_TARGET_LANGUAGE, help="Target language code (default: vi)")
    parser.add_argument("--batch-size", type=int, default=DEFAULT_BATCH_SIZE, help="Segments per API call (default: 20)")
    parser.add_argument("--context-window", type=int, default=DEFAULT_CONTEXT_WINDOW, help="Context segments before/after (default: 3)")
    parser.add_argument("--missing-only", action="store_true", help="Only count segments missing a translation")
    parser.add_argument("--limit", type=int, help="Limit to first N lessons (for quick sampling)")
    parser.add_argument("--usd-to-vnd", type=float, default=DEFAULT_USD_TO_VND, help="USD to VND rate (default: 25500)")
    parser.add_argument("--json", action="store_true", help="Output comparison table as JSON")
    return parser.parse_args(argv)


def main(argv: Sequence[str] | None = None) -> int:
    args = parse_args(argv)
    load_env_files(env_file=args.env_file)

    conn = connect_db(database_url=args.database_url)
    try:
        segments = fetch_lesson_segments(conn, target_language=args.target_language, limit=args.limit)
    finally:
        conn.close()

    if not segments:
        print("Khong tim thay lesson/segment nao trong database.")
        return 0

    by_lesson: dict[str, list[SegmentRow]] = {}
    for seg in segments:
        by_lesson.setdefault(seg.lesson_id, []).append(seg)

    target_lang_name = resolve_language_name(args.target_language)
    all_batches: list[BatchPayload] = []
    for lesson_id, lesson_segs in by_lesson.items():
        all_batches.extend(
            build_batches_for_lesson(
                lesson_id=lesson_id,
                lesson_title=lesson_segs[0].lesson_title,
                segments=lesson_segs,
                target_language_name=target_lang_name,
                batch_size=args.batch_size,
                context_window=args.context_window,
                missing_only=args.missing_only,
            )
        )

    if not all_batches:
        print("Tat ca segment da duoc dich (khong co segment nao can dich them).")
        return 0

    calibrated_ratio, matched_count = compute_calibrated_output_ratio(segments, "o200k_base")
    results = evaluate_models(all_batches, segments, DEFAULT_MODELS, usd_to_vnd=args.usd_to_vnd)

    if args.json:
        print(
            json.dumps(
                {
                    "lessons": len(by_lesson),
                    "segments": len(segments),
                    "requests": len(all_batches),
                    "target_language": args.target_language,
                    "missing_only": args.missing_only,
                    "calibrated_output_ratio": round(calibrated_ratio, 4),
                    "matched_translations": matched_count,
                    "models": results,
                },
                indent=2,
                ensure_ascii=False,
            )
        )
    else:
        print_report(
            segments=segments,
            batches=all_batches,
            results=results,
            target_language=args.target_language,
            missing_only=args.missing_only,
            calibrated_ratio=calibrated_ratio,
            matched_count=matched_count,
            usd_to_vnd=args.usd_to_vnd,
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
