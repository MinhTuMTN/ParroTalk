from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
import logging
import re
import threading
from typing import Any
import urllib.parse

from app.config import (
    HTTP_TIMEOUT_SECONDS,
    MW_DICTIONARY_API_KEY,
    MW_RETRY_ATTEMPTS,
    MW_THESAURUS_API_KEY,
)
from app.http_client import get_pooled_client, get_with_retries
from app.models import (
    CrawledIdiomOrPhrasalVerb,
    CrawledPronunciation,
    CrawledSense,
    MwDictionaryData,
    MwSenseSynAntGroup,
)

logger = logging.getLogger(__name__)

MW_THESAURUS_URL = "https://www.dictionaryapi.com/api/v3/references/thesaurus/json"
MW_COLLEGIATE_URL = "https://www.dictionaryapi.com/api/v3/references/collegiate/json"
MW_AUDIO_BASE = "https://media.merriam-webster.com/audio/prons/en/us/mp3"

_MW_TAG_RE = re.compile(r"\{[^}]+\}")
_MW_EXEC_LOCK = threading.Lock()
_MW_EXECUTOR: ThreadPoolExecutor | None = None


def _get_mw_executor() -> ThreadPoolExecutor:
    global _MW_EXECUTOR
    with _MW_EXEC_LOCK:
        if _MW_EXECUTOR is None:
            _MW_EXECUTOR = ThreadPoolExecutor(max_workers=4, thread_name_prefix="mw-http")
        return _MW_EXECUTOR


def clean_mw_markup(text: str) -> str:
    if not text:
        return ""
    text = text.replace("{bc}", ": ")
    cleaned = _MW_TAG_RE.sub("", text)
    cleaned = re.sub(r"^:\s*", "", cleaned.strip())
    return " ".join(cleaned.split())


def _build_mw_audio_url(audio_code: str) -> str:
    if not audio_code:
        return ""
    if audio_code.startswith("bix"):
        sub = "bix"
    elif audio_code.startswith("gg"):
        sub = "gg"
    elif not audio_code[0].isalpha():
        sub = "number"
    else:
        sub = audio_code[0]
    return f"{MW_AUDIO_BASE}/{sub}/{audio_code}.mp3"


def _extract_dt_def_and_example(dt_list: list[Any]) -> tuple[str, str]:
    definition = ""
    example = ""
    for item in dt_list or []:
        if not isinstance(item, list) or len(item) < 2:
            continue
        tag, content = item[0], item[1]
        if tag == "text" and isinstance(content, str) and not definition:
            definition = clean_mw_markup(content)
        elif tag == "vis" and isinstance(content, list) and not example:
            for v in content:
                if isinstance(v, dict) and v.get("t"):
                    example = clean_mw_markup(str(v["t"]))
                    break
    return definition, example


def _entry_matches_target(entry: dict[str, Any], target_norm: str) -> bool:
    """Return True if a Merriam-Webster entry matches the target headword (filtering compound entries)."""
    if not target_norm:
        return True
    meta = entry.get("meta") or {}
    meta_id = str(meta.get("id", "")).split(":", 1)[0].strip().lower()
    if meta_id == target_norm:
        return True
    hwi = entry.get("hwi") or {}
    hw = str(hwi.get("hw", "")).replace("*", "").strip().lower()
    if hw == target_norm:
        return True
    # Allow stem matches for single-word entries (e.g. inflected search -> base headword),
    # while excluding multi-word or hyphenated compounds such as "run-in" or "dry run".
    if meta_id and " " not in meta_id and "-" not in meta_id and meta_id[:3] == target_norm[:3]:
        stems = [str(s).replace("*", "").strip().lower() for s in (meta.get("stems") or [])]
        if target_norm in stems:
            return True
    return False


def _select_matching_entries(data: list[Any], target_word: str) -> list[dict[str, Any]]:
    dict_entries = [entry for entry in data if isinstance(entry, dict)]
    if not dict_entries:
        return []
    target_norm = target_word.strip().lower()
    matched = [entry for entry in dict_entries if _entry_matches_target(entry, target_norm)]
    return matched if matched else dict_entries


def _extract_wd_list(
    sublists: Any,
    exclude_lower: set[str] | None = None,
    limit: int = 12,
) -> list[str]:
    """Extract up to `limit` unique words from MW thesaurus word-object sublists."""
    items: list[str] = []
    seen_lower: set[str] = set(exclude_lower) if exclude_lower else set()
    for sublist in sublists or []:
        for w_obj in sublist or []:
            if isinstance(w_obj, dict) and w_obj.get("wd"):
                w = str(w_obj["wd"]).strip()
                w_lower = w.lower()
                if w and w_lower not in seen_lower:
                    items.append(w)
                    seen_lower.add(w_lower)
                    if len(items) >= limit:
                        return items
    return items


def parse_mw_thesaurus_json(data: list[Any], target_word: str) -> list[MwSenseSynAntGroup]:
    if not isinstance(data, list):
        return []

    groups: list[MwSenseSynAntGroup] = []
    for entry in _select_matching_entries(data, target_word):
        pos = str(entry.get("fl", "")).strip().lower()
        for def_block in entry.get("def", []) or []:
            if not isinstance(def_block, dict):
                continue
            for sseq_group in def_block.get("sseq", []) or []:
                for item in sseq_group or []:
                    if not isinstance(item, list) or len(item) < 2 or item[0] != "sense":
                        continue
                    sense_obj = item[1]
                    if not isinstance(sense_obj, dict):
                        continue
                    sense_def, sense_ex = _extract_dt_def_and_example(sense_obj.get("dt", []))

                    syns = _extract_wd_list(sense_obj.get("syn_list"))
                    related = _extract_wd_list(
                        sense_obj.get("sim_list"),
                        exclude_lower={s.lower() for s in syns},
                    )
                    ants = _extract_wd_list(
                        [*(sense_obj.get("opp_list") or []), *(sense_obj.get("ant_list") or [])]
                    )

                    if sense_def or syns or related or ants:
                        groups.append(
                            MwSenseSynAntGroup(
                                part_of_speech=pos,
                                sense_definition=sense_def,
                                example_en=sense_ex,
                                synonyms=syns,
                                antonyms=ants,
                                related_words=related,
                            )
                        )
    return groups


def parse_mw_dictionary_json(data: list[Any], target_word: str) -> MwDictionaryData | None:
    if not isinstance(data, list) or not data:
        return None

    matched_entries = _select_matching_entries(data, target_word)
    if not matched_entries:
        return None

    word_forms: list[str] = []
    word_form_pos: dict[str, str] = {}
    pronunciations: list[CrawledPronunciation] = []
    senses: list[CrawledSense] = []
    idioms: list[CrawledIdiomOrPhrasalVerb] = []
    phrasal_verbs: list[CrawledIdiomOrPhrasalVerb] = []

    for entry in matched_entries:
        pos = str(entry.get("fl", "")).strip().lower()

        meta = entry.get("meta") or {}
        for stem in meta.get("stems", []) or []:
            clean_stem = str(stem).replace("*", "").strip()
            if clean_stem and clean_stem not in word_forms:
                word_forms.append(clean_stem)

        for uro in entry.get("uros", []) or []:
            if isinstance(uro, dict) and uro.get("ure"):
                ure_word = str(uro["ure"]).replace("*", "").strip()
                ure_pos = str(uro.get("fl", "")).strip().lower()
                if ure_word and ure_word not in word_forms:
                    word_forms.append(ure_word)
                if ure_word and ure_pos:
                    word_form_pos.setdefault(ure_word.lower(), ure_pos)

        hwi = entry.get("hwi") or {}
        for pr in hwi.get("prs", []) or []:
            if isinstance(pr, dict):
                ipa = str(pr.get("mw", "")).strip()
                sound_obj = pr.get("sound") or {}
                audio_code = str(sound_obj.get("audio", "")).strip() if isinstance(sound_obj, dict) else ""
                audio_url = _build_mw_audio_url(audio_code)
                if (ipa or audio_url) and not pronunciations:
                    pronunciations.append(
                        CrawledPronunciation(
                            accent="US",
                            ipa=f"/{ipa}/" if ipa and not ipa.startswith("/") else ipa,
                            audio_url=audio_url,
                        )
                    )

        for def_block in entry.get("def", []) or []:
            if not isinstance(def_block, dict):
                continue
            for sseq_group in def_block.get("sseq", []) or []:
                for item in sseq_group or []:
                    if not isinstance(item, list) or len(item) < 2 or item[0] != "sense":
                        continue
                    sense_obj = item[1]
                    if not isinstance(sense_obj, dict):
                        continue
                    sense_def, sense_ex = _extract_dt_def_and_example(sense_obj.get("dt", []))
                    if sense_def:
                        senses.append(
                            CrawledSense(
                                part_of_speech=pos or "noun",
                                cefr_level="",
                                definition_en=sense_def,
                                example_en=sense_ex,
                                source="MERRIAM_WEBSTER_API",
                            )
                        )

        for dro in entry.get("dros", []) or []:
            if not isinstance(dro, dict) or not dro.get("drp"):
                continue
            phrase = str(dro["drp"]).replace("*", "").strip()
            dro_def = ""
            dro_ex = ""
            for def_block in dro.get("def", []) or []:
                for sseq_group in (def_block.get("sseq", []) if isinstance(def_block, dict) else []):
                    for item in sseq_group or []:
                        if isinstance(item, list) and len(item) >= 2 and item[0] == "sense" and isinstance(item[1], dict):
                            dro_def, dro_ex = _extract_dt_def_and_example(item[1].get("dt", []))
                            if dro_def:
                                break
                    if dro_def:
                        break
            if dro_def:
                item_obj = CrawledIdiomOrPhrasalVerb(
                    phrase=phrase,
                    definition_en=dro_def,
                    example_en=dro_ex,
                    source="MERRIAM_WEBSTER_API",
                )
                if len(phrase.split()) == 2:
                    phrasal_verbs.append(item_obj)
                else:
                    idioms.append(item_obj)

    return MwDictionaryData(
        word=target_word.strip(),
        word_forms=word_forms,
        word_form_pos=word_form_pos,
        pronunciations=pronunciations,
        senses=senses,
        idioms=idioms,
        phrasal_verbs=phrasal_verbs,
    )


def _fetch_thesaurus(encoded: str, word: str, t_key: str) -> list[MwSenseSynAntGroup]:
    client = get_pooled_client(HTTP_TIMEOUT_SECONDS)
    try:
        resp = get_with_retries(
            client,
            f"{MW_THESAURUS_URL}/{encoded}",
            params={"key": t_key},
            retries=MW_RETRY_ATTEMPTS,
            backoff_base=0.3,
        )
        if resp.status_code == 200:
            text_content = resp.text.strip()
            if text_content.startswith("[") or text_content.startswith("{"):
                return parse_mw_thesaurus_json(resp.json(), word)
            logger.warning("MW Thesaurus returned non-JSON response for '%s': %s", word, text_content[:150])
        else:
            logger.warning("MW Thesaurus HTTP %s for '%s'", resp.status_code, word)
    except Exception as exc:
        logger.warning("MW Thesaurus fetch failed for '%s': %s", word, exc)
    return []


def _fetch_dictionary(encoded: str, word: str, d_key: str) -> MwDictionaryData | None:
    client = get_pooled_client(HTTP_TIMEOUT_SECONDS)
    try:
        resp = get_with_retries(
            client,
            f"{MW_COLLEGIATE_URL}/{encoded}",
            params={"key": d_key},
            retries=MW_RETRY_ATTEMPTS,
            backoff_base=0.3,
        )
        if resp.status_code == 200:
            text_content = resp.text.strip()
            if text_content.startswith("[") or text_content.startswith("{"):
                return parse_mw_dictionary_json(resp.json(), word)
            logger.warning("MW Dictionary returned non-JSON response for '%s': %s", word, text_content[:150])
        else:
            logger.warning("MW Dictionary HTTP %s for '%s'", resp.status_code, word)
    except Exception as exc:
        logger.warning("MW Dictionary fetch failed for '%s': %s", word, exc)
    return None


def fetch_merriam_webster_data(
    word: str,
    thesaurus_key: str | None = None,
    dictionary_key: str | None = None,
) -> tuple[list[MwSenseSynAntGroup], MwDictionaryData | None]:
    t_key = (thesaurus_key if thesaurus_key is not None else MW_THESAURUS_API_KEY).strip()
    d_key = (dictionary_key if dictionary_key is not None else MW_DICTIONARY_API_KEY).strip()
    encoded = urllib.parse.quote(word.strip().lower(), safe="")

    if t_key and d_key:
        executor = _get_mw_executor()
        thes_future = executor.submit(_fetch_thesaurus, encoded, word, t_key)
        dict_future = executor.submit(_fetch_dictionary, encoded, word, d_key)
        return thes_future.result(), dict_future.result()

    thes_groups = _fetch_thesaurus(encoded, word, t_key) if t_key else []
    dict_data = _fetch_dictionary(encoded, word, d_key) if d_key else None
    return thes_groups, dict_data
