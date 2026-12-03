from __future__ import annotations

import re

MAX_WORD_LENGTH = 100
_INVALID_WORD_RE = re.compile(r"[/\\\x00-\x1f\x7f]")


def is_valid_word(word: str) -> bool:
    """Return True if word is non-empty, <= 100 chars, and free of slashes/control chars."""
    return bool(word) and len(word) <= MAX_WORD_LENGTH and not _INVALID_WORD_RE.search(word)


def normalize_and_check_word(raw_word: str | None) -> str | None:
    """Strip whitespace from raw_word and return it when valid, otherwise None."""
    word = (raw_word or "").strip()
    return word if is_valid_word(word) else None
