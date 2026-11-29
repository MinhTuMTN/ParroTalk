from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass
class CrawledPronunciation:
    accent: str
    ipa: str = ""
    audio_url: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "accent": self.accent,
            "ipa": self.ipa,
            "audioUrl": self.audio_url,
        }


@dataclass
class WordForm:
    word: str
    part_of_speech: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "word": self.word,
            "partOfSpeech": self.part_of_speech,
        }


@dataclass
class CrawledSense:
    part_of_speech: str = ""
    cefr_level: str = ""
    definition_en: str = ""
    definition_vi: str = ""
    example_en: str = ""
    examples_en: list[str] = field(default_factory=list)
    example_vi: str = ""
    synonyms: list[str] = field(default_factory=list)
    antonyms: list[str] = field(default_factory=list)
    collocations: list[str] = field(default_factory=list)
    topic: str = ""
    source: str = "OXFORD_CRAWLER"

    def to_dict(self) -> dict[str, Any]:
        return {
            "partOfSpeech": self.part_of_speech,
            "cefrLevel": self.cefr_level,
            "definitionEn": self.definition_en,
            "definitionVi": self.definition_vi,
            "exampleEn": self.example_en,
            "examplesEn": self.examples_en if self.examples_en else ([self.example_en] if self.example_en else []),
            "exampleVi": self.example_vi,
            "synonyms": self.synonyms,
            "antonyms": self.antonyms,
            "collocations": self.collocations,
            "topic": self.topic,
            "source": self.source,
        }


@dataclass
class CrawledIdiomOrPhrasalVerb:
    phrase: str
    definition_en: str = ""
    definition_vi: str = ""
    example_en: str = ""
    example_vi: str = ""
    source: str = "OXFORD_CRAWLER"

    def to_dict(self) -> dict[str, Any]:
        return {
            "phrase": self.phrase,
            "definitionEn": self.definition_en,
            "definitionVi": self.definition_vi,
            "exampleEn": self.example_en,
            "exampleVi": self.example_vi,
            "source": self.source,
        }


@dataclass
class MwSenseSynAntGroup:
    part_of_speech: str = ""
    sense_definition: str = ""
    example_en: str = ""
    synonyms: list[str] = field(default_factory=list)
    antonyms: list[str] = field(default_factory=list)
    related_words: list[str] = field(default_factory=list)

    def to_dict(self) -> dict[str, Any]:
        return {
            "partOfSpeech": self.part_of_speech,
            "senseDefinition": self.sense_definition,
            "exampleEn": self.example_en,
            "synonyms": self.synonyms,
            "antonyms": self.antonyms,
            "relatedWords": self.related_words,
        }


@dataclass
class OxfordEntryData:
    word: str
    pronunciations: list[CrawledPronunciation] = field(default_factory=list)
    word_forms: list[Any] = field(default_factory=list)
    senses: list[CrawledSense] = field(default_factory=list)
    idioms: list[CrawledIdiomOrPhrasalVerb] = field(default_factory=list)
    phrasal_verbs: list[CrawledIdiomOrPhrasalVerb] = field(default_factory=list)


@dataclass
class MwDictionaryData:
    word: str
    word_forms: list[str] = field(default_factory=list)
    word_form_pos: dict[str, str] = field(default_factory=dict)
    pronunciations: list[CrawledPronunciation] = field(default_factory=list)
    senses: list[CrawledSense] = field(default_factory=list)
    idioms: list[CrawledIdiomOrPhrasalVerb] = field(default_factory=list)
    phrasal_verbs: list[CrawledIdiomOrPhrasalVerb] = field(default_factory=list)


@dataclass
class MergedCrawlPayload:
    word: str
    pronunciations: list[CrawledPronunciation] = field(default_factory=list)
    word_forms: list[Any] = field(default_factory=list)
    word_form_pos: dict[str, str] = field(default_factory=dict)
    senses: list[CrawledSense] = field(default_factory=list)
    mw_sense_syn_ant_groups: list[MwSenseSynAntGroup] = field(default_factory=list)
    idioms: list[CrawledIdiomOrPhrasalVerb] = field(default_factory=list)
    phrasal_verbs: list[CrawledIdiomOrPhrasalVerb] = field(default_factory=list)

    def to_dict(self) -> dict[str, Any]:
        serialized_word_forms = []
        for wf in self.word_forms:
            if isinstance(wf, dict):
                item = dict(wf)
                w_key = str(item.get("word", "")).strip().lower()
                if not (item.get("partOfSpeech") or item.get("part_of_speech")) and w_key in self.word_form_pos:
                    item["partOfSpeech"] = self.word_form_pos[w_key]
                serialized_word_forms.append(item)
            elif hasattr(wf, "to_dict"):
                item = wf.to_dict()
                w_key = str(item.get("word", "")).strip().lower()
                if not item.get("partOfSpeech") and w_key in self.word_form_pos:
                    item["partOfSpeech"] = self.word_form_pos[w_key]
                serialized_word_forms.append(item)
            elif isinstance(wf, str):
                serialized_word_forms.append(
                    {"word": wf, "partOfSpeech": self.word_form_pos.get(wf.strip().lower(), "")}
                )
            else:
                serialized_word_forms.append(wf)

        return {
            "word": self.word,
            "pronunciations": [p.to_dict() for p in self.pronunciations],
            "wordForms": serialized_word_forms,
            "senses": [s.to_dict() for s in self.senses],
            "mwSenseSynAntGroups": [g.to_dict() for g in self.mw_sense_syn_ant_groups],
            "idioms": [i.to_dict() for i in self.idioms],
            "phrasalVerbs": [pv.to_dict() for pv in self.phrasal_verbs],
        }


@dataclass
class CrawlJobResult:
    word: str
    status: str  # "SUCCESS" | "NOT_FOUND" | "FAILED"
    data_source: str  # "OXFORD_MW_HYBRID" | "OXFORD_CRAWLER" | "MERRIAM_WEBSTER_API" | "NOT_FOUND"
    payload: MergedCrawlPayload
    error: str | None = None

    def to_message_dict(
        self,
        job_id: str | None = None,
        list_id: str | None = None,
        list_item_id: str | None = None,
        user_id: str | None = None,
    ) -> dict[str, Any]:
        return {
            "jobId": job_id,
            "listId": list_id,
            "listItemId": list_item_id,
            "userId": user_id,
            "word": self.word,
            "status": self.status,
            "dataSource": self.data_source,
            "error": self.error,
            "payload": self.payload.to_dict(),
        }

