import unittest

from app.preprocessing import remap_segments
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


if __name__ == "__main__":
    unittest.main()
