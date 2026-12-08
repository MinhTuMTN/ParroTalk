#!/usr/bin/env python3
"""Unit tests for scripts/retry_lessons_gradually.py."""

from __future__ import annotations

import sys
import unittest
from datetime import datetime
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import retry_lessons_gradually as mod  # noqa: E402


class RetryLessonsGraduallyTest(unittest.TestCase):
    def test_analyze_groq_keys_counts_active_cooldown_disabled_and_locked(self) -> None:
        providers = [
            {
                "providerName": "groq",
                "keys": [
                    {"maskedApiKey": "gsk_...1111", "status": "HEALTHY", "disabled": False},
                    {"maskedApiKey": "gsk_...2222", "status": "HEALTHY", "disabled": False},
                    {
                        "maskedApiKey": "gsk_...3333",
                        "status": "COOLDOWN",
                        "disabled": False,
                        "quarantineRemainingSeconds": 45,
                        "lastError": "429 rate_limit_exceeded",
                    },
                    {"maskedApiKey": "gsk_...4444", "status": "HEALTHY", "disabled": True},
                ],
            }
        ]
        summary = mod.analyze_groq_keys(providers)
        self.assertEqual(summary.total_keys, 4)
        self.assertEqual(summary.active_keys, 2)
        self.assertEqual(summary.cooldown_keys, 1)
        self.assertEqual(summary.disabled_keys, 1)
        self.assertEqual(summary.locked_keys, [])

    def test_analyze_groq_keys_detects_account_lock(self) -> None:
        providers = [
            {
                "providerName": "groq",
                "keys": [
                    {"maskedApiKey": "gsk_...1111", "status": "HEALTHY", "disabled": False},
                    {
                        "maskedApiKey": "gsk_...bad",
                        "status": "QUARANTINED",
                        "disabled": False,
                        "lastError": "403 organization_restricted: Your organization has been restricted",
                    },
                ],
            }
        ]
        summary = mod.analyze_groq_keys(providers)
        self.assertEqual(len(summary.locked_keys), 1)
        self.assertEqual(summary.locked_keys[0]["maskedApiKey"], "gsk_...bad")

    def test_calculate_recommended_budget_scales_with_active_keys(self) -> None:
        b0 = mod.calculate_recommended_budget(0)
        self.assertEqual(b0["max_minutes"], 0)
        self.assertEqual(b0["max_groq_tokens"], 0)
        b3 = mod.calculate_recommended_budget(3)
        self.assertEqual(b3["max_minutes"], 3 * 288)
        self.assertEqual(b3["hourly_minutes"], 3 * 72)
        self.assertEqual(b3["max_lessons"], int(3 * 58 * 0.60))
        b6_90 = mod.calculate_recommended_budget(6, safety_ratio=0.90)
        self.assertEqual(b6_90["max_groq_tokens"], 1_080_000)
        self.assertEqual(b6_90["max_minutes"], 2_592)

    def test_wait_for_lesson_completion_waits_for_translation_completed(self) -> None:
        responses = iter([
            {"status": "PROCESSING", "progress": 30},
            {"status": "DONE", "totalSegments": 10, "translationSummary": {"status": "IN_PROGRESS", "translatedCount": 4}},
            {"status": "DONE", "totalSegments": 10, "translationSummary": {"status": "COMPLETED", "translatedCount": 10}},
        ])

        class FakeClient:
            def get_lesson_detail(self, lesson_id: str) -> dict:
                return next(responses)

        result = mod.wait_for_lesson_completion(FakeClient(), "lesson-1", poll_interval=0, timeout_seconds=5)
        self.assertEqual(result["status"], "DONE")
        self.assertEqual(result["translationSummary"]["status"], "COMPLETED")

    def test_filter_and_prioritize_lessons_orders_published_first_and_skips_cutoff_and_checkpoint(self) -> None:
        lessons = [
            {
                "id": "hidden-old",
                "status": "DONE",
                "visibilityStatus": "HIDDEN",
                "updatedAt": "2026-12-01T10:00:00",
            },
            {
                "id": "public-new-already-updated",
                "status": "DONE",
                "visibilityStatus": "PUBLISHED",
                "updatedAt": "2026-12-04T12:00:00",
            },
            {
                "id": "public-old",
                "status": "DONE",
                "visibilityStatus": "PUBLISHED",
                "updatedAt": "2026-12-02T08:00:00",
            },
            {
                "id": "public-done-in-checkpoint",
                "status": "DONE",
                "visibilityStatus": "PUBLISHED",
                "updatedAt": "2026-12-01T08:00:00",
            },
            {
                "id": "public-failed",
                "status": "FAILED",
                "visibilityStatus": "PUBLISHED",
                "updatedAt": "2026-12-01T08:00:00",
            },
        ]
        result = mod.filter_and_prioritize_lessons(
            lessons,
            completed_ids={"public-done-in-checkpoint"},
            failed_ids=set(),
            cutoff=datetime(2026, 12, 4, 0, 0, 0),
        )
        self.assertEqual([item["id"] for item in result], ["public-old", "hidden-old"])


if __name__ == "__main__":
    unittest.main()
