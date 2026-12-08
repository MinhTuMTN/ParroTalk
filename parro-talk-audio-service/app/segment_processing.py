from typing import Optional

from app.logging_config import logger
from app.split_sentence import split_sentences, split_until_valid

MAX_WORDS_PER_SEGMENT = 18
MIN_WORDS_PER_SEGMENT = 8
MAX_MERGE_GAP_SECONDS = 0.6
MAX_ALIGN_LOOKAHEAD = 12


def _clean_token(token: str) -> str:
    return token.lower().strip().strip("\"'.,!?;:()[]{}")


def _tokenize(text: str) -> list[str]:
    return [_clean_token(token) for token in text.split() if _clean_token(token)]


def _normalize_word(word: dict) -> str:
    return _clean_token(str(word.get("word", "")))


def _find_next_token(token: str, normalized_words: list[str], start_index: int) -> Optional[tuple[int, str]]:
    if not token:
        return None

    end_index = min(len(normalized_words), start_index + MAX_ALIGN_LOOKAHEAD)
    for idx in range(start_index, end_index):
        if normalized_words[idx] == token:
            return idx, normalized_words[idx]

    for idx in range(start_index, end_index):
        w = normalized_words[idx]
        if w.startswith(token) or (len(w) >= 2 and token.startswith(w)):
            return idx, w

    return None


def _compute_token_gaps(text: str, words: list[dict], normalized_words: list[str]) -> Optional[list[float]]:
    raw_tokens = text.split()
    if not raw_tokens or not words:
        return None

    aligned_word_idx: list[Optional[int]] = [None] * len(raw_tokens)
    cursor = 0
    for k, raw_tok in enumerate(raw_tokens):
        clean = _clean_token(raw_tok)
        if not clean:
            continue
        match = _find_next_token(clean, normalized_words, cursor)
        if match is not None:
            idx, _ = match
            aligned_word_idx[k] = idx
            cursor = idx + 1

    gaps: list[float] = []
    for k in range(len(raw_tokens)):
        if k + 1 < len(raw_tokens) and aligned_word_idx[k] is not None and aligned_word_idx[k + 1] is not None:
            curr_w = words[aligned_word_idx[k]]
            next_w = words[aligned_word_idx[k + 1]]
            gap = max(0.0, float(next_w["start"]) - float(curr_w["end"]))
        else:
            gap = 0.0
        gaps.append(gap)

    return gaps


def _match_segment_words(segment_tokens: list[str], normalized_words: list[str], cursor: int) -> list[int]:
    matched_indexes: list[int] = []
    search_from = cursor

    i = 0
    while i < len(segment_tokens):
        token = segment_tokens[i]
        result = _find_next_token(token, normalized_words, search_from)
        if result is None:
            i += 1
            continue

        index, matched_word = result
        matched_indexes.append(index)
        consumed = max(1, len(matched_word.split()))
        i += consumed
        search_from = index + 1

    return matched_indexes


def _fallback_word_indexes(words: list[dict], cursor: int, token_count: int) -> list[int]:
    if not words:
        return []
    if cursor >= len(words):
        return [len(words) - 1]
    span = max(1, token_count)
    end_index = min(len(words) - 1, cursor + span - 1)
    return list(range(cursor, end_index + 1))


def _combine_segments(a: dict, b: dict) -> dict:
    return {
        "start": a["start"],
        "end": max(a["start"], b["end"]),
        "text": f"{a['text']} {b['text']}".strip(),
        "words": a["words"] + b["words"],
    }


def _merge_short_segments(
    segments: list[dict],
    max_words: int = MAX_WORDS_PER_SEGMENT,
    max_gap: float = MAX_MERGE_GAP_SECONDS,
) -> list[dict]:
    if not segments:
        return []

    merged: list[dict] = []
    index = 0

    while index < len(segments):
        current = segments[index]
        current_words = len(current["text"].split())

        if current_words < MIN_WORDS_PER_SEGMENT and index + 1 < len(segments):
            nxt = segments[index + 1]
            next_words = len(nxt["text"].split())
            gap = nxt["start"] - current["end"]
            if current_words + next_words <= max_words and gap <= max_gap:
                merged.append(_combine_segments(current, nxt))
                index += 2
                continue

        if current_words < MIN_WORDS_PER_SEGMENT and merged:
            prev = merged[-1]
            prev_words = len(prev["text"].split())
            gap = current["start"] - prev["end"]
            if prev_words + current_words <= max_words and gap <= max_gap:
                merged[-1] = _combine_segments(prev, current)
                index += 1
                continue

        merged.append(current)
        index += 1

    return merged


def build_canonical_segments(text: str, words: list, max_words: int = MAX_WORDS_PER_SEGMENT) -> list:
    normalized_words = [_normalize_word(word) for word in words]
    token_gaps = _compute_token_gaps(text, words, normalized_words)

    sentence_pairs = split_sentences(text, token_gaps)
    segment_texts: list[str] = []
    for sentence, sent_gaps in sentence_pairs:
        segment_texts.extend(split_until_valid(sentence, max_words, sent_gaps))

    segments: list[dict] = []
    cursor = 0

    for segment_text in segment_texts:
        segment_tokens = _tokenize(segment_text)
        word_indexes = _match_segment_words(segment_tokens, normalized_words, cursor)
        if not word_indexes:
            word_indexes = _fallback_word_indexes(words, cursor, len(segment_tokens))
            if word_indexes:
                logger.warning("Falling back to nearest word timestamps for segment: %s", segment_text)

        if word_indexes:
            matched_words = [words[index].copy() for index in range(word_indexes[0], word_indexes[-1] + 1)]
            seg_start = matched_words[0]["start"]
            seg_end = max(seg_start, matched_words[-1]["end"])
            if segments and seg_start < segments[-1]["end"]:
                seg_start = min(seg_end, segments[-1]["end"])
                matched_words[0]["start"] = min(matched_words[0]["end"], seg_start)
            cursor = word_indexes[-1] + 1
        else:
            matched_words = []
            seg_start = segments[-1]["end"] if segments else 0.0
            seg_end = seg_start

        segments.append({
            "start": seg_start,
            "end": seg_end,
            "text": segment_text,
            "words": matched_words,
        })

    segments = _merge_short_segments(segments, max_words, MAX_MERGE_GAP_SECONDS)
    logger.info("Built %s canonical segments from transcript text.", len(segments))
    return segments
