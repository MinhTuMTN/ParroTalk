from __future__ import annotations

import logging

from app.config import DATAMUSE_API_URL, DATAMUSE_TIMEOUT_SECONDS
from app.http_client import get_pooled_client

logger = logging.getLogger(__name__)

POS_MAP = {
    "noun": "n",
    "verb": "v",
    "adjective": "adj",
    "adj": "adj",
    "adverb": "adv",
    "adv": "adv",
}

TAG_TO_POS = {
    "n": "noun",
    "v": "verb",
    "adj": "adjective",
    "adv": "adverb",
}

_DIRECT_SUFFIXES = frozenset({
    "", "s", "es", "ed", "d", "ing", "er", "ers", "est", "ly", "ness",
    "ment", "ments", "tion", "sion", "ation", "ity", "ities", "ive", "ively",
    "al", "ally", "ic", "ical", "ous", "ful", "less", "able", "ible",
    "ize", "ise", "ized", "ised", "y", "ily", "ship", "ist", "ism",
    "ory", "ary", "en", "ance", "ence", "ancy", "ency",
})

_ALTERNATION_SUFFIXES = frozenset({
    "e", "y", "t", "te", "ce", "cy", "cies", "ies", "ied", "ier", "iest",
    "ing", "ed", "er", "ers", "es", "s", "ly", "ily", "ity", "ities",
    "ive", "ively", "ion", "ation", "ical", "ic", "al", "ally", "ous",
    "able", "ible", "ment", "ness", "ize", "ise", "ance", "ence",
})


def _matches_pos(tags: list[str], target_pos: str) -> bool:
    if not target_pos:
        return True
    expected_tag = POS_MAP.get(target_pos.lower(), target_pos.lower())
    return expected_tag in tags


def _is_plausible_word_form(base_word: str, candidate: str) -> bool:
    """Filter Datamuse prefix matches to plausible inflections/derivations, avoiding unrelated neighbors."""
    base = base_word.strip().lower()
    cand = candidate.strip().lower()
    if not base or not cand:
        return False
    if " " in cand and " " not in base:
        return False
    if "-" in cand and "-" not in base:
        return False
    if cand == base:
        return True
    if cand.startswith(base):
        tail = cand[len(base):]
        if tail in _DIRECT_SUFFIXES:
            return True
        # Consonant doubling (e.g., run -> running, stop -> stopped)
        if len(tail) >= 2 and tail[0] == base[-1] and tail[1:] in {"ing", "ed", "er", "est", "y"}:
            return True
        return False

    if len(base) < 5:
        return False

    # Check longest shared stem prefix against known morphological alternations (e.g. resilient <-> resilience)
    shared = 0
    max_len = min(len(base), len(cand))
    while shared < max_len and base[shared] == cand[shared]:
        shared += 1
    if shared < max(4, len(base) - 3):
        return False

    base_tail = base[shared:]
    cand_tail = cand[shared:]
    return base_tail in _ALTERNATION_SUFFIXES and cand_tail in _ALTERNATION_SUFFIXES


class DatamuseClient:
    def __init__(self, base_url: str = DATAMUSE_API_URL, timeout: float = DATAMUSE_TIMEOUT_SECONDS) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout = min(timeout, 3.0)

    def fetch_synonyms(self, word: str, part_of_speech: str = "", limit: int = 10) -> list[str]:
        clean_word = word.strip().lower()
        if not clean_word:
            return []

        synonyms: list[str] = []
        try:
            client = get_pooled_client(self.timeout)
            resp = client.get(self.base_url, params={"rel_syn": clean_word, "md": "p"})
            if resp.status_code == 200:
                for item in resp.json():
                    w = item.get("word", "").strip()
                    tags = item.get("tags", [])
                    if w and w != clean_word and _matches_pos(tags, part_of_speech):
                        if w not in synonyms:
                            synonyms.append(w)
                    if len(synonyms) >= limit:
                        break

            # If needed, fallback to ml (means like)
            if len(synonyms) < 5:
                resp_ml = client.get(self.base_url, params={"ml": clean_word, "md": "p"})
                if resp_ml.status_code == 200:
                    for item in resp_ml.json():
                        w = item.get("word", "").strip()
                        tags = item.get("tags", [])
                        if w and w != clean_word and _matches_pos(tags, part_of_speech):
                            if w not in synonyms:
                                synonyms.append(w)
                        if len(synonyms) >= limit:
                            break
        except Exception as exc:
            logger.warning("Datamuse fetch_synonyms failed for '%s': %s", clean_word, exc)

        return synonyms[:limit]

    def fetch_antonyms(self, word: str, part_of_speech: str = "", limit: int = 5) -> list[str]:
        clean_word = word.strip().lower()
        if not clean_word:
            return []

        antonyms: list[str] = []
        try:
            client = get_pooled_client(self.timeout)
            resp = client.get(self.base_url, params={"rel_ant": clean_word, "md": "p"})
            if resp.status_code == 200:
                for item in resp.json():
                    w = item.get("word", "").strip()
                    tags = item.get("tags", [])
                    if w and w != clean_word and _matches_pos(tags, part_of_speech):
                        if w not in antonyms:
                            antonyms.append(w)
                    if len(antonyms) >= limit:
                        break
        except Exception as exc:
            logger.warning("Datamuse fetch_antonyms failed for '%s': %s", clean_word, exc)

        return antonyms[:limit]

    def fetch_word_forms(self, word: str) -> list[dict[str, str]]:
        clean_word = word.strip().lower()
        if not clean_word or len(clean_word) < 3:
            return []

        prefix_len = max(3, len(clean_word) - 2)
        prefix = clean_word[:prefix_len]
        pattern = f"{prefix}*"

        word_forms: list[dict[str, str]] = []
        seen_words: set[str] = set()

        try:
            client = get_pooled_client(self.timeout)
            resp = client.get(self.base_url, params={"sp": pattern, "md": "p"})
            if resp.status_code == 200:
                for item in resp.json():
                    w = item.get("word", "").strip()
                    w_lower = w.lower()
                    tags = item.get("tags", [])
                    if not w or w_lower in seen_words or not _is_plausible_word_form(clean_word, w):
                        continue

                    pos = ""
                    for tag in tags:
                        if tag in TAG_TO_POS:
                            pos = TAG_TO_POS[tag]
                            break

                    if pos:
                        seen_words.add(w_lower)
                        word_forms.append({"word": w, "partOfSpeech": pos})
                    if len(word_forms) >= 8:
                        break
        except Exception as exc:
            logger.warning("Datamuse fetch_word_forms failed for '%s': %s", clean_word, exc)

        return word_forms
