#!/usr/bin/env python3
"""Unit tests for estimate_translation_tokens.py."""

from __future__ import annotations

import json
import sys
import unittest
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from estimate_translation_tokens import (  # noqa: E402
    DEFAULT_MODELS,
    SegmentRow,
    build_batches_for_lesson,
    compute_calibrated_output_ratio,
    evaluate_models,
)


class EstimateTranslationTokensTest(unittest.TestCase):
    def _make_segments(self, count: int, with_translations: bool = True) -> list[SegmentRow]:
        return [
            SegmentRow(
                segment_id=f"seg-{i}",
                lesson_id="lesson-1",
                lesson_title="Daily English Conversation",
                display_order=i,
                text=f"Hello everyone, this is sentence number {i} in our dictation lesson.",
                existing_translation=(
                    f"Xin chào mọi người, đây là câu số {i} trong bài nghe chép chính tả."
                    if with_translations
                    else None
                ),
            )
            for i in range(count)
        ]

    def test_build_batches_respects_batch_size_and_context_window(self) -> None:
        segments = self._make_segments(25)
        batches = build_batches_for_lesson(
            lesson_id="lesson-1",
            lesson_title="Daily English Conversation",
            segments=segments,
            target_language_name="Vietnamese",
            batch_size=20,
            context_window=3,
        )
        self.assertEqual(len(batches), 2)

        first_payload = json.loads(batches[0].user_json)
        self.assertEqual(first_payload["contextBefore"], [])
        self.assertEqual(len(first_payload["segments"]), 20)
        self.assertEqual(len(first_payload["contextAfter"]), 3)

        second_payload = json.loads(batches[1].user_json)
        self.assertEqual(len(second_payload["contextBefore"]), 3)
        self.assertEqual(len(second_payload["segments"]), 5)
        self.assertEqual(second_payload["contextAfter"], [])

    def test_missing_only_filters_translated_segments(self) -> None:
        segments = self._make_segments(5, with_translations=True)
        segments[2].existing_translation = None
        batches = build_batches_for_lesson(
            lesson_id="lesson-1",
            lesson_title="Test",
            segments=segments,
            target_language_name="Vietnamese",
            missing_only=True,
        )
        self.assertEqual(len(batches), 1)
        payload = json.loads(batches[0].user_json)
        self.assertEqual(len(payload["segments"]), 1)
        self.assertEqual(payload["contextBefore"], [segments[0].text, segments[1].text])
        self.assertEqual(payload["contextAfter"], [segments[3].text, segments[4].text])

    def test_evaluate_models_returns_positive_tokens_and_costs(self) -> None:
        segments = self._make_segments(10, with_translations=True)
        batches = build_batches_for_lesson(
            lesson_id="lesson-1",
            lesson_title="Daily English Conversation",
            segments=segments,
            target_language_name="Vietnamese",
        )
        ratio, matched = compute_calibrated_output_ratio(segments)
        self.assertEqual(matched, 10)
        self.assertGreater(ratio, 0.5)

        results = evaluate_models(batches, segments, DEFAULT_MODELS)
        self.assertEqual(len(results), len(DEFAULT_MODELS))
        for item in results:
            self.assertGreater(item["input_tokens"], 0)
            self.assertGreater(item["output_tokens"], 0)
            self.assertEqual(item["total_tokens"], item["input_tokens"] + item["output_tokens"])
            self.assertGreater(item["total_cost_usd"], 0)


if __name__ == "__main__":
    unittest.main()
