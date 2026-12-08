import unittest
from unittest.mock import patch

from app.preprocessing import (
    build_speech_segments,
    find_chunk_boundaries,
    remap_segments,
    remap_words,
)
from app.service import _extract_transcription_text_and_words


class ServiceExtractionTests(unittest.TestCase):
    def test_reconstructs_text_from_words_when_groq_text_drops_tokens(self):
        groq_result = {
            "text": "Well it doesn cost anything. In fact we increased the charge to It used to be a pound",
            "words": [
                {"word": "Well,", "start": 0.0, "end": 0.2},
                {"word": "it", "start": 0.2, "end": 0.3},
                {"word": "doesn't", "start": 0.3, "end": 0.6},
                {"word": "cost", "start": 0.6, "end": 0.9},
                {"word": "anything.", "start": 0.9, "end": 1.3},
                {"word": "In", "start": 1.5, "end": 1.7},
                {"word": "fact,", "start": 1.7, "end": 2.0},
                {"word": "we", "start": 2.0, "end": 2.1},
                {"word": "increased", "start": 2.1, "end": 2.5},
                {"word": "the", "start": 2.5, "end": 2.6},
                {"word": "charge", "start": 2.6, "end": 2.9},
                {"word": "to", "start": 2.9, "end": 3.0},
                {"word": "£1.50.", "start": 3.0, "end": 3.8},
                {"word": "It", "start": 3.8, "end": 4.0},
                {"word": "used", "start": 4.0, "end": 4.2},
                {"word": "to", "start": 4.2, "end": 4.3},
                {"word": "be", "start": 4.3, "end": 4.4},
                {"word": "a", "start": 4.4, "end": 4.5},
                {"word": "pound.", "start": 4.5, "end": 4.9},
            ],
        }

        full_text, words = _extract_transcription_text_and_words(groq_result)
        self.assertIn("doesn't", full_text)
        self.assertIn("£1.50.", full_text)
        self.assertEqual(len(words), 19)

    def test_falls_back_to_text_when_words_empty(self):
        full_text, words = _extract_transcription_text_and_words({"text": "Hello world.", "words": []})
        self.assertEqual(full_text, "Hello world.")
        self.assertEqual(words, [])

    def test_uses_segments_text_when_words_lack_terminal_punctuation_and_match_count(self):
        groq_result = {
            "text": "Hello world this is a test.",
            "segments": [
                {"text": "Hello world."},
                {"text": "This is a test."},
            ],
            "words": [
                {"word": "Hello", "start": 0.0, "end": 0.3},
                {"word": "world", "start": 0.3, "end": 0.6},
                {"word": "this", "start": 0.7, "end": 0.9},
                {"word": "is", "start": 0.9, "end": 1.1},
                {"word": "a", "start": 1.1, "end": 1.2},
                {"word": "test", "start": 1.2, "end": 1.5},
            ],
        }
        full_text, words = _extract_transcription_text_and_words(groq_result)
        self.assertEqual(full_text, "Hello world. This is a test.")
        self.assertEqual(len(words), 6)


class RemapSegmentsTests(unittest.TestCase):
    def test_word_overshooting_silence_boundary_does_not_jump_across_silence(self):
        mapping = [
            {"processed_start": 13.877, "processed_end": 195.664, "original_start": 45.007, "original_end": 226.794},
            {"processed_start": 195.664, "processed_end": 202.073, "original_start": 230.064, "original_end": 236.472},
            {"processed_start": 202.073, "processed_end": 205.314, "original_start": 256.512, "original_end": 259.753},
        ]
        segments = [
            {
                "start": 195.62,
                "end": 198.56,
                "text": "Before you hear",
                "words": [
                    # Starts 0.044s before Map 1 start, midpoint 195.75 is inside Map 1
                    {"word": "Before", "start": 195.62, "end": 195.88},
                    {"word": "you", "start": 195.88, "end": 196.18},
                    {"word": "hear", "start": 196.18, "end": 198.56},
                ],
            },
            {
                "start": 198.56,
                "end": 202.08,
                "text": "questions 7 to 10.",
                "words": [
                    {"word": "questions", "start": 198.56, "end": 200.60},
                    {"word": "7", "start": 200.60, "end": 201.30},
                    {"word": "to", "start": 201.30, "end": 201.56},
                    # Ends 0.007s after Map 1 end, midpoint 201.82 is inside Map 1
                    {"word": "10.", "start": 201.56, "end": 202.08},
                ],
            },
        ]

        remap_segments(segments, mapping)

        # Segment 0 should start at Map 1 original_start (230.064), NOT 226.75 before the 3.27s silence
        self.assertAlmostEqual(segments[0]["start"], 230.064, places=2)
        # Segment 1 should end at Map 1 original_end (236.472), NOT 256.52 after the 20s silence
        self.assertAlmostEqual(segments[1]["end"], 236.472, places=2)


class PreprocessingTests(unittest.TestCase):
    def test_build_speech_segments_pads_and_merges_overlapping(self):
        # Two speech segments separated by a 0.4s silence; 0.3s padding on each side overlaps (0.3 + 0.3 >= 0.4)
        silences = [
            {"start": 5.0, "end": 5.4},
            {"start": 10.0, "end": 15.0},
        ]
        segments = build_speech_segments(silences, total_duration=20.0, min_speech_duration=0.3, padding=0.3)

        self.assertEqual(len(segments), 2)
        self.assertAlmostEqual(segments[0]["original_start"], 0.0)
        self.assertAlmostEqual(segments[0]["original_end"], 10.3)
        self.assertAlmostEqual(segments[1]["original_start"], 14.7)
        self.assertAlmostEqual(segments[1]["original_end"], 20.0)

    def test_remap_words_updates_timestamps_in_place(self):
        mapping = [
            {"processed_start": 0.0, "processed_end": 5.0, "original_start": 2.0, "original_end": 7.0},
            {"processed_start": 5.0, "processed_end": 10.0, "original_start": 12.0, "original_end": 17.0},
        ]
        words = [
            {"word": "Hello", "start": 1.0, "end": 2.0},
            {"word": "world", "start": 6.0, "end": 7.5},
        ]
        returned = remap_words(words, mapping)
        self.assertIs(returned, words)
        self.assertAlmostEqual(words[0]["start"], 3.0)
        self.assertAlmostEqual(words[0]["end"], 4.0)
        self.assertAlmostEqual(words[1]["start"], 13.0)
        self.assertAlmostEqual(words[1]["end"], 14.5)

    def test_find_chunk_boundaries_picks_longest_silence_in_window_and_falls_back(self):
        silences = [
            {"start": 580.0, "end": 580.6},   # midpoint 580.3, duration 0.6
            {"start": 590.0, "end": 592.0},   # midpoint 591.0, duration 2.0 (longest in [570, 615])
            {"start": 1150.0, "end": 1151.0}, # outside [1161, 1206]
        ]
        with patch("app.preprocessing.detect_silence", return_value=silences):
            boundaries = find_chunk_boundaries("dummy.mp3", total_duration=1300.0, chunk_duration=600)

        self.assertEqual(len(boundaries), 3)
        self.assertEqual(boundaries[0], (0.0, 591.0))
        self.assertEqual(boundaries[1], (591.0, 1191.0))
        self.assertEqual(boundaries[2], (1191.0, 1300.0))


if __name__ == "__main__":
    unittest.main()
