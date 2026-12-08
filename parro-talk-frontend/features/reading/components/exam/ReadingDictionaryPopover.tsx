"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import {
  BookmarkPlus,
  BookOpen,
  Check,
  Loader2,
  Sparkles,
  Volume2,
  X,
} from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { getVocabularyByWord } from "@/features/vocabulary/services/api";
import {
  createCustomVocabularyList,
  fetchCustomVocabularyLists,
} from "@/features/vocabulary/services/customVocabularyListService";
import {
  saveLookedUpVocabulary,
  streamVocabularyLookup,
} from "@/features/vocabulary/services/vocabularyLookupService";
import {
  playPronunciationWithFallback,
  resolvePronunciations,
} from "@/features/vocabulary/components/custom-lists/customListUtils";
import type { VocabularyListSummaryResponse } from "@/features/vocabulary/types/customList";
import type { VocabularyLookupResponse } from "@/features/vocabulary/types/lookup";
import { readingService } from "../../services/readingService";
import type { ReadingContextualLookupResponseDto } from "../../types/reading";

export interface DictionaryQueryTarget {
  selectionText: string;
  contextSentence: string;
  passageTitle?: string;
}

interface ReadingDictionaryPopoverProps {
  target: DictionaryQueryTarget | null;
  onClose: () => void;
}

interface QuickDictResult {
  word: string;
  matchedFrom?: string | null;
  commonMeaningVn?: string;
  pronunciations?: { accent: string; ipa?: string; audioUrl?: string }[];
  senses?: {
    id?: string;
    partOfSpeech?: string;
    cefrLevel?: string;
    definitionEn: string;
    definitionVn?: string;
  }[];
}

export function ReadingDictionaryPopover({
  target,
  onClose,
}: ReadingDictionaryPopoverProps) {
  const { isAuthenticated } = useAuth();

  const [contextual, setContextual] =
    useState<ReadingContextualLookupResponseDto | null>(null);
  const [loadingContext, setLoadingContext] = useState(false);

  const [quickDict, setQuickDict] = useState<QuickDictResult | null>(null);
  const [loadingDict, setLoadingDict] = useState(false);

  const [fullLookup, setFullLookup] = useState<VocabularyLookupResponse | null>(null);
  const [streamStatus, setStreamStatus] = useState<string | null>(null);
  const [streamingAi, setStreamingAi] = useState(false);

  const [lists, setLists] = useState<VocabularyListSummaryResponse[]>([]);
  const [selectedListId, setSelectedListId] = useState<string>("");
  const [savingWord, setSavingWord] = useState(false);
  const [savedMessage, setSavedMessage] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);

  useEffect(() => {
    if (!target) return;
    let cancelled = false;
    const cleanText = target.selectionText.trim();
    const firstSingleWord = cleanText.includes(" ")
      ? ""
      : cleanText.replace(/^[^a-zA-Z-]+|[^a-zA-Z-]+$/g, "");

    setContextual(null);
    setQuickDict(null);
    setFullLookup(null);
    setStreamStatus(null);
    setSavedMessage(null);
    setSaveError(null);
    setLoadingDict(Boolean(firstSingleWord));
    setLoadingContext(isAuthenticated);

    if (firstSingleWord) {
      getVocabularyByWord(firstSingleWord)
        .then((res) => {
          if (!cancelled && res?.code === 1000 && res.result) {
            setQuickDict(res.result as QuickDictResult);
          }
        })
        .catch(() => {})
        .finally(() => {
          if (!cancelled) setLoadingDict(false);
        });
    }

    if (isAuthenticated) {
      readingService
        .contextualLookup({
          selectionText: cleanText,
          contextSentence: target.contextSentence,
          passageTitle: target.passageTitle,
        })
        .then((res) => {
          if (!cancelled) setContextual(res);
        })
        .catch(() => {})
        .finally(() => {
          if (!cancelled) setLoadingContext(false);
        });

      fetchCustomVocabularyLists()
        .then((res) => {
          if (cancelled) return;
          const mine = res.myLists ?? [];
          setLists(mine);
          if (mine.length > 0) {
            setSelectedListId((prev) => prev || mine[0].id);
          }
        })
        .catch(() => {});
    }

    return () => {
      cancelled = true;
    };
  }, [target, isAuthenticated]);

  if (!target) return null;

  const isSingleWord = !target.selectionText.trim().includes(" ");

  const handleDeepLookupAndPrepareSave = async (autoSaveAfter = false) => {
    const cleanWord = target.selectionText.trim().replace(/^[^a-zA-Z-]+|[^a-zA-Z-]+$/g, "");
    if (!cleanWord) return;
    setStreamingAi(true);
    setSaveError(null);
    setStreamStatus("Đang tra từ điển chuyên sâu...");

    await streamVocabularyLookup(cleanWord, {
      onProgress: (ev) => setStreamStatus(ev.message),
      onResult: async (res) => {
        setFullLookup(res);
        setStreamStatus(null);
        setStreamingAi(false);
        if (autoSaveAfter) {
          await executeSaveToVocabularyList(res);
        }
      },
      onNotFound: (p) => {
        setSaveError(p.message);
        setStreamStatus(null);
        setStreamingAi(false);
      },
      onError: (p) => {
        setSaveError(p.message);
        setStreamStatus(null);
        setStreamingAi(false);
      },
    });
  };

  const executeSaveToVocabularyList = async (lookupData: VocabularyLookupResponse) => {
    setSavingWord(true);
    setSaveError(null);
    try {
      let targetListId = selectedListId;
      if (!targetListId) {
        const created = await createCustomVocabularyList({
          title: "IELTS Reading Vocabulary",
          description: "Từ vựng lưu trực tiếp trong khi luyện IELTS Reading",
          targetCefr: "C1",
        });
        targetListId = created.id;
        setLists((prev) => [created, ...prev]);
        setSelectedListId(created.id);
      }

      const senseIds = lookupData.senses
        .filter((s) => s.recommended)
        .slice(0, 2)
        .map((s) => s.id);
      const fallbackSenseIds =
        senseIds.length > 0
          ? senseIds
          : lookupData.senses.slice(0, 1).map((s) => s.id);

      await saveLookedUpVocabulary({
        vocabularyId: lookupData.vocabularyId,
        listId: targetListId,
        selectedSenseIds: fallbackSenseIds,
        selectedIdiomIds: [],
        selectedPhrasalVerbIds: [],
        userNote: target.contextSentence
          ? `Reading context: "${target.contextSentence.slice(0, 240)}"`
          : undefined,
      });
      setSavedMessage("Đã lưu vào Sổ từ vựng!");
    } catch {
      setSaveError("Không thể lưu từ này vào danh sách.");
    } finally {
      setSavingWord(false);
    }
  };

  const handleSaveClick = async () => {
    if (fullLookup) {
      await executeSaveToVocabularyList(fullLookup);
    } else {
      await handleDeepLookupAndPrepareSave(true);
    }
  };

  const resolvedPronunciations = resolvePronunciations({
    pronunciations: fullLookup?.pronunciations ?? quickDict?.pronunciations ?? [],
  });

  return (
    <aside
      aria-label="Tra từ điển Reading"
      className="fixed bottom-16 right-4 z-50 w-[min(94vw,420px)] max-h-[75vh] flex flex-col bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-700 shadow-2xl overflow-hidden"
    >
      {/* Header */}
      <div className="px-5 py-3.5 bg-brand-600 text-white flex items-center justify-between gap-3">
        <div className="min-w-0">
          <div className="flex items-center gap-1.5 text-[11px] font-semibold text-emerald-100">
            <BookOpen className="w-3.5 h-3.5" />
            Từ điển ngữ cảnh IELTS Reading
          </div>
          <h3 className="text-lg font-extrabold truncate">{target.selectionText}</h3>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng từ điển"
          className="p-1.5 rounded-xl hover:bg-white/15"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      <div className="flex-1 overflow-y-auto p-5 space-y-4 text-sm">
        {/* Contextual Meaning */}
        <div className="p-3.5 rounded-2xl bg-brand-50/80 dark:bg-emerald-950/40 border border-brand-200 dark:border-emerald-800 space-y-1.5">
          <div className="flex items-center justify-between gap-2">
            <span className="inline-flex items-center gap-1 text-xs font-extrabold text-brand-700 dark:text-emerald-300">
              <Sparkles className="w-3.5 h-3.5" />
              Nghĩa trong ngữ cảnh đoạn văn
            </span>
            {contextual?.partOfSpeechOrType && (
              <span className="px-2 py-0.5 rounded-md text-[10px] font-bold uppercase bg-white dark:bg-slate-800 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                {contextual.partOfSpeechOrType}
              </span>
            )}
          </div>

          {!isAuthenticated ? (
            <p className="text-xs text-ink-600 dark:text-slate-300">
              <Link href="/login" className="font-bold text-brand-700 underline">
                Đăng nhập
              </Link>{" "}
              để dùng dịch nghĩa ngữ cảnh AI và lưu từ vựng vào sổ tay.
            </p>
          ) : loadingContext ? (
            <div className="flex items-center gap-2 text-xs text-brand-700 dark:text-emerald-300 py-1">
              <Loader2 className="w-3.5 h-3.5 animate-spin" />
              Đang phân tích ngữ cảnh câu...
            </div>
          ) : contextual ? (
            <div className="space-y-1">
              <p className="font-bold text-ink-900 dark:text-slate-100">
                {contextual.contextualMeaningVn}
              </p>
              {contextual.grammarOrNuanceNoteVn && (
                <p className="text-xs text-ink-600 dark:text-slate-300">
                  {contextual.grammarOrNuanceNoteVn}
                </p>
              )}
              {contextual.paraphraseIeltsEn && (
                <p className="text-xs text-emerald-800 dark:text-emerald-300 font-semibold">
                  IELTS Paraphrase: {contextual.paraphraseIeltsEn}
                </p>
              )}
            </div>
          ) : (
            <p className="text-xs text-ink-500">Không thể phân tích ngữ cảnh câu lúc này.</p>
          )}
        </div>

        {/* Pronunciations */}
        <div className="flex flex-wrap gap-2">
          {(["UK", "US"] as const).map((accent) => {
            const info =
              accent === "UK" ? resolvedPronunciations.uk : resolvedPronunciations.us;
            return (
              <button
                key={accent}
                type="button"
                aria-label={`Nghe phát âm ${accent}`}
                onClick={() =>
                  playPronunciationWithFallback(
                    info.audioUrl,
                    target.selectionText,
                    accent,
                    BACKEND_URL
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-slate-100 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 hover:border-brand-400 text-xs transition-colors"
              >
                <Volume2 className="w-3.5 h-3.5 text-brand-600" />
                <span className="font-bold text-brand-700 dark:text-emerald-300">
                  {accent}
                </span>
                {info.ipa && (
                  <span className="font-mono text-ink-700 dark:text-slate-200">
                    {info.ipa}
                  </span>
                )}
              </button>
            );
          })}
        </div>

        {/* ParroTalk Dictionary Senses */}
        {loadingDict ? (
          <div className="flex items-center gap-2 text-xs text-ink-500">
            <Loader2 className="w-3.5 h-3.5 animate-spin" />
            Đang tìm trong kho từ điển ParroTalk...
          </div>
        ) : fullLookup ? (
          <div className="space-y-2.5">
            {fullLookup.commonMeaningVn && (
              <p className="font-bold text-brand-700 dark:text-emerald-300">
                {fullLookup.commonMeaningVn}
              </p>
            )}
            {fullLookup.senses.slice(0, 3).map((sense) => (
              <div
                key={sense.id}
                className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200/70 dark:border-slate-700 space-y-1"
              >
                <div className="flex items-center gap-1.5">
                  {sense.partOfSpeech && (
                    <span className="text-[10px] font-bold uppercase px-1.5 py-0.5 rounded bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300">
                      {sense.partOfSpeech}
                    </span>
                  )}
                  {sense.cefrLevel && (
                    <span className="text-[10px] font-bold px-1.5 py-0.5 rounded bg-amber-100 text-amber-800">
                      {sense.cefrLevel}
                    </span>
                  )}
                </div>
                <p className="text-xs font-semibold text-ink-900 dark:text-slate-100">
                  {sense.definitionEn}
                </p>
                {sense.definitionVn && (
                  <p className="text-xs text-ink-600 dark:text-slate-300">
                    {sense.definitionVn}
                  </p>
                )}
              </div>
            ))}
          </div>
        ) : quickDict ? (
          <div className="space-y-2">
            {quickDict.commonMeaningVn && (
              <p className="font-bold text-brand-700 dark:text-emerald-300">
                {quickDict.commonMeaningVn}
              </p>
            )}
            {(quickDict.senses ?? []).slice(0, 2).map((s, idx) => (
              <div
                key={idx}
                className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200/70 dark:border-slate-700 space-y-1"
              >
                {s.partOfSpeech && (
                  <span className="text-[10px] font-bold uppercase text-brand-700 dark:text-emerald-300">
                    {s.partOfSpeech}
                  </span>
                )}
                <p className="text-xs font-medium text-ink-900 dark:text-slate-100">
                  {s.definitionEn}
                </p>
                {s.definitionVn && (
                  <p className="text-xs text-ink-600 dark:text-slate-300">
                    {s.definitionVn}
                  </p>
                )}
              </div>
            ))}
          </div>
        ) : (
          isSingleWord &&
          isAuthenticated && (
            <button
              type="button"
              disabled={streamingAi}
              onClick={() => handleDeepLookupAndPrepareSave(false)}
              className="w-full py-2 rounded-xl border border-brand-300 text-xs font-bold text-brand-700 dark:text-emerald-300 hover:bg-brand-50 dark:hover:bg-emerald-950/30"
            >
              {streamingAi ? streamStatus || "Đang phân tích từ..." : "Tra chi tiết bằng AI Lookup"}
            </button>
          )
        )}

        {streamStatus && (
          <p className="text-xs text-brand-600 animate-pulse font-semibold">{streamStatus}</p>
        )}

        {/* Save to Vocabulary List */}
        {isAuthenticated && isSingleWord && (
          <div className="pt-3 border-t border-slate-200 dark:border-slate-800 space-y-2.5">
            {lists.length > 0 && (
              <select
                value={selectedListId}
                onChange={(e) => setSelectedListId(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-semibold"
              >
                {lists.map((l) => (
                  <option key={l.id} value={l.id}>
                    Lưu vào: {l.title}
                  </option>
                ))}
              </select>
            )}

            <button
              type="button"
              disabled={savingWord || streamingAi || Boolean(savedMessage)}
              onClick={handleSaveClick}
              className="w-full inline-flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl text-xs font-extrabold bg-brand-600 hover:bg-brand-700 text-white disabled:opacity-60"
            >
              {savingWord || streamingAi ? (
                <>
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                  Đang lưu...
                </>
              ) : savedMessage ? (
                <>
                  <Check className="w-3.5 h-3.5" />
                  {savedMessage}
                </>
              ) : (
                <>
                  <BookmarkPlus className="w-3.5 h-3.5" />
                  Lưu vào Sổ từ vựng
                </>
              )}
            </button>

            {saveError && <p className="text-xs text-rose-600">{saveError}</p>}
          </div>
        )}
      </div>
    </aside>
  );
}
