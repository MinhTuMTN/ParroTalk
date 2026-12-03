from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
import logging
import threading
from typing import Any

from app.datamuse_client import DatamuseClient
from app.merriam_webster_client import fetch_merriam_webster_data
from app.models import (
    CrawlJobResult,
    MergedCrawlPayload,
    MwDictionaryData,
    MwSenseSynAntGroup,
    OxfordEntryData,
    WordForm,
)
from app.oxford_scraper import fetch_oxford_word

logger = logging.getLogger(__name__)


def _extract_word_form_meta(wf: Any) -> tuple[str, str]:
    """Extract (word, part_of_speech) from WordForm, dict, or string."""
    if isinstance(wf, str):
        return wf.strip(), ""
    if isinstance(wf, dict):
        word = str(wf.get("word", "")).strip()
        pos = str(wf.get("partOfSpeech") or wf.get("part_of_speech") or "").strip()
        return word, pos
    word = str(getattr(wf, "word", "")).strip()
    pos = str(getattr(wf, "part_of_speech", "")).strip()
    return word, pos


def _merge_word_forms(oxford_forms: list[Any], mw_forms: list[Any]) -> list[Any]:
    """Merge Oxford/Datamuse and MW word forms with case-insensitive dedup, preferring non-empty POS."""
    merged: list[Any] = []
    seen_idx: dict[str, int] = {}
    for wf in [*oxford_forms, *mw_forms]:
        word, pos = _extract_word_form_meta(wf)
        if not word:
            continue
        key = word.lower()
        if key not in seen_idx:
            seen_idx[key] = len(merged)
            merged.append(wf)
        else:
            _, existing_pos = _extract_word_form_meta(merged[seen_idx[key]])
            if not existing_pos and pos:
                merged[seen_idx[key]] = wf
    return merged


def merge_crawl_results(
    word: str,
    oxford_data: OxfordEntryData | None,
    mw_thesaurus_groups: list[MwSenseSynAntGroup],
    mw_dict_data: MwDictionaryData | None,
) -> CrawlJobResult:
    clean_word = word.strip()
    has_oxford = oxford_data is not None and bool(
        oxford_data.senses or oxford_data.idioms or oxford_data.phrasal_verbs
    )
    has_mw = bool(mw_thesaurus_groups) or (
        mw_dict_data is not None
        and bool(mw_dict_data.senses or mw_dict_data.idioms or mw_dict_data.phrasal_verbs)
    )

    if not has_oxford and not has_mw:
        return CrawlJobResult(
            word=clean_word,
            status="NOT_FOUND",
            data_source="NOT_FOUND",
            payload=MergedCrawlPayload(word=clean_word),
        )

    if has_oxford and has_mw:
        data_source = "OXFORD_MW_HYBRID"
    elif has_oxford:
        data_source = "OXFORD_CRAWLER"
    else:
        data_source = "MERRIAM_WEBSTER_API"

    pronunciations = list(oxford_data.pronunciations) if oxford_data and oxford_data.pronunciations else (
        list(mw_dict_data.pronunciations) if mw_dict_data else []
    )
    word_forms = _merge_word_forms(
        list(oxford_data.word_forms) if oxford_data and oxford_data.word_forms else [],
        list(mw_dict_data.word_forms) if mw_dict_data and mw_dict_data.word_forms else [],
    )
    word_form_pos = dict(mw_dict_data.word_form_pos) if mw_dict_data else {}

    if has_oxford and oxford_data:
        senses = list(oxford_data.senses)
    elif mw_dict_data and mw_dict_data.senses:
        senses = list(mw_dict_data.senses)
    else:
        senses = []

    idioms = list(oxford_data.idioms) if oxford_data else []
    if mw_dict_data:
        existing_idiom_phrases = {i.phrase.lower() for i in idioms}
        for idm in mw_dict_data.idioms:
            if idm.phrase.lower() not in existing_idiom_phrases:
                idioms.append(idm)
                existing_idiom_phrases.add(idm.phrase.lower())

    phrasal_verbs = list(oxford_data.phrasal_verbs) if oxford_data else []
    if mw_dict_data:
        existing_pv_phrases = {p.phrase.lower() for p in phrasal_verbs}
        for pv in mw_dict_data.phrasal_verbs:
            if pv.phrase.lower() not in existing_pv_phrases:
                phrasal_verbs.append(pv)
                existing_pv_phrases.add(pv.phrase.lower())

    return CrawlJobResult(
        word=oxford_data.word if oxford_data else clean_word,
        status="SUCCESS",
        data_source=data_source,
        payload=MergedCrawlPayload(
            word=oxford_data.word if oxford_data else clean_word,
            pronunciations=pronunciations,
            word_forms=word_forms,
            word_form_pos=word_form_pos,
            senses=senses,
            mw_sense_syn_ant_groups=list(mw_thesaurus_groups or []),
            idioms=idioms,
            phrasal_verbs=phrasal_verbs,
        ),
    )


class CrawlService:
    def __init__(
        self,
        datamuse_client: DatamuseClient | None = None,
    ) -> None:
        self.datamuse_client = datamuse_client or DatamuseClient()
        self._exec_lock = threading.Lock()
        self._executor: ThreadPoolExecutor | None = None

    def _get_executor(self) -> ThreadPoolExecutor:
        with self._exec_lock:
            if self._executor is None:
                self._executor = ThreadPoolExecutor(max_workers=4, thread_name_prefix="crawl-source")
            return self._executor

    def close(self) -> None:
        with self._exec_lock:
            executor = self._executor
            self._executor = None
        if executor is not None:
            executor.shutdown(wait=False)

    def enrich_oxford_data(self, oxford_data: OxfordEntryData) -> OxfordEntryData:
        try:
            datamuse_wf = self.datamuse_client.fetch_word_forms(oxford_data.word)
            if datamuse_wf and not oxford_data.word_forms:
                oxford_data.word_forms = [
                    WordForm(word=item["word"], part_of_speech=item.get("partOfSpeech", ""))
                    for item in datamuse_wf
                    if item.get("word")
                ]
        except Exception as exc:
            logger.warning("Datamuse word forms enrichment failed for '%s': %s", oxford_data.word, exc)
        return oxford_data

    def crawl_word(self, word: str) -> CrawlJobResult:
        executor = self._get_executor()
        oxford_future = executor.submit(fetch_oxford_word, word)
        mw_future = executor.submit(fetch_merriam_webster_data, word)

        oxford_data: OxfordEntryData | None = None
        try:
            oxford_data = oxford_future.result()
        except Exception as exc:
            logger.warning("Oxford crawl failed for '%s': %s", word, exc)

        mw_thesaurus_groups: list[MwSenseSynAntGroup] = []
        mw_dict_data: MwDictionaryData | None = None
        try:
            mw_thesaurus_groups, mw_dict_data = mw_future.result()
        except Exception as exc:
            logger.warning("Merriam-Webster fetch failed for '%s': %s", word, exc)

        # Skip Datamuse fallback if Merriam-Webster already provides curated word forms
        has_mw_word_forms = bool(mw_dict_data and mw_dict_data.word_forms)
        if oxford_data and not oxford_data.word_forms and not has_mw_word_forms:
            oxford_data = self.enrich_oxford_data(oxford_data)

        return merge_crawl_results(word, oxford_data, mw_thesaurus_groups, mw_dict_data)
