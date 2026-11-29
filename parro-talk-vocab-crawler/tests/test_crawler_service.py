import pytest
from fastapi.testclient import TestClient

from app.oxford_scraper import parse_oxford_html
from app.merriam_webster_client import parse_mw_thesaurus_json, parse_mw_dictionary_json
from app.crawler_service import merge_crawl_results, CrawlService
from main import app


SAMPLE_OXFORD_HTML = """
<!DOCTYPE html>
<html>
<body>
  <div class="entry">
    <div class="top-container">
      <div class="webtop">
        <h1 class="headword">resilient</h1>
        <span class="pos">adjective</span>
        <span class="phonetics">
          <div class="phons_br">
            <div class="sound audio_play_button pron-uk" data-src-mp3="https://www.oxfordlearnersdictionaries.com/media/english/uk_pron/r/res/resil/resilient__gb_1.mp3"></div>
            <span class="phon">/rɪˈzɪliənt/</span>
          </div>
          <div class="phons_n_am">
            <div class="sound audio_play_button pron-us" data-src-mp3="https://www.oxfordlearnersdictionaries.com/media/english/us_pron/r/res/resil/resilient__us_1.mp3"></div>
            <span class="phon">/rɪˈzɪliənt/</span>
          </div>
        </span>
      </div>
    </div>
    <ol class="senses_multiple">
      <li class="sense" cefr="b2">
        <span class="sensetop"><span class="symbols"><a href="#"><span class="ox3000">b2</span></a></span></span>
        <span class="def">able to feel better quickly after something unpleasant such as shock, injury, etc.</span>
        <ul class="examples">
          <li><span class="x">He'll get over it—young people are amazingly resilient.</span></li>
        </ul>
        <div class="xrefs" xt="syn">
          <span class="prefix">synonym</span>
          <a href="#"><span class="xh">tough</span></a>
        </div>
        <div class="xrefs" xt="opp">
          <span class="prefix">opposite</span>
          <a href="#"><span class="xh">fragile</span></a>
        </div>
        <span class="topic-g"><a class="topic" href="#">Personal qualities</a></span>
      </li>
      <li class="sense" cefr="c1">
        <span class="def">able to return to its original shape after being bent, stretched or pressed</span>
        <ul class="examples">
          <li><span class="x">resilient materials</span></li>
        </ul>
      </li>
    </ol>
    <div class="idioms">
      <div class="idm-g">
        <div class="top-container"><span class="idm">bounce back resiliently</span></div>
        <ol class="sense_single">
          <li class="sense">
            <span class="def">to recover quickly from a setback</span>
            <ul class="examples"><li><span class="x">The team bounced back resiliently after the defeat.</span></li></ul>
          </li>
        </ol>
      </div>
    </div>
  </div>
</body>
</html>
"""

SAMPLE_MW_THESAURUS_JSON = [
    {
        "meta": {
            "id": "resilient",
            "stems": ["resilient", "resiliently", "resilience"],
            "syns": [["adaptable", "buoyant", "tough"], ["elastic", "flexible", "springy"]],
            "ants": [["delicate", "fragile", "vulnerable"], ["rigid", "stiff"]],
        },
        "fl": "adjective",
        "def": [
            {
                "sseq": [
                    [
                        [
                            "sense",
                            {
                                "dt": [
                                    ["text", "able to recover rapidly from illness, change, or misfortune"],
                                    ["vis", [{"t": "She is a {it}resilient{/it} athlete."}]]
                                ],
                                "syn_list": [[{"wd": "adaptable"}, {"wd": "buoyant"}, {"wd": "tough"}]],
                                "opp_list": [[{"wd": "delicate"}, {"wd": "fragile"}, {"wd": "vulnerable"}]]
                            }
                        ]
                    ],
                    [
                        [
                            "sense",
                            {
                                "dt": [
                                    ["text", "able to resume an original shape after compression"]
                                ],
                                "syn_list": [[{"wd": "elastic"}, {"wd": "flexible"}, {"wd": "springy"}]],
                                "opp_list": [[{"wd": "rigid"}, {"wd": "stiff"}]]
                            }
                        ]
                    ]
                ]
            }
        ]
    }
]

SAMPLE_MW_DICTIONARY_JSON = [
    {
        "meta": {
            "id": "resilient:1",
            "stems": ["resilient", "resilience", "resiliency", "resiliently"]
        },
        "fl": "adjective",
        "hwi": {
            "hw": "re*sil*ient",
            "prs": [
                {
                    "mw": "ri-ˈzil-yənt",
                    "sound": {"audio": "resili02"}
                }
            ]
        },
        "def": [
            {
                "sseq": [
                    [
                        [
                            "sense",
                            {
                                "dt": [
                                    ["text", "{bc}tending to recover from or adjust easily to misfortune or change"],
                                    ["vis", [{"t": "children are often very {wi}resilient{/wi}"}]]
                                ]
                            }
                        ]
                    ]
                ]
            }
        ],
        "uros": [
            {"ure": "re*sil*ient*ly", "fl": "adverb"},
            {"ure": "re*sil*ience", "fl": "noun"}
        ],
        "dros": [
            {
                "drp": "resilient up",
                "vrs": [{"va": "resilient up"}],
                "def": [
                    {
                        "sseq": [
                            [
                                [
                                    "sense",
                                    {
                                        "dt": [
                                            ["text", "{bc}to become strong again"],
                                            ["vis", [{"t": "They had to resilient up after the storm."}]]
                                        ]
                                    }
                                ]
                            ]
                        ]
                    }
                ]
            }
        ]
    }
]


def test_parse_oxford_html_extracts_senses_cefr_audio_and_idioms():
    result = parse_oxford_html(SAMPLE_OXFORD_HTML, "resilient")
    assert result is not None
    assert result.word == "resilient"
    assert len(result.pronunciations) == 2
    uk_pron = next(p for p in result.pronunciations if p.accent == "UK")
    assert uk_pron.ipa == "/rɪˈzɪliənt/"
    assert uk_pron.audio_url.endswith("resilient__gb_1.mp3")

    assert len(result.senses) == 2
    s1 = result.senses[0]
    assert s1.part_of_speech == "adjective"
    assert s1.cefr_level == "B2"
    assert "able to feel better quickly" in s1.definition_en
    assert "young people are amazingly resilient" in s1.example_en
    assert "tough" in s1.synonyms
    assert "fragile" in s1.antonyms
    assert s1.topic == "Personal qualities"

    s2 = result.senses[1]
    assert s2.cefr_level == "C1"

    assert len(result.idioms) == 1
    assert result.idioms[0].phrase == "bounce back resiliently"
    assert "recover quickly" in result.idioms[0].definition_en


def test_parse_mw_thesaurus_extracts_sense_aligned_synonyms_and_antonyms():
    groups = parse_mw_thesaurus_json(SAMPLE_MW_THESAURUS_JSON, "resilient")
    assert len(groups) == 2
    assert "recover rapidly" in groups[0].sense_definition
    assert "adaptable" in groups[0].synonyms
    assert "fragile" in groups[0].antonyms
    assert "elastic" in groups[1].synonyms
    assert "rigid" in groups[1].antonyms


def test_parse_mw_dictionary_extracts_word_forms_and_fallback_senses():
    mw_dict = parse_mw_dictionary_json(SAMPLE_MW_DICTIONARY_JSON, "resilient")
    assert mw_dict is not None
    assert "resiliently" in mw_dict.word_forms
    assert "resilience" in mw_dict.word_forms
    assert len(mw_dict.senses) == 1
    assert "tending to recover" in mw_dict.senses[0].definition_en
    assert "children are often very resilient" in mw_dict.senses[0].example_en
    assert len(mw_dict.pronunciations) == 1
    assert "resili02.mp3" in mw_dict.pronunciations[0].audio_url


def test_merge_crawl_results_sets_correct_data_source_flags():
    oxford_res = parse_oxford_html(SAMPLE_OXFORD_HTML, "resilient")
    mw_thes = parse_mw_thesaurus_json(SAMPLE_MW_THESAURUS_JSON, "resilient")
    mw_dict = parse_mw_dictionary_json(SAMPLE_MW_DICTIONARY_JSON, "resilient")

    hybrid = merge_crawl_results("resilient", oxford_res, mw_thes, mw_dict)
    assert hybrid.status == "SUCCESS"
    assert hybrid.data_source == "OXFORD_MW_HYBRID"
    assert "resiliently" in hybrid.payload.word_forms
    assert len(hybrid.payload.senses) == 2
    assert len(hybrid.payload.mw_sense_syn_ant_groups) == 2

    oxford_only = merge_crawl_results("resilient", oxford_res, [], None)
    assert oxford_only.data_source == "OXFORD_CRAWLER"

    mw_only = merge_crawl_results("resilient", None, mw_thes, mw_dict)
    assert mw_only.data_source == "MERRIAM_WEBSTER_API"
    assert len(mw_only.payload.senses) == 1

    not_found = merge_crawl_results("nonexistentxyz", None, [], None)
    assert not_found.status == "NOT_FOUND"
    assert not_found.data_source == "NOT_FOUND"


def test_fastapi_health_endpoint(monkeypatch):
    monkeypatch.setenv("DISABLE_RABBITMQ_WORKER", "true")
    with TestClient(app) as client:
        resp = client.get("/health")
        assert resp.status_code == 200
        assert resp.json()["status"] == "ok"


def test_crawl_endpoint_rejects_path_traversal(monkeypatch):
    monkeypatch.setenv("DISABLE_RABBITMQ_WORKER", "true")
    with TestClient(app) as client:
        resp = client.post("/api/v1/crawl", json={"word": "../etc/passwd"})
        assert resp.status_code == 400


def test_worker_process_crawl_message_success_and_failure():
    import json
    from unittest.mock import MagicMock, patch
    from app import worker
    from app.models import CrawlJobResult, MergedCrawlPayload

    ch = MagicMock()
    ch.is_open = True
    ch.connection = None
    method = MagicMock()
    method.delivery_tag = 1

    # 1. Invalid word publishes FAILED and acks
    body = json.dumps({"jobId": "j1", "listId": "l1", "listItemId": "i1", "userId": "u1", "word": "../bad"}).encode("utf-8")
    worker.process_crawl_message(ch, method, None, body)
    ch.basic_publish.assert_called_once()
    pub_payload = json.loads(ch.basic_publish.call_args.kwargs["body"])
    assert pub_payload["status"] == "FAILED"
    assert pub_payload["listItemId"] == "i1"
    ch.basic_ack.assert_called_once_with(delivery_tag=1)

    # 2. Exception during crawl publishes FAILED and acks
    ch.reset_mock()
    body2 = json.dumps({"jobId": "j2", "listId": "l1", "listItemId": "i2", "userId": "u1", "word": "serendipity"}).encode("utf-8")
    with patch.object(worker.crawl_service, "crawl_word", side_effect=RuntimeError("boom")):
        worker.process_crawl_message(ch, method, None, body2)
    pub_payload2 = json.loads(ch.basic_publish.call_args.kwargs["body"])
    assert pub_payload2["status"] == "FAILED"
    assert "boom" in pub_payload2["error"]
    ch.basic_ack.assert_called_once_with(delivery_tag=1)

    # 3. Success publishes SUCCESS and acks
    ch.reset_mock()
    ok_res = CrawlJobResult(word="serendipity", status="SUCCESS", data_source="OXFORD_MW_HYBRID", payload=MergedCrawlPayload(word="serendipity"))
    with patch.object(worker.crawl_service, "crawl_word", return_value=ok_res):
        worker.process_crawl_message(ch, method, None, body2)
    pub_payload3 = json.loads(ch.basic_publish.call_args.kwargs["body"])
    assert pub_payload3["status"] == "SUCCESS"
    ch.basic_ack.assert_called_once_with(delivery_tag=1)


def test_crawl_service_enriches_word_forms_via_datamuse_and_preserves_oxford_senses():
    from unittest.mock import patch
    from app.crawler_service import CrawlService
    from app.datamuse_client import DatamuseClient

    client = DatamuseClient()
    service = CrawlService(datamuse_client=client)

    oxford_res = parse_oxford_html(SAMPLE_OXFORD_HTML, "resilient")
    orig_senses_count = len(oxford_res.senses)
    orig_syns = list(oxford_res.senses[0].synonyms)
    orig_ants = list(oxford_res.senses[0].antonyms)

    mock_word_forms = [
        {"word": "resilience", "partOfSpeech": "noun"},
        {"word": "resilient", "partOfSpeech": "adjective"},
        {"word": "resiliently", "partOfSpeech": "adverb"},
    ]

    with patch.object(client, "fetch_word_forms", return_value=mock_word_forms):
        enriched = service.enrich_oxford_data(oxford_res)

        # Word forms should be enriched from Datamuse
        assert len(enriched.word_forms) == 3
        wf_dict = {wf.word: wf.part_of_speech for wf in enriched.word_forms}
        assert wf_dict["resilience"] == "noun"
        assert wf_dict["resiliently"] == "adverb"

        # Senses must be 100% original Oxford data (no Gemini or Datamuse tampering)
        assert len(enriched.senses) == orig_senses_count
        assert enriched.senses[0].synonyms == orig_syns
        assert enriched.senses[0].antonyms == orig_ants
        assert enriched.senses[0].definition_vi == ""


def test_datamuse_client_parsing_and_tag_filtering():
    from unittest.mock import patch, MagicMock
    from app.datamuse_client import DatamuseClient

    client = DatamuseClient()
    mock_resp_syn = MagicMock()
    mock_resp_syn.status_code = 200
    mock_resp_syn.json.return_value = [
        {"word": "tough", "tags": ["adj"]},
        {"word": "strong", "tags": ["adj"]},
        {"word": "adaptable", "tags": ["adj"]},
        {"word": "buoyant", "tags": ["adj"]},
        {"word": "hardy", "tags": ["adj"]},
    ]

    mock_resp_ant = MagicMock()
    mock_resp_ant.status_code = 200
    mock_resp_ant.json.return_value = [
        {"word": "fragile", "tags": ["adj"]},
        {"word": "vulnerable", "tags": ["adj"]},
        {"word": "delicate", "tags": ["adj"]},
    ]

    mock_resp_sp = MagicMock()
    mock_resp_sp.status_code = 200
    mock_resp_sp.json.return_value = [
        {"word": "resilience", "tags": ["n"]},
        {"word": "resilient", "tags": ["adj"]},
        {"word": "resiliently", "tags": ["adv"]},
    ]

    with patch("httpx.Client.get") as mock_get:
        mock_get.return_value = mock_resp_syn
        syns = client.fetch_synonyms("resilient", part_of_speech="adjective")
        assert len(syns) == 5
        assert "tough" in syns

        mock_get.return_value = mock_resp_ant
        ants = client.fetch_antonyms("resilient", part_of_speech="adjective")
        assert len(ants) == 3
        assert "fragile" in ants

        mock_get.return_value = mock_resp_sp
        wfs = client.fetch_word_forms("resilient")
        assert len(wfs) == 3
        assert wfs[0] == {"word": "resilience", "partOfSpeech": "noun"}


def test_merge_crawl_results_with_enriched_oxford_produces_required_json_format():
    from app.models import WordForm

    oxford_res = parse_oxford_html(SAMPLE_OXFORD_HTML, "resilient")
    oxford_res.word_forms = [
        WordForm(word="resilience", part_of_speech="noun"),
        WordForm(word="resiliently", part_of_speech="adverb"),
    ]
    oxford_res.senses[0].definition_vi = "có khả năng hồi phục"
    oxford_res.senses[0].example_vi = "anh ấy rất kiên cường"
    oxford_res.idioms[0].definition_vi = "vực dậy nhanh chóng"
    oxford_res.idioms[0].example_vi = "họ đã vực dậy"

    result = merge_crawl_results("resilient", oxford_res, [], None)
    message_dict = result.to_message_dict()
    payload = message_dict["payload"]

    assert payload["word"] == "resilient"
    assert payload["wordForms"] == [
        {"word": "resilience", "partOfSpeech": "noun"},
        {"word": "resiliently", "partOfSpeech": "adverb"},
    ]
    assert payload["senses"][0]["definitionVi"] == "có khả năng hồi phục"
    assert payload["senses"][0]["exampleVi"] == "anh ấy rất kiên cường"
    assert payload["idioms"][0]["definitionVi"] == "vực dậy nhanh chóng"
    assert payload["idioms"][0]["exampleVi"] == "họ đã vực dậy"


def test_oxford_get_with_retries_backoff_on_status_and_request_errors():
    from unittest.mock import MagicMock, patch
    import httpx
    from app.oxford_scraper import _get_with_retries

    # 1. Retries on 429 and 503 with exponential/linear backoff, then succeeds
    resp_429 = MagicMock(status_code=429)
    resp_503 = MagicMock(status_code=503)
    resp_200 = MagicMock(status_code=200)
    client = MagicMock()
    client.get.side_effect = [resp_429, resp_503, resp_200]

    with patch("app.oxford_scraper.time.sleep") as mock_sleep:
        result = _get_with_retries(client, "https://example.com/word", retries=2)

    assert result is resp_200
    assert client.get.call_count == 3
    assert [c.args[0] for c in mock_sleep.call_args_list] == [0.5, 1.0]

    # 2. Exhausting retries on >= 500 returns last response without sleeping on final attempt
    resp_500 = MagicMock(status_code=500)
    client.reset_mock()
    client.get.side_effect = [resp_500, resp_500, resp_500]
    with patch("app.oxford_scraper.time.sleep") as mock_sleep:
        result = _get_with_retries(client, "https://example.com/word", retries=2)
    assert result is resp_500
    assert client.get.call_count == 3
    assert [c.args[0] for c in mock_sleep.call_args_list] == [0.5, 1.0]

    # 3. Retries on TimeoutException and RequestError, then succeeds
    req = httpx.Request("GET", "https://example.com/word")
    client.reset_mock()
    client.get.side_effect = [
        httpx.TimeoutException("timed out", request=req),
        httpx.RequestError("connection reset", request=req),
        resp_200,
    ]
    with patch("app.oxford_scraper.time.sleep") as mock_sleep:
        result = _get_with_retries(client, "https://example.com/word", retries=2)
    assert result is resp_200
    assert client.get.call_count == 3
    assert [c.args[0] for c in mock_sleep.call_args_list] == [0.5, 1.0]

    # 4. Raises RequestError once retries are exhausted
    client.reset_mock()
    client.get.side_effect = httpx.RequestError("network down", request=req)
    with patch("app.oxford_scraper.time.sleep") as mock_sleep:
        with pytest.raises(httpx.RequestError):
            _get_with_retries(client, "https://example.com/word", retries=2)
    assert client.get.call_count == 3
    assert [c.args[0] for c in mock_sleep.call_args_list] == [0.5, 1.0]


def test_parse_oxford_html_collects_up_to_three_distinct_examples_and_serializes():
    from app.models import CrawledSense

    html = """
    <html><body><div class="entry">
      <h1 class="headword">adapt</h1>
      <span class="pos">verb</span>
      <ol class="senses_multiple">
        <li class="sense" cefr="b2">
          <span class="def">to change your behaviour to deal with a new situation</span>
          <ul class="examples">
            <li><span class="x">   </span></li>
            <li><span class="x">It took time to adapt to the new system.</span></li>
            <li><span class="x">It took time to adapt to the new system.</span></li>
            <li><span class="x">Animals adapt to their environment.</span></li>
            <li><span class="x">She adapted quickly to college life.</span></li>
            <li><span class="x">This fourth distinct example should be ignored.</span></li>
          </ul>
        </li>
      </ol>
    </div></body></html>
    """
    parsed = parse_oxford_html(html, "adapt")
    assert parsed is not None
    assert len(parsed.senses) == 1
    sense = parsed.senses[0]
    expected_examples = [
        "It took time to adapt to the new system.",
        "Animals adapt to their environment.",
        "She adapted quickly to college life.",
    ]
    assert sense.examples_en == expected_examples
    assert sense.example_en == expected_examples[0]

    sense_dict = sense.to_dict()
    assert sense_dict["exampleEn"] == expected_examples[0]
    assert sense_dict["examplesEn"] == expected_examples

    # Backward-compatible fallback when only example_en is populated
    legacy_sense = CrawledSense(definition_en="def", example_en="Single example.")
    assert legacy_sense.to_dict()["exampleEn"] == "Single example."
    assert legacy_sense.to_dict()["examplesEn"] == ["Single example."]

    empty_sense = CrawledSense(definition_en="def")
    assert empty_sense.to_dict()["examplesEn"] == []


def test_merge_crawl_results_merges_word_forms_preserving_datamuse_pos_without_duplicates():
    from app.models import MwDictionaryData, WordForm

    oxford_res = parse_oxford_html(SAMPLE_OXFORD_HTML, "resilient")
    oxford_res.word_forms = [
        WordForm(word="resilience", part_of_speech="noun"),
        WordForm(word="resiliently", part_of_speech="adverb"),
    ]
    mw_dict = MwDictionaryData(
        word="resilient",
        word_forms=["Resilience", "resilient", "resiliency", "RESILIENTLY"],
    )

    merged = merge_crawl_results("resilient", oxford_res, [], mw_dict)
    payload_dict = merged.payload.to_dict()

    assert payload_dict["wordForms"] == [
        {"word": "resilience", "partOfSpeech": "noun"},
        {"word": "resiliently", "partOfSpeech": "adverb"},
        {"word": "resilient", "partOfSpeech": ""},
        {"word": "resiliency", "partOfSpeech": ""},
    ]

    # When MW/first list has empty POS and second list has non-empty POS (dict/WordForm), prefer non-empty POS
    oxford_res.word_forms = [
        "resilience",
        {"word": "resilient", "partOfSpeech": ""},
    ]
    mw_dict.word_forms = [
        WordForm(word="Resilience", part_of_speech="noun"),
        {"word": "Resilient", "partOfSpeech": "adjective"},
    ]
    merged_pos = merge_crawl_results("resilient", oxford_res, [], mw_dict)
    assert merged_pos.payload.to_dict()["wordForms"] == [
        {"word": "Resilience", "partOfSpeech": "noun"},
        {"word": "Resilient", "partOfSpeech": "adjective"},
    ]


def test_fetch_oxford_word_stops_after_bare_slug_fallback():
    from unittest.mock import MagicMock, patch
    from app.oxford_scraper import fetch_oxford_word

    resp_404 = MagicMock(status_code=404, text="")
    resp_200 = MagicMock(status_code=200, text=SAMPLE_OXFORD_HTML)
    requested_urls: list[str] = []

    def fake_retry(client, url, retries=2):
        requested_urls.append(url)
        if url.endswith("_1"):
            return resp_404
        return resp_200

    with patch("app.oxford_scraper._get_with_retries", side_effect=fake_retry):
        parsed = fetch_oxford_word("resilient")

    assert parsed is not None
    assert len(requested_urls) == 2
    assert requested_urls[0].endswith("/resilient_1")
    assert requested_urls[1].endswith("/resilient")


def test_parse_mw_filters_unrelated_compound_entries_and_preserves_uro_pos():
    raw_entries = [
        {
            "meta": {"id": "run-in", "stems": ["run-in", "run-ins"]},
            "fl": "noun",
            "hwi": {"hw": "run-in"},
            "def": [{"sseq": [[["sense", {"dt": [["text", "an argument or fight"]]}]]]}],
        },
        {
            "meta": {"id": "run:1", "stems": ["run", "running", "ran"]},
            "fl": "verb",
            "hwi": {"hw": "run"},
            "uros": [{"ure": "run*ner", "fl": "noun"}],
            "def": [{"sseq": [[["sense", {"dt": [["text", "to go faster than a walk"]]}]]]}],
        },
    ]

    mw_dict = parse_mw_dictionary_json(raw_entries, "run")
    assert mw_dict is not None
    assert len(mw_dict.senses) == 1
    assert "faster than a walk" in mw_dict.senses[0].definition_en
    assert mw_dict.word_form_pos.get("runner") == "noun"

    merged = merge_crawl_results("run", None, [], mw_dict)
    wf_by_word = {item["word"].lower(): item["partOfSpeech"] for item in merged.payload.to_dict()["wordForms"]}
    assert wf_by_word["runner"] == "noun"


def test_datamuse_fetch_word_forms_filters_unrelated_prefix_collisions():
    from unittest.mock import MagicMock, patch
    from app.datamuse_client import DatamuseClient

    client = DatamuseClient()
    mock_resp = MagicMock(status_code=200)
    mock_resp.json.return_value = [
        {"word": "tab", "tags": ["n"]},
        {"word": "tablet", "tags": ["n"]},
        {"word": "taboo", "tags": ["n"]},
        {"word": "tabulate", "tags": ["v"]},
        {"word": "table", "tags": ["n"]},
        {"word": "tables", "tags": ["n"]},
    ]

    with patch("httpx.Client.get", return_value=mock_resp):
        forms = client.fetch_word_forms("table")

    words = [item["word"] for item in forms]
    assert words == ["table", "tables"]


def test_merge_crawl_results_returns_not_found_when_mw_has_only_word_forms():
    from app.models import MwDictionaryData

    mw_dict = MwDictionaryData(word="xyz", word_forms=["xyzs"])
    result = merge_crawl_results("xyz", None, [], mw_dict)
    assert result.status == "NOT_FOUND"
    assert result.data_source == "NOT_FOUND"


def test_crawl_service_runs_oxford_and_mw_concurrently_and_skips_datamuse_when_mw_has_word_forms():
    from unittest.mock import MagicMock, patch
    from app.models import CrawledSense, MwDictionaryData

    mock_datamuse = MagicMock()
    service = CrawlService(datamuse_client=mock_datamuse)
    oxford_res = parse_oxford_html(SAMPLE_OXFORD_HTML, "resilient")
    mw_dict = MwDictionaryData(
        word="resilient",
        word_forms=["resilient", "resiliently"],
        senses=[CrawledSense(part_of_speech="adjective", definition_en="tending to recover")],
    )

    with (
        patch("app.crawler_service.fetch_oxford_word", return_value=oxford_res),
        patch("app.crawler_service.fetch_merriam_webster_data", return_value=([], mw_dict)),
    ):
        result = service.crawl_word("resilient")

    assert result.status == "SUCCESS"
    assert result.data_source == "OXFORD_MW_HYBRID"
    assert "resiliently" in result.payload.word_forms
    mock_datamuse.fetch_word_forms.assert_not_called()


def test_crawl_endpoint_rejects_del_control_char(monkeypatch):
    monkeypatch.setenv("DISABLE_RABBITMQ_WORKER", "true")
    with TestClient(app) as client:
        resp = client.post("/api/v1/crawl", json={"word": "bad\x7fword"})
        assert resp.status_code == 400


def test_oxford_clean_text_removes_spaces_before_punctuation():
    html = """
    <html><body><div class="entry">
      <h1 class="headword">pupil</h1>
      <span class="pos">noun</span>
      <ol class="senses_multiple">
        <li class="sense">
          <span class="def">a person<span>,</span> especially a child at school<span>,</span> who is being taught</span>
        </li>
        <li class="sense">
          <span class="def">a person <span>(</span>usually a child<span>)</span> <span>[</span>in school<span>]</span> <span>;</span> see also student<span>?</span> yes<span>!</span></span>
        </li>
      </ol>
    </div></body></html>
    """
    parsed = parse_oxford_html(html, "pupil")
    assert parsed is not None
    assert parsed.senses[0].definition_en == "a person, especially a child at school, who is being taught"
    assert parsed.senses[1].definition_en == "a person (usually a child) [in school]; see also student? yes!"


def test_fetch_oxford_word_deduplicates_normalized_definitions():
    from unittest.mock import MagicMock, patch
    from app.models import CrawledSense, OxfordEntryData
    from app.oxford_scraper import fetch_oxford_word

    entry1 = OxfordEntryData(
        word="pupil",
        senses=[CrawledSense(definition_en="A person , especially a child .")],
    )
    entry2 = OxfordEntryData(
        word="pupil",
        senses=[
            CrawledSense(definition_en="a person,   especially a child."),
            CrawledSense(definition_en="the dark circular opening in the middle of the eye"),
        ],
    )

    resp_200 = MagicMock(status_code=200, text="<html></html>")
    resp_404 = MagicMock(status_code=404, text="")

    with (
        patch("app.oxford_scraper._get_with_retries", side_effect=[resp_200, resp_200, resp_404]),
        patch("app.oxford_scraper.parse_oxford_html", side_effect=[entry1, entry2]),
    ):
        merged = fetch_oxford_word("pupil")

    assert merged is not None
    assert len(merged.senses) == 2
    assert merged.senses[1].definition_en == "the dark circular opening in the middle of the eye"


def test_mw_thesaurus_separates_sim_list_into_related_words():
    raw = [
        {
            "meta": {"id": "pupil", "stems": ["pupil"]},
            "fl": "noun",
            "def": [
                {
                    "sseq": [
                        [
                            [
                                "sense",
                                {
                                    "dt": [["text", "one who attends a school"]],
                                    "syn_list": [[{"wd": "student"}, {"wd": "learner"}]],
                                    "sim_list": [[{"wd": "disciple"}, {"wd": "student"}, {"wd": "Student"}, {"wd": "apprentice"}]],
                                    "opp_list": [[{"wd": "teacher"}]],
                                },
                            ]
                        ]
                    ]
                }
            ],
        }
    ]
    groups = parse_mw_thesaurus_json(raw, "pupil")
    assert len(groups) == 1
    assert groups[0].synonyms == ["student", "learner"]
    assert groups[0].related_words == ["disciple", "apprentice"]
    assert groups[0].antonyms == ["teacher"]
    assert groups[0].to_dict()["relatedWords"] == ["disciple", "apprentice"]





