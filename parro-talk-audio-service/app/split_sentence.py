"""
split_sentence.py

Splits transcripts into sentences and over-long sentences into natural,
dictation-safe segments using audio pause gaps + spaCy syntactic boundaries.
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from typing import Optional

from app.logging_config import logger

MAX_WORDS_PER_SEGMENT = 18
MIN_SPLIT_SIDE_WORDS = 5
STRONG_PAUSE_SPLIT_SECONDS = 1.0

SEARCH_WINDOW_MARGIN = 7

# Scoring weights
WEIGHT_AUDIO_STRONG_PAUSE = 110   # >= 0.50s
WEIGHT_AUDIO_MEDIUM_PAUSE = 70    # >= 0.25s
WEIGHT_AUDIO_LIGHT_PAUSE = 30     # >= 0.15s
WEIGHT_HARD_BREAK = 120           # . ! ?
WEIGHT_SOFT_BREAK = 95            # , ; : — –
WEIGHT_MULTI_WORD_MARKER = 85
WEIGHT_SPACY_CLAUSE = 80
WEIGHT_FALLBACK_CONJUNCTION = 60
PROXIMITY_WEIGHT = 10

PENALTY_NOUN_CHUNK = -120
PENALTY_BOUND_DEP = -110
PENALTY_DET_ADP_TO = -100

BREAK_CONJUNCTIONS = {
    "and", "or", "but", "so", "because", "although", "though", "while", "since",
    "unless", "until", "when", "whenever", "where", "whereas", "whether", "which",
    "who", "whom", "whose", "however", "therefore", "meanwhile", "consequently",
    "furthermore", "moreover", "nevertheless", "nonetheless", "otherwise", "still",
    "thus", "yet", "finally", "eventually", "actually",
    "for example", "for instance", "in addition", "in conclusion", "in summary", "in short",
    "as a result", "as a consequence", "at last", "at first", "at least", "at most",
    "by the way", "in any case", "in any event", "in fact", "in other words", "in the meantime",
    "instead", "on the contrary", "on the other hand",
}

DETERMINERS = {
    "the", "a", "an", "this", "that", "these", "those",
    "my", "your", "his", "her", "its", "our", "their",
}

PREPOSITIONS = {
    "to", "for", "of", "in", "on", "at", "by", "with", "from", "into", "onto",
    "over", "under", "about", "after", "before", "between", "through",
}

COMMON_PHRASAL_PARTICLES = {
    "up", "down", "off", "out", "away", "back", "over", "around", "apart",
    "together", "through", "along",
}

_ABBREVIATIONS = {
    "mr.", "mrs.", "ms.", "dr.", "prof.", "sr.", "jr.", "st.",
    "u.s.", "u.k.", "e.g.", "i.e.", "etc.", "vs.", "a.m.", "p.m.",
}

_HARD_BREAK_RE = re.compile(r"[.!?][\"')\]]*$")
_SOFT_BREAK_RE = re.compile(r"[,;:\u2014\u2013][\"')\]]*$")

_NLP = None
_NLP_LOAD_ATTEMPTED = False


def _get_nlp():
    global _NLP, _NLP_LOAD_ATTEMPTED
    if _NLP_LOAD_ATTEMPTED:
        return _NLP
    _NLP_LOAD_ATTEMPTED = True
    try:
        import spacy

        _NLP = spacy.load("en_core_web_sm", disable=["ner", "lemmatizer"])
    except Exception as exc:
        logger.warning("spaCy en_core_web_sm unavailable, falling back to rule-based splitting: %s", exc)
        _NLP = None
    return _NLP


def _clean_token(token: str) -> str:
    return token.lower().strip().strip("\"'.,!?;:()[]{}")


def _break_kind(token: str) -> Optional[str]:
    stripped = token.strip()
    if _HARD_BREAK_RE.search(stripped):
        return "hard"
    if _SOFT_BREAK_RE.search(stripped):
        return "soft"
    return None


@dataclass(frozen=True)
class _MarkerIndex:
    by_length: dict[int, dict[tuple[str, ...], int]]
    max_length: int

    @classmethod
    def build(cls, markers: set[str]) -> "_MarkerIndex":
        by_length: dict[int, dict[tuple[str, ...], int]] = {}
        for phrase in markers:
            words = tuple(phrase.lower().split())
            weight = WEIGHT_MULTI_WORD_MARKER if len(words) > 1 else WEIGHT_FALLBACK_CONJUNCTION
            by_length.setdefault(len(words), {})[words] = weight
        max_length = max(by_length) if by_length else 0
        return cls(by_length=by_length, max_length=max_length)

    def match_at(self, tokens: list[str], index: int, end: int) -> Optional[tuple[int, int]]:
        limit = min(self.max_length, end - index)
        for length in range(limit, 0, -1):
            phrase = tuple(_clean_token(t) for t in tokens[index:index + length])
            weight = self.by_length.get(length, {}).get(phrase)
            if weight is not None:
                return weight, length
        return None


_MARKER_INDEX = _MarkerIndex.build(BREAK_CONJUNCTIONS)


@dataclass(frozen=True)
class _SpacyAlignment:
    doc: object
    ws_first_spacy: list[int]
    ws_last_non_punct: list[int]
    ws_first_non_punct: list[int]
    chunk_interior: frozenset[int]


def _align_tokens_to_spacy(tokens: list[str]) -> Optional[_SpacyAlignment]:
    nlp = _get_nlp()
    if nlp is None or not tokens:
        return None

    joined = " ".join(tokens)
    doc = nlp(joined)
    if len(doc) == 0:
        return None

    ws_spans: list[tuple[int, int]] = []
    pos = 0
    for tok in tokens:
        start_c = pos
        end_c = pos + len(tok)
        ws_spans.append((start_c, end_c))
        pos = end_c + 1

    ws_first_spacy: list[int] = []
    ws_last_non_punct: list[int] = []
    ws_first_non_punct: list[int] = []

    spacy_idx = 0
    num_spacy = len(doc)
    for start_c, end_c in ws_spans:
        while spacy_idx < num_spacy and doc[spacy_idx].idx + len(doc[spacy_idx].text) <= start_c:
            spacy_idx += 1

        group: list[int] = []
        scan = spacy_idx
        while scan < num_spacy and doc[scan].idx < end_c:
            group.append(scan)
            scan += 1

        if not group:
            fallback_idx = min(spacy_idx, num_spacy - 1)
            group = [fallback_idx]

        non_punct = [idx for idx in group if not doc[idx].is_punct]
        ws_first_spacy.append(group[0])
        ws_first_non_punct.append(non_punct[0] if non_punct else group[0])
        ws_last_non_punct.append(non_punct[-1] if non_punct else group[-1])

    chunk_interior: set[int] = set()
    for chunk in doc.noun_chunks:
        for tok_idx in range(chunk.start + 1, chunk.end):
            chunk_interior.add(tok_idx)

    return _SpacyAlignment(
        doc=doc,
        ws_first_spacy=ws_first_spacy,
        ws_last_non_punct=ws_last_non_punct,
        ws_first_non_punct=ws_first_non_punct,
        chunk_interior=frozenset(chunk_interior),
    )


def _split_slice_on_strong_pauses(
    tokens: list[str],
    gaps: Optional[list[float]],
) -> list[tuple[str, Optional[list[float]]]]:
    if not tokens:
        return []
    if gaps is None or len(tokens) < MIN_SPLIT_SIDE_WORDS * 2:
        return [(" ".join(tokens), gaps)]

    results: list[tuple[str, Optional[list[float]]]] = []
    start = 0
    n = len(tokens)
    while n - start >= MIN_SPLIT_SIDE_WORDS * 2:
        split_at = None
        for k in range(start + MIN_SPLIT_SIDE_WORDS - 1, n - MIN_SPLIT_SIDE_WORDS):
            if gaps[k] >= STRONG_PAUSE_SPLIT_SECONDS:
                split_at = k + 1
                break
        if split_at is None:
            break
        results.append((" ".join(tokens[start:split_at]), gaps[start:split_at]))
        start = split_at

    results.append((" ".join(tokens[start:]), gaps[start:]))
    return results


def _split_sentences_regex(tokens: list[str]) -> list[tuple[int, int]]:
    ranges: list[tuple[int, int]] = []
    start = 0
    for idx, tok in enumerate(tokens):
        if _HARD_BREAK_RE.search(tok):
            lowered = tok.lower().strip("\"'()[]")
            if lowered in _ABBREVIATIONS:
                continue
            if re.match(r"^[a-z]\.$", lowered):
                continue
            if re.match(r"^\d+\.\d+\.?$", lowered):
                continue
            ranges.append((start, idx + 1))
            start = idx + 1
    if start < len(tokens):
        ranges.append((start, len(tokens)))
    return ranges


def split_sentences(
    text: str,
    token_gaps: Optional[list[float]] = None,
) -> list[tuple[str, Optional[list[float]]]]:
    tokens = text.split()
    if not tokens:
        return []

    if token_gaps is not None and len(token_gaps) != len(tokens):
        token_gaps = None

    alignment = _align_tokens_to_spacy(tokens)
    sentence_ranges: list[tuple[int, int]] = []

    if alignment is not None:
        doc = alignment.doc
        sents = list(doc.sents)
        if sents:
            sent_idx = 0
            cur_start = 0
            for ws_idx, spacy_tok_idx in enumerate(alignment.ws_first_spacy):
                while sent_idx + 1 < len(sents) and spacy_tok_idx >= sents[sent_idx].end:
                    if ws_idx > cur_start:
                        sentence_ranges.append((cur_start, ws_idx))
                        cur_start = ws_idx
                    sent_idx += 1
            if cur_start < len(tokens):
                sentence_ranges.append((cur_start, len(tokens)))
        else:
            sentence_ranges = [(0, len(tokens))]
    else:
        sentence_ranges = _split_sentences_regex(tokens)

    output: list[tuple[str, Optional[list[float]]]] = []
    for s_start, s_end in sentence_ranges:
        sub_tokens = tokens[s_start:s_end]
        sub_gaps = token_gaps[s_start:s_end] if token_gaps is not None else None
        output.extend(_split_slice_on_strong_pauses(sub_tokens, sub_gaps))

    return output


@dataclass(frozen=True)
class SplitCandidate:
    index: int
    score: float
    reason: str


def _spacy_boundary_score(alignment: _SpacyAlignment, index: int) -> tuple[float, list[str]]:
    doc = alignment.doc
    left_tok = doc[alignment.ws_last_non_punct[index - 1]]
    right_tok = doc[alignment.ws_first_non_punct[index]]
    right_spacy_start = alignment.ws_first_spacy[index]

    delta = 0.0
    reasons: list[str] = []

    is_clause = (
        right_tok.dep_ in {"advcl", "relcl", "ccomp", "xcomp", "parataxis"}
        or right_tok.pos_ == "SCONJ"
        or (
            right_tok.pos_ == "CCONJ"
            and (
                right_tok.head.pos_ in {"VERB", "AUX"}
                or any(
                    child.pos_ in {"VERB", "AUX"} or child.dep_ in {"conj", "advcl", "ccomp", "xcomp"}
                    for child in right_tok.head.children
                )
            )
        )
        or (right_tok.dep_ == "conj" and right_tok.pos_ in {"VERB", "AUX"})
    )
    if is_clause:
        delta += WEIGHT_SPACY_CLAUSE
        reasons.append("spacy-clause")

    if right_spacy_start in alignment.chunk_interior:
        delta += PENALTY_NOUN_CHUNK
        reasons.append("noun-chunk-penalty")

    bound_deps = {"aux", "auxpass", "prt", "neg", "compound", "flat", "fixed"}
    if (
        (left_tok.dep_ in bound_deps and left_tok.head == right_tok)
        or (right_tok.dep_ in bound_deps and right_tok.head == left_tok)
        or left_tok.dep_ in {"aux", "auxpass", "compound", "flat", "fixed"}
        or right_tok.dep_ in {"prt", "flat", "fixed"}
    ):
        delta += PENALTY_BOUND_DEP
        reasons.append("bound-dep-penalty")

    if left_tok.pos_ in {"DET", "ADP"} or (left_tok.lower_ == "to" and left_tok.pos_ == "PART"):
        delta += PENALTY_DET_ADP_TO
        reasons.append("det-adp-penalty")

    return delta, reasons


def _fallback_penalty(tokens: list[str], index: int) -> float:
    left = _clean_token(tokens[index - 1])
    right = _clean_token(tokens[index])
    penalty = 0.0
    if left in DETERMINERS or left == "to":
        penalty += PENALTY_DET_ADP_TO
    if left in PREPOSITIONS:
        penalty -= 80.0
    if right in COMMON_PHRASAL_PARTICLES:
        penalty -= 80.0
    return penalty


def score_split_candidate(
    tokens: list[str],
    index: int,
    end: int,
    target: int,
    token_gaps: Optional[list[float]] = None,
    alignment: Optional[_SpacyAlignment] = None,
) -> SplitCandidate:
    score = 0.0
    reasons: list[str] = []

    if token_gaps is not None and 0 <= index - 1 < len(token_gaps):
        gap = token_gaps[index - 1]
        if gap >= 0.5:
            score += WEIGHT_AUDIO_STRONG_PAUSE
            reasons.append("pause-strong")
        elif gap >= 0.25:
            score += WEIGHT_AUDIO_MEDIUM_PAUSE
            reasons.append("pause-medium")
        elif gap >= 0.15:
            score += WEIGHT_AUDIO_LIGHT_PAUSE
            reasons.append("pause-light")

    break_kind = _break_kind(tokens[index - 1])
    if break_kind == "hard":
        score += WEIGHT_HARD_BREAK
        reasons.append("hard-break")
    elif break_kind == "soft":
        score += WEIGHT_SOFT_BREAK
        reasons.append("soft-break")

    marker = _MARKER_INDEX.match_at(tokens, index, end)
    if marker is not None:
        weight, length = marker
        if length > 1:
            score += WEIGHT_MULTI_WORD_MARKER
            reasons.append("multi-marker")
        elif alignment is None:
            score += weight
            reasons.append("marker")

    if alignment is not None:
        spacy_delta, spacy_reasons = _spacy_boundary_score(alignment, index)
        score += spacy_delta
        reasons.extend(spacy_reasons)
    else:
        penalty = _fallback_penalty(tokens, index)
        if penalty:
            score += penalty
            reasons.append("fallback-penalty")

    score += max(0, PROXIMITY_WEIGHT - abs(index - target))

    if not reasons:
        reasons.append("fallback")

    return SplitCandidate(index=index, score=score, reason="+".join(reasons))


def _blocked_interior_positions(tokens: list[str], lo: int, hi: int, end: int) -> set[int]:
    blocked: set[int] = set()
    if _MARKER_INDEX.max_length <= 1:
        return blocked
    scan_start = max(0, lo - (_MARKER_INDEX.max_length - 1))
    for p in range(scan_start, hi + 1):
        match = _MARKER_INDEX.match_at(tokens, p, end)
        if match is None:
            continue
        _weight, length = match
        if length > 1:
            for interior in range(p + 1, p + length):
                if lo <= interior <= hi:
                    blocked.add(interior)
    return blocked


def collect_split_candidates(
    tokens: list[str],
    start: int,
    end: int,
    max_words: int = MAX_WORDS_PER_SEGMENT,
    token_gaps: Optional[list[float]] = None,
    alignment: Optional[_SpacyAlignment] = None,
) -> list[SplitCandidate]:
    piece_len = end - start
    if piece_len <= 32:
        target = max(start + MIN_SPLIT_SIDE_WORDS, min(start + max_words, start + piece_len // 2))
    else:
        target = start + 15

    lo = max(start + MIN_SPLIT_SIDE_WORDS, target - SEARCH_WINDOW_MARGIN)
    hi = min(end - MIN_SPLIT_SIDE_WORDS, target + SEARCH_WINDOW_MARGIN)
    if lo > hi:
        lo, hi = start + MIN_SPLIT_SIDE_WORDS, end - MIN_SPLIT_SIDE_WORDS
    if lo > hi:
        return []

    blocked = _blocked_interior_positions(tokens, lo, hi, end)
    candidates = [
        score_split_candidate(tokens, i, end, target, token_gaps, alignment)
        for i in range(lo, hi + 1)
        if i not in blocked
    ]
    if candidates:
        return candidates

    lo, hi = start + MIN_SPLIT_SIDE_WORDS, end - MIN_SPLIT_SIDE_WORDS
    if lo > hi:
        return []
    blocked = _blocked_interior_positions(tokens, lo, hi, end)
    return [
        score_split_candidate(tokens, i, end, target, token_gaps, alignment)
        for i in range(lo, hi + 1)
        if i not in blocked
    ]


def find_best_split_index(
    tokens: list[str],
    start: int,
    end: int,
    max_words: int = MAX_WORDS_PER_SEGMENT,
    token_gaps: Optional[list[float]] = None,
    alignment: Optional[_SpacyAlignment] = None,
) -> Optional[int]:
    candidates = collect_split_candidates(tokens, start, end, max_words, token_gaps, alignment)
    if not candidates:
        return None
    return max(candidates, key=lambda c: c.score).index


def _split_once(
    tokens: list[str],
    start: int,
    end: int,
    max_words: int,
    token_gaps: Optional[list[float]] = None,
    alignment: Optional[_SpacyAlignment] = None,
) -> list[tuple[int, int]]:
    if end - start <= max_words:
        return [(start, end)]
    index = find_best_split_index(tokens, start, end, max_words, token_gaps, alignment)
    if index is None:
        return [(start, end)]
    return [(start, index), (index, end)]


def split_sentence(
    sentence: str,
    max_words: int = MAX_WORDS_PER_SEGMENT,
    token_gaps: Optional[list[float]] = None,
) -> list[str]:
    tokens = sentence.split()
    alignment = _align_tokens_to_spacy(tokens)
    ranges = _split_once(tokens, 0, len(tokens), max_words, token_gaps, alignment)
    if len(ranges) == 1:
        return [sentence]
    return [" ".join(tokens[s:e]).strip() for s, e in ranges]


def split_until_valid(
    sentence: str,
    max_words: int = MAX_WORDS_PER_SEGMENT,
    token_gaps: Optional[list[float]] = None,
) -> list[str]:
    tokens = sentence.split()
    if not tokens:
        return []
    if len(tokens) <= max_words:
        return [sentence]

    if token_gaps is not None and len(token_gaps) != len(tokens):
        token_gaps = None

    alignment = _align_tokens_to_spacy(tokens)

    result: list[str] = []
    stack: list[tuple[int, int]] = [(0, len(tokens))]
    while stack:
        start, end = stack.pop()
        ranges = _split_once(tokens, start, end, max_words, token_gaps, alignment)
        if len(ranges) == 1:
            result.append(" ".join(tokens[start:end]).strip())
            continue
        left, right = ranges
        stack.append(right)
        stack.append(left)

    return result
