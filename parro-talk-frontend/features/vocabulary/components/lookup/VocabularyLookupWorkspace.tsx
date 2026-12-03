"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  BookOpen,
  ChevronDown,
  ChevronUp,
  Clock,
  Info,
  Loader2,
  LogIn,
  RefreshCw,
  Search,
  Sparkles,
  Volume2,
} from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import { useAuth } from "@/features/auth/hooks/useAuth";
import type {
  VocabularyListItemResponse,
  VocabularyListSummaryResponse,
} from "../../types/customList";
import type {
  LookupAuthRequiredPayload,
  LookupErrorPayload,
  LookupExistingListInfo,
  LookupNotFoundPayload,
  LookupProgressEvent,
  LookupRateLimitedPayload,
  SaveLookupVocabularyResponse,
  VocabularyLookupResponse,
} from "../../types/lookup";
import {
  fetchCustomVocabularyLists,
  searchWordInDatabase,
} from "../../services/customVocabularyListService";
import { streamVocabularyLookup } from "../../services/vocabularyLookupService";
import {
  formatDataSourceBadge,
  getDefaultSelectedSenseIds,
  playPronunciationWithFallback,
  resolvePronunciations,
} from "../custom-lists/customListUtils";
import { LookupStepProgress } from "./LookupStepProgress";
import { CuratedSenseCard } from "./CuratedSenseCard";
import { CuratedPhraseCard } from "./CuratedPhraseCard";
import {
  DEFAULT_LIST_VALUE,
  LookupSaveBar,
  NEW_LIST_VALUE,
} from "./LookupSaveBar";

export interface VocabularyLookupWorkspaceProps {
  initialQuery?: string;
  initialListId?: string;
  lockedListId?: string;
  lockedListTitle?: string;
  onSaved?: (result: SaveLookupVocabularyResponse) => void | Promise<void>;
}

export function VocabularyLookupWorkspace({
  initialQuery = "",
  initialListId,
  lockedListId,
  lockedListTitle,
  onSaved,
}: VocabularyLookupWorkspaceProps) {
  const { isAuthenticated, isLoading: authLoading } = useAuth();

  const [query, setQuery] = useState(initialQuery);
  const [suggestions, setSuggestions] = useState<VocabularyListItemResponse[]>(
    []
  );
  const [showSuggestions, setShowSuggestions] = useState(false);

  const [streaming, setStreaming] = useState(false);
  const [progress, setProgress] = useState<LookupProgressEvent | null>(null);
  const [result, setResult] = useState<VocabularyLookupResponse | null>(null);
  const [notFound, setNotFound] = useState<LookupNotFoundPayload | null>(null);
  const [authRequired, setAuthRequired] =
    useState<LookupAuthRequiredPayload | null>(null);
  const [rateLimited, setRateLimited] =
    useState<LookupRateLimitedPayload | null>(null);
  const [lookupError, setLookupError] = useState<LookupErrorPayload | null>(
    null
  );

  const [selectedSenseIds, setSelectedSenseIds] = useState<string[]>([]);
  const [selectedIdiomIds, setSelectedIdiomIds] = useState<string[]>([]);
  const [selectedPhrasalVerbIds, setSelectedPhrasalVerbIds] = useState<
    string[]
  >([]);
  const [userNote, setUserNote] = useState("");
  const [showAllSenses, setShowAllSenses] = useState(false);

  const [myLists, setMyLists] = useState<VocabularyListSummaryResponse[]>([]);
  const [loadingLists, setLoadingLists] = useState(false);
  const [targetListValue, setTargetListValue] = useState<string>(
    lockedListId || initialListId || DEFAULT_LIST_VALUE
  );
  const [newListTitle, setNewListTitle] = useState("");

  const abortRef = useRef<AbortController | null>(null);
  const lastLookedUpRef = useRef<string>("");
  const suppressAutocompleteRef = useRef<boolean>(false);
  const hasUserEditedRef = useRef<boolean>(false);

  const loadMyLists = useCallback(async () => {
    if (lockedListId || !isAuthenticated) {
      setMyLists([]);
      return;
    }
    setLoadingLists(true);
    try {
      const data = await fetchCustomVocabularyLists();
      setMyLists(data.myLists);
      setTargetListValue((prev) => {
        if (prev === NEW_LIST_VALUE) {
          return prev;
        }
        if (prev && prev !== DEFAULT_LIST_VALUE) {
          return prev;
        }
        if (initialListId) return initialListId;
        const defaultList = data.myLists.find(
          (l) => l.title.trim().toLowerCase() === "từ vựng của tôi"
        );
        return defaultList ? defaultList.id : DEFAULT_LIST_VALUE;
      });
    } catch {
      // Ignore quietly
    } finally {
      setLoadingLists(false);
    }
  }, [initialListId, isAuthenticated, lockedListId]);

  useEffect(() => {
    if (authLoading) return;
    loadMyLists();
  }, [authLoading, loadMyLists]);

  const applySelectionForResult = useCallback(
    (data: VocabularyLookupResponse, activeListId?: string) => {
      const existing = activeListId
        ? data.existingInLists?.find((ex) => ex.listId === activeListId)
        : undefined;

      if (existing) {
        setSelectedSenseIds(existing.selectedSenseIds ?? []);
        setSelectedIdiomIds(existing.selectedIdiomIds ?? []);
        setSelectedPhrasalVerbIds(existing.selectedPhrasalVerbIds ?? []);
        setUserNote(existing.userNote ?? "");
        return;
      }

      const recommendedSenseIds = data.senses
        .filter((s) => s.recommended)
        .map((s) => s.id);

      setSelectedSenseIds(
        recommendedSenseIds.length > 0
          ? recommendedSenseIds
          : getDefaultSelectedSenseIds(data.senses)
      );
      setSelectedIdiomIds(
        data.idioms.filter((i) => i.recommended).map((i) => i.id)
      );
      setSelectedPhrasalVerbIds(
        data.phrasalVerbs.filter((p) => p.recommended).map((p) => p.id)
      );
      setUserNote("");
    },
    []
  );

  const resolvedActiveListId = useMemo(() => {
    if (lockedListId) return lockedListId;
    if (
      targetListValue !== DEFAULT_LIST_VALUE &&
      targetListValue !== NEW_LIST_VALUE
    ) {
      return targetListValue;
    }
    return undefined;
  }, [lockedListId, targetListValue]);

  const resolvedActiveListIdRef = useRef<string | undefined>(
    resolvedActiveListId
  );
  useEffect(() => {
    resolvedActiveListIdRef.current = resolvedActiveListId;
  }, [resolvedActiveListId]);

  // Re-apply pre-selections when loadMyLists() resolves the default list ID after runLookup() finished
  useEffect(() => {
    if (!result || !resolvedActiveListId || hasUserEditedRef.current) return;
    applySelectionForResult(result, resolvedActiveListId);
  }, [applySelectionForResult, resolvedActiveListId, result]);

  const handleTargetListChange = useCallback(
    (nextValue: string) => {
      hasUserEditedRef.current = false;
      setTargetListValue(nextValue);
      if (!result) return;
      const nextListId =
        nextValue !== DEFAULT_LIST_VALUE && nextValue !== NEW_LIST_VALUE
          ? nextValue
          : undefined;
      applySelectionForResult(result, nextListId);
    },
    [applySelectionForResult, result]
  );

  const handleUserNoteChange = useCallback((note: string) => {
    hasUserEditedRef.current = true;
    setUserNote(note);
  }, []);

  const handleWorkspaceSaved = useCallback(
    async (savedResponse: SaveLookupVocabularyResponse) => {
      hasUserEditedRef.current = false;
      const savedListId = savedResponse.listId;
      const savedSenses =
        savedResponse.item?.selectedSenseIds ?? selectedSenseIds;
      const savedIdioms =
        savedResponse.item?.selectedIdiomIds ?? selectedIdiomIds;
      const savedPvs =
        savedResponse.item?.selectedPhrasalVerbIds ?? selectedPhrasalVerbIds;
      const savedNote =
        savedResponse.item?.userNote ?? (userNote.trim() || undefined);

      setResult((prev) => {
        if (!prev || !savedListId) return prev;
        const entry: LookupExistingListInfo = {
          listId: savedListId,
          listTitle: savedResponse.listTitle,
          itemId: savedResponse.item?.id ?? savedResponse.listItemId,
          listItemId: savedResponse.item?.id ?? savedResponse.listItemId,
          selectedSenseIds: savedSenses,
          selectedIdiomIds: savedIdioms,
          selectedPhrasalVerbIds: savedPvs,
          userNote: savedNote,
        };
        const current = prev.existingInLists ?? [];
        const existingIndex = current.findIndex(
          (ex) => ex.listId === savedListId
        );
        const nextExisting =
          existingIndex >= 0
            ? current.map((ex, idx) => (idx === existingIndex ? entry : ex))
            : [...current, entry];
        return {
          ...prev,
          existingInLists: nextExisting,
        };
      });

      if (
        !lockedListId &&
        savedListId &&
        (targetListValue === NEW_LIST_VALUE ||
          targetListValue === DEFAULT_LIST_VALUE ||
          savedResponse.createdNewList ||
          savedResponse.createdList)
      ) {
        setTargetListValue(savedListId);
      }

      await onSaved?.(savedResponse);
    },
    [
      lockedListId,
      onSaved,
      selectedIdiomIds,
      selectedPhrasalVerbIds,
      selectedSenseIds,
      targetListValue,
      userNote,
    ]
  );

  const runLookup = useCallback(
    async (rawWord: string) => {
      const trimmed = rawWord.trim();
      if (!trimmed) return;

      abortRef.current?.abort();
      const controller = new AbortController();
      abortRef.current = controller;

      suppressAutocompleteRef.current = true;
      hasUserEditedRef.current = false;
      setShowSuggestions(false);
      setSuggestions([]);
      setQuery(trimmed);
      lastLookedUpRef.current = trimmed;

      setStreaming(true);
      setProgress({
        step: "LOOKUP_DB",
        message: `Đang kiểm tra từ "${trimmed}" trong kho từ điển...`,
      });
      setResult(null);
      setNotFound(null);
      setAuthRequired(null);
      setRateLimited(null);
      setLookupError(null);
      setShowAllSenses(false);

      await streamVocabularyLookup(trimmed, {
        listId: lockedListId || initialListId,
        signal: controller.signal,
        onProgress: (ev) => {
          setProgress(ev);
        },
        onResult: (data) => {
          hasUserEditedRef.current = false;
          setResult(data);
          applySelectionForResult(data, resolvedActiveListIdRef.current);
          setStreaming(false);
          setProgress(null);
        },
        onNotFound: (payload) => {
          setNotFound(payload);
          setStreaming(false);
          setProgress(null);
        },
        onAuthRequired: (payload) => {
          setAuthRequired(payload);
          setStreaming(false);
          setProgress(null);
        },
        onRateLimited: (payload) => {
          setRateLimited(payload);
          setStreaming(false);
          setProgress(null);
        },
        onError: (payload) => {
          setLookupError(payload);
          setStreaming(false);
          setProgress(null);
        },
      });

      if (abortRef.current === controller) {
        setStreaming(false);
      }
    },
    [applySelectionForResult, initialListId, lockedListId]
  );

  // Trigger initial lookup when initialQuery changes
  useEffect(() => {
    const trimmed = initialQuery.trim();
    if (trimmed && trimmed !== lastLookedUpRef.current) {
      runLookup(trimmed);
    }
  }, [initialQuery, runLookup]);

  // Cleanup active SSE stream on unmount
  useEffect(() => {
    return () => {
      abortRef.current?.abort();
    };
  }, []);

  // Debounced quick DB autocomplete
  useEffect(() => {
    if (suppressAutocompleteRef.current) {
      suppressAutocompleteRef.current = false;
      return;
    }
    const trimmed = query.trim();
    if (!isAuthenticated || trimmed.length < 2 || streaming) {
      setSuggestions([]);
      return;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const items = await searchWordInDatabase(trimmed);
        if (!cancelled) {
          setSuggestions(items.slice(0, 6));
          setShowSuggestions(items.length > 0);
        }
      } catch {
        if (!cancelled) {
          setSuggestions([]);
        }
      }
    }, 280);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [isAuthenticated, query, streaming]);

  const playPronunciation = (
    rawUrl: string | undefined,
    wordText: string,
    accent: "UK" | "US"
  ) => {
    playPronunciationWithFallback(rawUrl, wordText, accent, BACKEND_URL);
  };

  const toggleId = (
    id: string,
    list: string[],
    setter: (next: string[]) => void
  ) => {
    hasUserEditedRef.current = true;
    setter(list.includes(id) ? list.filter((x) => x !== id) : [...list, id]);
  };

  const resultPronunciations = useMemo(
    () => resolvePronunciations(result),
    [result]
  );

  const { recommendedSenses, extraSenses } = useMemo(() => {
    if (!result) {
      return { recommendedSenses: [], extraSenses: [] };
    }
    const hasRecommended = result.senses.some((s) => s.recommended === true);
    if (!hasRecommended) {
      return { recommendedSenses: result.senses, extraSenses: [] };
    }
    return {
      recommendedSenses: result.senses.filter((s) => s.recommended === true),
      extraSenses: result.senses.filter((s) => s.recommended !== true),
    };
  }, [result]);

  const combinedPhrases = useMemo(() => {
    if (!result) return [];
    const idioms = (result.idioms ?? []).map((item) => ({
      kind: "idiom" as const,
      item,
    }));
    const phrasals = (result.phrasalVerbs ?? []).map((item) => ({
      kind: "phrasal_verb" as const,
      item,
    }));
    return [...idioms, ...phrasals];
  }, [result]);

  return (
    <div className="space-y-5">
      {/* Search Bar */}
      <div className="rounded-2xl border border-ink-200/80 bg-white p-5 shadow-card">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-sm font-bold text-ink-900 sm:text-base">
              {lockedListId
                ? `Tra cứu & thêm từ vào "${lockedListTitle || "danh sách"}"`
                : "Tra từ điển thông minh (Oxford / Merriam-Webster + AI)"}
            </h2>
            <p className="mt-0.5 text-xs text-ink-500">
              Hệ thống tự động kiểm tra kho dữ liệu, cào từ điển chuẩn và dùng AI lọc nét nghĩa, hoàn cảnh sử dụng &amp; collocations.
            </p>
          </div>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            runLookup(query);
          }}
          className="relative mt-4 flex flex-col gap-2 sm:flex-row"
        >
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute top-3 left-3.5 h-4 w-4 text-ink-400" />
            <input
              type="text"
              value={query}
              onFocus={() => {
                if (suggestions.length > 0) setShowSuggestions(true);
              }}
              onBlur={() => {
                setTimeout(() => setShowSuggestions(false), 180);
              }}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Nhập từ hoặc cụm từ tiếng Anh (VD: resilient, mitigate, take off)..."
              className="w-full rounded-xl border border-ink-200 bg-ink-50/40 py-2.5 pr-4 pl-10 text-sm text-ink-900 focus:border-brand-500 focus:bg-white focus:outline-hidden"
            />

            {/* Quick DB Autocomplete Dropdown */}
            {showSuggestions && suggestions.length > 0 && (
              <div className="absolute right-0 left-0 z-30 mt-1.5 overflow-hidden rounded-xl border border-ink-200 bg-white shadow-lg">
                <div className="border-b border-ink-100 bg-ink-50/70 px-3 py-1.5 text-[11px] font-semibold text-ink-500">
                  Gợi ý nhanh từ kho dữ liệu
                </div>
                {suggestions.map((item) => {
                  const displayWord =
                    item.word ||
                    item.normalizedWord ||
                    item.rawWord ||
                    item.rawInputWord ||
                    "";
                  const sugPron = resolvePronunciations(item);
                  const displayIpa = sugPron.uk.ipa || sugPron.us.ipa;
                  return (
                    <button
                      key={item.vocabularyId || item.id || displayWord}
                      type="button"
                      onMouseDown={(e) => {
                        e.preventDefault();
                        runLookup(displayWord);
                      }}
                      className="flex w-full items-center justify-between px-3.5 py-2 text-left text-xs hover:bg-brand-50/60"
                    >
                      <div className="flex items-center gap-2">
                        <span className="font-bold text-ink-900">
                          {displayWord}
                        </span>
                        {displayIpa && (
                          <span className="text-ink-400">{displayIpa}</span>
                        )}
                      </div>
                      <span className="text-[11px] text-ink-500">
                        {item.availableSenses?.length ?? 0} nghĩa
                      </span>
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          <button
            type="submit"
            disabled={streaming || !query.trim()}
            className="inline-flex items-center justify-center gap-2 rounded-xl bg-brand-600 px-5 py-2.5 text-xs font-bold text-white shadow-sm transition hover:bg-brand-700 disabled:cursor-not-allowed disabled:opacity-50 sm:text-sm"
          >
            {streaming ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" /> Đang tra cứu...
              </>
            ) : (
              <>
                <Sparkles className="h-4 w-4" /> Tra cứu
              </>
            )}
          </button>
        </form>
      </div>

      {/* Live SSE Progress */}
      {streaming && progress && (
        <LookupStepProgress
          step={progress.step ?? progress.stage}
          stage={progress.stage}
          message={progress.message}
        />
      )}

      {/* Not Found State */}
      {notFound && (
        <div className="rounded-2xl border border-ink-200/80 bg-white p-6 shadow-card">
          <div className="flex items-start gap-3">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-coral-50 text-coral-600">
              <BookOpen className="h-5 w-5" />
            </div>
            <div className="flex-1">
              <h3 className="text-sm font-bold text-ink-900 sm:text-base">
                Không tìm thấy từ &ldquo;{notFound.word}&rdquo;
              </h3>
              <p className="mt-1 text-xs text-ink-600 sm:text-sm">
                {notFound.message}
              </p>

              {notFound.suggestions && notFound.suggestions.length > 0 && (
                <div className="mt-4">
                  <div className="text-xs font-semibold text-ink-500">
                    Có thể bạn đang tìm:
                  </div>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {notFound.suggestions.map((sug) => (
                      <button
                        key={sug}
                        type="button"
                        onClick={() => runLookup(sug)}
                        className="rounded-xl border border-brand-200 bg-brand-50/70 px-3 py-1.5 text-xs font-bold text-brand-700 transition hover:bg-brand-100"
                      >
                        {sug}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Auth Required State */}
      {authRequired && (
        <div className="rounded-2xl border border-brand-200 bg-brand-50/50 p-6 shadow-card">
          <div className="flex flex-col items-start justify-between gap-4 sm:flex-row sm:items-center">
            <div className="flex items-start gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-brand-100 text-brand-700">
                <LogIn className="h-5 w-5" />
              </div>
              <div>
                <h3 className="text-sm font-bold text-ink-900 sm:text-base">
                  Cần đăng nhập để tra cứu từ mới &ldquo;{authRequired.word}&rdquo;
                </h3>
                <p className="mt-1 text-xs text-ink-600 sm:text-sm">
                  {authRequired.message}
                </p>
              </div>
            </div>
            <Link
              href="/login"
              className="inline-flex shrink-0 items-center gap-2 rounded-xl bg-brand-600 px-4 py-2.5 text-xs font-bold text-white shadow-sm hover:bg-brand-700"
            >
              <LogIn className="h-4 w-4" /> Đăng nhập ngay
            </Link>
          </div>
        </div>
      )}

      {/* Rate Limited State */}
      {rateLimited && (
        <div className="rounded-2xl border border-honey-100 bg-honey-50/80 p-5 shadow-card">
          <div className="flex items-start gap-3">
            <Clock className="mt-0.5 h-5 w-5 shrink-0 text-honey-600" />
            <div className="flex-1">
              <h3 className="text-sm font-bold text-ink-900">
                Tạm thời giới hạn tốc độ tra cứu
              </h3>
              <p className="mt-1 text-xs text-ink-700 sm:text-sm">
                {rateLimited.message}
                {typeof rateLimited.retryAfterSeconds === "number" && (
                  <span className="font-bold">
                    {" "}
                    (Thử lại sau {rateLimited.retryAfterSeconds} giây)
                  </span>
                )}
              </p>
            </div>
          </div>
        </div>
      )}

      {/* Generic Error State */}
      {lookupError && (
        <div className="rounded-2xl border border-coral-200 bg-coral-50/70 p-5 shadow-card">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-start gap-3">
              <AlertCircle className="mt-0.5 h-5 w-5 shrink-0 text-coral-600" />
              <div>
                <h3 className="text-sm font-bold text-coral-700">
                  Không thể hoàn tất tra cứu
                </h3>
                <p className="mt-0.5 text-xs text-ink-700">
                  {lookupError.message}
                </p>
              </div>
            </div>
            {query.trim() && (
              <button
                type="button"
                onClick={() => runLookup(query)}
                className="inline-flex items-center gap-1.5 rounded-xl border border-coral-200 bg-white px-3.5 py-2 text-xs font-bold text-coral-700 hover:bg-coral-50"
              >
                <RefreshCw className="h-3.5 w-3.5" /> Thử lại
              </button>
            )}
          </div>
        </div>
      )}

      {/* Lookup Result */}
      {result && (
        <div className="space-y-5 animate-fade-up">
          {/* Word Overview Header */}
          <div className="rounded-2xl border border-ink-200/80 bg-white p-5 shadow-card sm:p-6">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <div className="flex flex-wrap items-center gap-2.5">
                  <h2 className="text-2xl font-extrabold tracking-tight text-ink-900 sm:text-3xl">
                    {result.word}
                  </h2>
                  {result.dataSource && (
                    <span className="rounded-full border border-ocean-100 bg-ocean-50 px-2.5 py-0.5 text-[11px] font-semibold text-ocean-700">
                      {formatDataSourceBadge(result.dataSource)}
                    </span>
                  )}
                  {result.matchedFrom &&
                    result.matchedFrom.toLowerCase() !==
                      result.word.toLowerCase() && (
                      <span className="rounded-full bg-ink-100 px-2.5 py-0.5 text-[11px] font-medium text-ink-600">
                        Dạng gốc của &ldquo;{result.matchedFrom}&rdquo;
                      </span>
                    )}
                </div>

                {result.commonMeaningVn && (
                  <p className="mt-1.5 text-sm font-semibold text-brand-700 sm:text-base">
                    {result.commonMeaningVn}
                  </p>
                )}

                <div className="mt-3 flex flex-wrap items-center gap-2.5">
                  {(resultPronunciations.uk.ipa ||
                    resultPronunciations.uk.audioUrl ||
                    result.word) && (
                    <button
                      type="button"
                      onClick={() =>
                        playPronunciation(
                          resultPronunciations.uk.audioUrl,
                          result.word,
                          "UK"
                        )
                      }
                      className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 bg-ink-50/70 px-3 py-1.5 text-xs font-semibold text-ink-700 transition hover:border-brand-300 hover:bg-brand-50 hover:text-brand-700"
                    >
                      <Volume2 className="h-3.5 w-3.5 text-brand-600" />
                      <span>UK</span>
                      {resultPronunciations.uk.ipa && (
                        <span className="font-mono text-ink-500">
                          {resultPronunciations.uk.ipa}
                        </span>
                      )}
                    </button>
                  )}

                  {(resultPronunciations.us.ipa ||
                    resultPronunciations.us.audioUrl ||
                    result.word) && (
                    <button
                      type="button"
                      onClick={() =>
                        playPronunciation(
                          resultPronunciations.us.audioUrl,
                          result.word,
                          "US"
                        )
                      }
                      className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 bg-ink-50/70 px-3 py-1.5 text-xs font-semibold text-ink-700 transition hover:border-brand-300 hover:bg-brand-50 hover:text-brand-700"
                    >
                      <Volume2 className="h-3.5 w-3.5 text-ocean-600" />
                      <span>US</span>
                      {resultPronunciations.us.ipa && (
                        <span className="font-mono text-ink-500">
                          {resultPronunciations.us.ipa}
                        </span>
                      )}
                    </button>
                  )}
                </div>
              </div>
            </div>

            {result.aiCurated === false && (
              <div className="mt-4 flex items-center gap-2 rounded-xl border border-ink-200 bg-ink-50 px-3.5 py-2 text-xs text-ink-600">
                <Info className="h-4 w-4 shrink-0 text-ink-400" />
                <span>
                  Đang hiển thị dữ liệu từ điển gốc (AI chưa biên tập thêm hoàn cảnh sử dụng cho từ này).
                </span>
              </div>
            )}
          </div>

          {/* Recommended Senses */}
          {recommendedSenses.length > 0 && (
            <section className="space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <h3 className="text-base font-bold text-ink-900">
                    Nghĩa cần học
                  </h3>
                  <span className="rounded-full bg-brand-100 px-2.5 py-0.5 text-[11px] font-bold text-brand-700">
                    {recommendedSenses.length} nghĩa
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      hasUserEditedRef.current = true;
                      const recIds = recommendedSenses.map((s) => s.id);
                      const allSelected = recIds.every((id) =>
                        selectedSenseIds.includes(id)
                      );
                      if (allSelected) {
                        setSelectedSenseIds((prev) =>
                          prev.filter((id) => !recIds.includes(id))
                        );
                      } else {
                        setSelectedSenseIds((prev) =>
                          Array.from(new Set([...prev, ...recIds]))
                        );
                      }
                    }}
                    className="rounded-lg border border-ink-200 bg-white px-2.5 py-1 text-xs font-semibold text-ink-700 hover:bg-ink-50"
                  >
                    {recommendedSenses.every((s) =>
                      selectedSenseIds.includes(s.id)
                    )
                      ? "Bỏ chọn nhóm này"
                      : "Chọn tất cả nhóm này"}
                  </button>
                </div>
              </div>

              <div className="space-y-3">
                {recommendedSenses.map((sense) => (
                  <CuratedSenseCard
                    key={sense.id}
                    sense={sense}
                    checked={selectedSenseIds.includes(sense.id)}
                    onToggle={(id) =>
                      toggleId(id, selectedSenseIds, setSelectedSenseIds)
                    }
                  />
                ))}
              </div>
            </section>
          )}

          {/* Extra / Less Common Senses Accordion */}
          {extraSenses.length > 0 && (
            <section className="space-y-3">
              <button
                type="button"
                onClick={() => setShowAllSenses((prev) => !prev)}
                className="flex w-full items-center justify-between rounded-2xl border border-ink-200/80 bg-white px-5 py-3.5 text-left text-xs font-bold text-ink-700 shadow-2xs transition hover:border-brand-300 hover:text-brand-700 sm:text-sm"
              >
                <span>
                  Xem thêm {extraSenses.length} nghĩa ít phổ biến hơn
                </span>
                {showAllSenses ? (
                  <ChevronUp className="h-4 w-4 shrink-0" />
                ) : (
                  <ChevronDown className="h-4 w-4 shrink-0" />
                )}
              </button>

              {showAllSenses && (
                <div className="space-y-3">
                  {extraSenses.map((sense) => (
                    <CuratedSenseCard
                      key={sense.id}
                      sense={sense}
                      checked={selectedSenseIds.includes(sense.id)}
                      onToggle={(id) =>
                        toggleId(id, selectedSenseIds, setSelectedSenseIds)
                      }
                    />
                  ))}
                </div>
              )}
            </section>
          )}

          {/* Idioms & Phrasal Verbs */}
          {combinedPhrases.length > 0 && (
            <section className="space-y-3">
              <div className="flex items-center gap-2">
                <h3 className="text-base font-bold text-ink-900">
                  Idioms &amp; Phrasal Verbs thông dụng
                </h3>
                <span className="rounded-full bg-plum-50 px-2.5 py-0.5 text-[11px] font-bold text-plum-600">
                  {combinedPhrases.length} cụm từ
                </span>
              </div>

              <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
                {combinedPhrases.map(({ kind, item }) => {
                  const isIdiom = kind === "idiom";
                  const checked = isIdiom
                    ? selectedIdiomIds.includes(item.id)
                    : selectedPhrasalVerbIds.includes(item.id);
                  return (
                    <CuratedPhraseCard
                      key={`${kind}-${item.id}`}
                      kind={kind}
                      item={item}
                      checked={checked}
                      onToggle={(id) =>
                        isIdiom
                          ? toggleId(id, selectedIdiomIds, setSelectedIdiomIds)
                          : toggleId(
                              id,
                              selectedPhrasalVerbIds,
                              setSelectedPhrasalVerbIds
                            )
                      }
                    />
                  );
                })}
              </div>
            </section>
          )}

          {/* Save Bar */}
          <LookupSaveBar
            vocabularyId={result.vocabularyId}
            selectedSenseIds={selectedSenseIds}
            selectedIdiomIds={selectedIdiomIds}
            selectedPhrasalVerbIds={selectedPhrasalVerbIds}
            userNote={userNote}
            onUserNoteChange={handleUserNoteChange}
            myLists={myLists}
            loadingLists={loadingLists}
            targetListValue={targetListValue}
            onTargetListChange={handleTargetListChange}
            newListTitle={newListTitle}
            onNewListTitleChange={setNewListTitle}
            existingInLists={result.existingInLists}
            lockedListId={lockedListId}
            lockedListTitle={lockedListTitle}
            isAuthenticated={isAuthenticated}
            onSaved={handleWorkspaceSaved}
            onListsUpdated={loadMyLists}
          />
        </div>
      )}
    </div>
  );
}
