import unittest

from app.segment_processing import build_canonical_segments
from app.chunk_processing import merge_chunk_results


def make_words(text):
    words = []
    current = 0.0
    for token in text.split():
        words.append({"word": token, "start": current, "end": current + 0.2})
        current += 0.25
    return words


class CanonicalSegmentTests(unittest.TestCase):
    def test_splits_terminal_punctuation_and_preserves_text(self):
        text = (
            "This opening sentence already has enough words to stand alone. "
            "Are you ready to continue with the next complete sentence? "
            "Yes, this final sentence also has enough words."
        )
        segments = build_canonical_segments(text, make_words(text))

        self.assertEqual([segment["text"] for segment in segments], [
            "This opening sentence already has enough words to stand alone.",
            "Are you ready to continue with the next complete sentence?",
            "Yes, this final sentence also has enough words.",
        ])

    def test_splits_long_sentence_once_at_comma(self):
        text = (
            "One two three four five six seven eight nine ten eleven, "
            "twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty one."
        )
        segments = build_canonical_segments(text, make_words(text))

        self.assertEqual(len(segments), 2)
        self.assertTrue(segments[0]["text"].endswith("eleven,"))

    def test_splits_long_sentence_once_at_conjunction(self):
        text = (
            "One two three four five six seven eight nine ten eleven twelve "
            "and thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty one."
        )
        segments = build_canonical_segments(text, make_words(text))

        self.assertEqual(len(segments), 2)
        self.assertTrue(segments[1]["text"].startswith("and "))

    def test_keeps_canonical_text_when_words_have_minor_mismatch(self):
        text = "Maybe you are sitting by the window."
        words = make_words("Maybe you sitting by the window.")
        segments = build_canonical_segments(text, words)

        self.assertEqual(segments[0]["text"], text)
        self.assertEqual(segments[0]["start"], words[0]["start"])
        self.assertEqual(segments[0]["end"], words[-1]["end"])

    def test_timestamps_increase_across_segments(self):
        text = (
            "First sentence has enough words to remain a standalone segment. "
            "Second sentence also has enough words to remain by itself."
        )
        segments = build_canonical_segments(text, make_words(text))

        self.assertLessEqual(segments[0]["end"], segments[1]["start"])

    def test_merges_short_sentence_with_next_segment(self):
        text = (
            "Tiny sentence. "
            "This following sentence is long enough to absorb the short one."
        )
        segments = build_canonical_segments(text, make_words(text))

        self.assertEqual(len(segments), 1)
        self.assertEqual(
            segments[0]["text"],
            "Tiny sentence. This following sentence is long enough to absorb the short one.",
        )

    def test_merges_short_final_sentence_with_previous_segment(self):
        text = (
            "This opening sentence already has enough words to stand alone. "
            "Tiny ending."
        )
        segments = build_canonical_segments(text, make_words(text))

        self.assertEqual(len(segments), 1)
        self.assertTrue(segments[0]["text"].endswith("Tiny ending."))

    def test_merges_chunk_results_before_processing(self):
        first = {
            "text": "First sentence.",
            "segments": [{"start": 0.0, "end": 1.0, "text": "First sentence."}],
            "words": [
                {"word": "First", "start": 0.0, "end": 0.4},
                {"word": "sentence.", "start": 0.4, "end": 1.0},
            ],
        }
        second = {
            "text": "Second sentence.",
            "segments": [{"start": 0.0, "end": 1.0, "text": "Second sentence."}],
            "words": [
                {"word": "Second", "start": 0.0, "end": 0.4},
                {"word": "sentence.", "start": 0.4, "end": 1.0},
            ],
        }

        merged = merge_chunk_results([(first, 0), (second, 10)])

        self.assertEqual(merged["text"], "First sentence. Second sentence.")
        self.assertEqual(merged["words"][-1]["end"], 11.0)

    def test_clamps_overlapping_start_timestamp_between_adjacent_segments(self):
        text = (
            "Yes, that's right. But if your friend would prefer to arrive a bit later, "
            "she can also help with guiding the runners so they don't go the wrong way."
        )
        tokens = text.split()
        words = []
        current = 0.0
        for token in tokens:
            if token == "later,":
                words.append({"word": token, "start": 300.42, "end": 301.40})
                current = 301.62
            elif token == "she":
                # Simulate Whisper DTW emitting start earlier than previous word's end
                words.append({"word": token, "start": 300.44, "end": 301.62})
                current = 301.62
            else:
                words.append({"word": token, "start": current, "end": current + 0.2})
                current += 0.25

        segments = build_canonical_segments(text, words)
        self.assertGreaterEqual(len(segments), 2)
        for prev, curr in zip(segments, segments[1:]):
            self.assertLessEqual(prev["end"], curr["start"])
            self.assertLessEqual(curr["start"], curr["end"])

    def test_does_not_split_inside_proper_nouns(self):
        text = (
            "Yesterday afternoon we traveled all the way across the country to visit "
            "New York City and meet Dr. John Smith at the main station."
        )
        segments = build_canonical_segments(text, make_words(text))
        joined_segments = [seg["text"] for seg in segments]
        self.assertTrue(any("New York City" in seg for seg in joined_segments), joined_segments)
        self.assertTrue(any("Dr. John Smith" in seg for seg in joined_segments), joined_segments)

    def test_does_not_falsely_split_abbreviations_or_decimals(self):
        text = (
            "Dr. Smith reported that the U.S. economy grew by 3.5 million jobs "
            "during the first quarter of this year."
        )
        segments = build_canonical_segments(text, make_words(text))
        for seg in segments:
            self.assertFalse(seg["text"].endswith("Dr."))
            self.assertFalse(seg["text"].endswith("U.S."))
            self.assertFalse(seg["text"].endswith("3.5"))

    def test_pause_guided_splitting_prefers_strong_audio_pause(self):
        text = (
            "The students finished their morning exam and everyone walked outside "
            "into the warm sunshine and saw the quiet city park"
        )
        words = make_words(text)
        # Inject a 0.55s pause right after "exam" (index 5, cut at 6 before "and")
        for idx in range(6, len(words)):
            words[idx]["start"] += 0.55
            words[idx]["end"] += 0.55

        segments = build_canonical_segments(text, words)
        self.assertEqual(len(segments), 2)
        self.assertTrue(segments[0]["text"].endswith("exam"), segments[0]["text"])
        self.assertTrue(segments[1]["text"].startswith("and "), segments[1]["text"])

    def test_pause_aware_merging_merges_short_gap_and_preserves_long_gap(self):
        short_gap_text = "Short one. This following sentence has enough words to stand."
        short_segs = build_canonical_segments(short_gap_text, make_words(short_gap_text))
        self.assertEqual(len(short_segs), 1)

        long_gap_text = "Short one. This following sentence has enough words to stand."
        words = make_words(long_gap_text)
        for idx in range(2, len(words)):
            words[idx]["start"] += 0.8
            words[idx]["end"] += 0.8
        long_segs = build_canonical_segments(long_gap_text, words)
        self.assertEqual(len(long_segs), 2)
        self.assertEqual(long_segs[0]["text"], "Short one.")

    def test_bounded_alignment_does_not_drift_on_missing_word(self):
        text = (
            "First sentence has missingword inside it so alignment must not drift far. "
            "Second sentence should still align cleanly with its own words."
        )
        # Omit "missingword" from words list and repeat "inside" later to ensure bounded lookahead
        words_text = (
            "First sentence has inside it so alignment must not drift far. "
            "Second sentence should still align cleanly with its own words inside."
        )
        words = make_words(words_text)
        segments = build_canonical_segments(text, words)
        self.assertEqual(len(segments), 2)
        self.assertAlmostEqual(segments[1]["start"], words[11]["start"])

    def test_preserves_all_words_in_exact_order(self):
        text = (
            "When you arrive at the conference center in San Francisco, please check in "
            "at the front desk and collect your badge before heading upstairs to the main auditorium."
        )
        segments = build_canonical_segments(text, make_words(text))
        reconstructed = " ".join(seg["text"] for seg in segments)
        self.assertEqual(reconstructed.split(), text.split())
        for seg in segments:
            self.assertLessEqual(len(seg["text"].split()), 18)


if __name__ == "__main__":
    unittest.main()
