"use client";

import { useEffect, useState } from "react";
import { Check, Lightbulb, Sparkles, Volume2, X } from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type {
  SenseExampleItemDto,
  SenseItemDto,
  SenseRelatedWordItemDto,
  VocabularyListItemResponse,
} from "../../types/customList";
import {
  formatDataSourceBadge,
  getDefaultSelectedSenseIds,
  playPronunciationWithFallback,
  resolveItemDisplayWord,
  resolvePronunciations,
} from "./customListUtils";

function resolveSenseExamples(sense: SenseItemDto): { en: string; vn?: string }[] {
  const candidates: SenseExampleItemDto[] = [];
  if (sense.exampleEn?.trim()) {
    candidates.push({
      en: sense.exampleEn.trim(),
      vn: sense.exampleVn?.trim() || undefined,
    });
  }
  for (const ex of sense.examples ?? []) {
    if (ex?.en?.trim()) {
      candidates.push({ en: ex.en.trim(), vn: ex.vn?.trim() || undefined });
    }
  }
  (sense.examplesEn ?? []).forEach((en, idx) => {
    if (en?.trim()) {
      candidates.push({
        en: en.trim(),
        vn: sense.examplesVn?.[idx]?.trim() || undefined,
      });
    }
  });

  const seen = new Set<string>();
  const deduped: { en: string; vn?: string }[] = [];
  for (const ex of candidates) {
    const en = ex.en?.trim();
    if (!en) continue;
    const key = en.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    deduped.push({ en, vn: ex.vn?.trim() || undefined });
  }
  return deduped;
}

function resolveRelatedWords(
  items?: SenseRelatedWordItemDto[],
  fallback?: string[]
): { label: string; meaningVn?: string }[] {
  if (items && items.length > 0) {
    return items
      .map((item) => ({
        label:
          item.word ??
          item.synonymWord ??
          item.antonymWord ??
          item.text ??
          "",
        meaningVn: item.meaningVn,
      }))
      .filter((x) => Boolean(x.label));
  }
  return (fallback ?? [])
    .filter((x) => Boolean(x?.trim()))
    .map((label) => ({ label }));
}

export function SenseSelectionDrawer({
  item,
  isOwner,
  maxQuestionsPerSense = 9,
  maxQuestionsPerPhrase = 5,
  dailyCallsRemaining,
  onClose,
  onSaveSelection,
  onGenerateMoreForSense,
  onGenerateMoreForIdiom,
  onGenerateMoreForPhrasalVerb,
}: {
  item: VocabularyListItemResponse | null;
  isOwner: boolean;
  maxQuestionsPerSense?: number;
  maxQuestionsPerPhrase?: number;
  dailyCallsRemaining?: number;
  onClose: () => void;
  onSaveSelection: (
    itemId: string,
    payload: {
      selectedSenseIds: string[];
      selectedIdiomIds: string[];
      selectedPhrasalVerbIds: string[];
    }
  ) => Promise<void>;
  onGenerateMoreForSense?: (senseId: string) => Promise<void>;
  onGenerateMoreForIdiom?: (idiomId: string) => Promise<void>;
  onGenerateMoreForPhrasalVerb?: (phrasalVerbId: string) => Promise<void>;
}) {
  const [selectedSenseIds, setSelectedSenseIds] = useState<string[]>(
    item?.selectedSenseIds ?? []
  );
  const [selectedIdiomIds, setSelectedIdiomIds] = useState<string[]>(
    item?.selectedIdiomIds ?? []
  );
  const [selectedPhrasalVerbIds, setSelectedPhrasalVerbIds] = useState<
    string[]
  >(item?.selectedPhrasalVerbIds ?? []);
  const [saving, setSaving] = useState(false);
  const [generatingTargetId, setGeneratingTargetId] = useState<string | null>(
    null
  );
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    setSelectedSenseIds(item?.selectedSenseIds ?? []);
    setSelectedIdiomIds(item?.selectedIdiomIds ?? []);
    setSelectedPhrasalVerbIds(item?.selectedPhrasalVerbIds ?? []);
    setActionError(null);
  }, [
    item?.id,
    item?.selectedSenseIds,
    item?.selectedIdiomIds,
    item?.selectedPhrasalVerbIds,
  ]);

  if (!item) return null;

  const toggleId = (
    id: string,
    list: string[],
    setter: (next: string[]) => void
  ) => {
    if (!isOwner) return;
    if (list.includes(id)) {
      setter(list.filter((x) => x !== id));
    } else {
      setter([...list, id]);
    }
  };

  const handleSelectDefaultCefr = () => {
    if (!isOwner) return;
    setSelectedSenseIds(getDefaultSelectedSenseIds(item.availableSenses));
  };

  const handleSelectAllSenses = () => {
    if (!isOwner) return;
    setSelectedSenseIds(item.availableSenses.map((s) => s.id));
  };

  const handleSave = async () => {
    setSaving(true);
    setActionError(null);
    try {
      await onSaveSelection(item.id, {
        selectedSenseIds,
        selectedIdiomIds,
        selectedPhrasalVerbIds,
      });
      onClose();
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setActionError(msg || "Không thể lưu lựa chọn lúc này.");
    } finally {
      setSaving(false);
    }
  };

  const displayWord = resolveItemDisplayWord(item);
  const { uk, us } = resolvePronunciations(item);
  const totalSelectedCount =
    selectedSenseIds.length +
    selectedIdiomIds.length +
    selectedPhrasalVerbIds.length;

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-ink-900/40 backdrop-blur-xs">
      <div className="flex h-full w-full max-w-2xl flex-col bg-white shadow-2xl">
        {/* Header */}
        <div className="flex items-start justify-between border-b border-ink-100 px-6 py-4">
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-xl font-extrabold text-ink-900">
                {displayWord}
              </h2>
              {item.dataSource && (
                <span className="rounded-full bg-ocean-50 px-2.5 py-0.5 text-[11px] font-semibold text-ocean-700 border border-ocean-200">
                  Nguồn: {formatDataSourceBadge(item.dataSource)}
                </span>
              )}
            </div>
            <div className="mt-1 flex items-center gap-4 text-xs text-ink-500">
              {(uk.ipa || uk.audioUrl) && (
                <button
                  type="button"
                  onClick={() =>
                    playPronunciationWithFallback(
                      uk.audioUrl,
                      displayWord,
                      "UK",
                      BACKEND_URL
                    )
                  }
                  className="inline-flex items-center gap-1 hover:text-brand-600"
                >
                  <Volume2 className="h-3.5 w-3.5" /> UK{" "}
                  {uk.ipa ? uk.ipa : ""}
                </button>
              )}
              {(us.ipa || us.audioUrl) && (
                <button
                  type="button"
                  onClick={() =>
                    playPronunciationWithFallback(
                      us.audioUrl,
                      displayWord,
                      "US",
                      BACKEND_URL
                    )
                  }
                  className="inline-flex items-center gap-1 hover:text-brand-600"
                >
                  <Volume2 className="h-3.5 w-3.5" /> US{" "}
                  {us.ipa ? us.ipa : ""}
                </button>
              )}
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-ink-400 hover:bg-ink-100 hover:text-ink-700"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Body */}
        <div className="flex-1 space-y-6 overflow-y-auto px-6 py-5">
          {actionError && (
            <div className="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs font-medium text-rose-700">
              {actionError}
            </div>
          )}

          {/* Senses Section */}
          <div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 className="text-sm font-bold text-ink-900">
                  Chọn nét nghĩa (Senses) cần học ({selectedSenseIds.length}/
                  {item.availableSenses.length})
                </h3>
                <p className="text-xs text-ink-500">
                  Mặc định chọn các nghĩa phổ biến (A1–B2). Bạn có thể bật thêm
                  nghĩa C1–C2.
                </p>
              </div>
              {isOwner && (
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={handleSelectDefaultCefr}
                    className="rounded-lg border border-ink-200 px-2.5 py-1 text-xs font-semibold text-ink-700 hover:bg-ink-50"
                  >
                    Chỉ chọn A1–B2
                  </button>
                  <button
                    type="button"
                    onClick={handleSelectAllSenses}
                    className="rounded-lg border border-ink-200 px-2.5 py-1 text-xs font-semibold text-ink-700 hover:bg-ink-50"
                  >
                    Chọn tất cả
                  </button>
                </div>
              )}
            </div>

            <div className="mt-3 space-y-3">
              {item.availableSenses.map((sense) => {
                const checked = selectedSenseIds.includes(sense.id);
                const examples = resolveSenseExamples(sense);
                const synonyms = resolveRelatedWords(
                  sense.synonymItems,
                  sense.synonyms
                );
                const antonyms = resolveRelatedWords(
                  sense.antonymItems,
                  sense.antonyms
                );
                const currentCount = sense.questionCount ?? 0;
                const atCap = currentCount >= maxQuestionsPerSense;
                const quotaExhausted =
                  dailyCallsRemaining !== undefined && dailyCallsRemaining <= 0;
                return (
                  <div
                    key={sense.id}
                    onClick={() =>
                      toggleId(sense.id, selectedSenseIds, setSelectedSenseIds)
                    }
                    className={`cursor-pointer rounded-xl border p-4 transition-all ${
                      checked
                        ? "border-brand-500 bg-brand-50/40"
                        : "border-ink-200 bg-white hover:border-ink-300"
                    }`}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-center gap-2">
                        <span
                          className={`flex h-5 w-5 items-center justify-center rounded-md border text-white ${
                            checked
                              ? "border-brand-600 bg-brand-600"
                              : "border-ink-300 bg-white"
                          }`}
                        >
                          {checked && <Check className="h-3.5 w-3.5" />}
                        </span>
                        {sense.cefrLevel && (
                          <span className="rounded-md bg-brand-100 px-2 py-0.5 text-xs font-bold text-brand-700">
                            {sense.cefrLevel}
                          </span>
                        )}
                        {sense.partOfSpeech && (
                          <span className="text-xs font-semibold italic text-ink-600">
                            {sense.partOfSpeech}
                          </span>
                        )}
                        <span className="text-[11px] text-ink-400">
                          • {currentCount}/{maxQuestionsPerSense} câu hỏi AI
                        </span>
                      </div>

                      {isOwner && onGenerateMoreForSense && (
                        <button
                          type="button"
                          disabled={
                            generatingTargetId === sense.id ||
                            atCap ||
                            quotaExhausted
                          }
                          onClick={async (e) => {
                            e.stopPropagation();
                            setActionError(null);
                            setGeneratingTargetId(sense.id);
                            try {
                              await onGenerateMoreForSense(sense.id);
                            } catch (err: unknown) {
                              const msg = (
                                err as {
                                  response?: { data?: { message?: string } };
                                }
                              )?.response?.data?.message;
                              setActionError(
                                msg ||
                                  "Không thể tạo thêm câu hỏi AI cho nghĩa này."
                              );
                            } finally {
                              setGeneratingTargetId(null);
                            }
                          }}
                          className="inline-flex items-center gap-1 rounded-lg border border-brand-200 bg-white px-2.5 py-1 text-[11px] font-semibold text-brand-700 hover:bg-brand-50 disabled:cursor-not-allowed disabled:opacity-50"
                        >
                          <Sparkles className="h-3 w-3" />
                          {generatingTargetId === sense.id
                            ? "Đang tạo..."
                            : atCap
                              ? "Đã đủ tối đa"
                              : quotaExhausted
                                ? "Hết lượt AI"
                                : "+3 câu hỏi AI"}
                        </button>
                      )}
                    </div>

                    <p className="mt-2 text-sm font-semibold text-ink-900">
                      {sense.definitionEn}
                    </p>
                    {sense.definitionVn && (
                      <p className="mt-0.5 text-xs font-medium text-brand-700">
                        → {sense.definitionVn}
                      </p>
                    )}

                    {sense.usageContextVn && (
                      <div className="mt-2 flex items-start gap-1.5 rounded-lg border border-honey-100 bg-honey-50/75 px-2.5 py-1.5 text-xs text-ink-800">
                        <Lightbulb className="mt-0.5 h-3.5 w-3.5 shrink-0 text-honey-600" />
                        <div>
                          <span className="font-bold text-honey-600">
                            Hoàn cảnh sử dụng:{" "}
                          </span>
                          <span>{sense.usageContextVn}</span>
                        </div>
                      </div>
                    )}

                    {examples.length > 0 && (
                      <div className="mt-2 space-y-1.5 border-l-2 border-ink-200 pl-2.5 text-xs">
                        {examples.map((ex, idx) => (
                          <div key={idx}>
                            <p className="italic text-ink-700">
                              &ldquo;{ex.en}&rdquo;
                            </p>
                            {ex.vn && (
                              <p className="mt-0.5 text-ink-500">{ex.vn}</p>
                            )}
                          </div>
                        ))}
                      </div>
                    )}

                    {((sense.collocationItems && sense.collocationItems.length > 0) ||
                      (sense.collocations && sense.collocations.length > 0)) && (
                      <div className="mt-2.5 flex flex-wrap items-center gap-1.5">
                        <span className="text-[10px] font-bold uppercase tracking-wide text-ink-500">
                          Collocations:
                        </span>
                        {sense.collocationItems && sense.collocationItems.length > 0
                          ? sense.collocationItems.slice(0, 6).map((col, idx) => {
                              const label =
                                col.phrase ||
                                col.collocation ||
                                col.collocationWord ||
                                col.text ||
                                "";
                              const meaning = col.meaningVn || col.collocationVn;
                              if (!label) return null;
                              return (
                                <span
                                  key={`${label}-${idx}`}
                                  className="rounded-md border border-ocean-100 bg-ocean-50 px-2 py-0.5 text-[11px] text-ocean-700"
                                >
                                  <span className="font-semibold">{label}</span>
                                  {meaning && (
                                    <span className="ml-1 text-ocean-600/80">
                                      ({meaning})
                                    </span>
                                  )}
                                </span>
                              );
                            })
                          : sense.collocations?.slice(0, 6).map((col, idx) => (
                              <span
                                key={`${col}-${idx}`}
                                className="rounded-md border border-ocean-100 bg-ocean-50 px-2 py-0.5 text-[11px] font-medium text-ocean-700"
                              >
                                {col}
                              </span>
                            ))}
                      </div>
                    )}

                    {(synonyms.length > 0 || antonyms.length > 0) && (
                      <div className="mt-2.5 flex flex-wrap gap-1.5">
                        {synonyms.slice(0, 5).map((syn, idx) => (
                          <span
                            key={`${syn.label}-${idx}`}
                            className="inline-flex items-center gap-1 rounded-md bg-emerald-50 px-2 py-0.5 text-[11px] text-emerald-700"
                          >
                            <span>≈ {syn.label}</span>
                            {syn.meaningVn && (
                              <span className="text-emerald-600/80">
                                ({syn.meaningVn})
                              </span>
                            )}
                          </span>
                        ))}
                        {antonyms.slice(0, 4).map((ant, idx) => (
                          <span
                            key={`${ant.label}-${idx}`}
                            className="inline-flex items-center gap-1 rounded-md bg-coral-50 px-2 py-0.5 text-[11px] text-coral-700"
                          >
                            <span>≠ {ant.label}</span>
                            {ant.meaningVn && (
                              <span className="text-coral-600/80">
                                ({ant.meaningVn})
                              </span>
                            )}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          {/* Idioms Section */}
          {item.availableIdioms.length > 0 && (
            <div>
              <h3 className="text-sm font-bold text-ink-900">
                Idioms ({selectedIdiomIds.length}/{item.availableIdioms.length})
              </h3>
              <div className="mt-2 space-y-2">
                {item.availableIdioms.map((idm) => {
                  const checked = selectedIdiomIds.includes(idm.id);
                  const currentCount = idm.questionCount ?? 0;
                  const atCap = currentCount >= maxQuestionsPerPhrase;
                  const quotaExhausted =
                    dailyCallsRemaining !== undefined && dailyCallsRemaining <= 0;
                  return (
                    <div
                      key={idm.id}
                      onClick={() =>
                        toggleId(
                          idm.id,
                          selectedIdiomIds,
                          setSelectedIdiomIds
                        )
                      }
                      className={`cursor-pointer rounded-xl border p-3 ${
                        checked
                          ? "border-brand-500 bg-brand-50/40"
                          : "border-ink-200 bg-white"
                      }`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-semibold text-xs text-ink-900">
                            {idm.phrase}
                          </span>
                          <span className="text-[11px] text-ink-400">
                            • {currentCount}/{maxQuestionsPerPhrase} câu hỏi AI
                          </span>
                        </div>
                        {isOwner && onGenerateMoreForIdiom && (
                          <button
                            type="button"
                            disabled={
                              generatingTargetId === idm.id ||
                              atCap ||
                              quotaExhausted
                            }
                            onClick={async (e) => {
                              e.stopPropagation();
                              setActionError(null);
                              setGeneratingTargetId(idm.id);
                              try {
                                await onGenerateMoreForIdiom(idm.id);
                              } catch (err: unknown) {
                                const msg = (
                                  err as {
                                    response?: { data?: { message?: string } };
                                  }
                                )?.response?.data?.message;
                                setActionError(
                                  msg ||
                                    "Không thể tạo thêm câu hỏi AI cho idiom này."
                                );
                              } finally {
                                setGeneratingTargetId(null);
                              }
                            }}
                            className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-brand-200 bg-white px-2.5 py-1 text-[11px] font-semibold text-brand-700 hover:bg-brand-50 disabled:cursor-not-allowed disabled:opacity-50"
                          >
                            <Sparkles className="h-3 w-3" />
                            {generatingTargetId === idm.id
                              ? "Đang tạo..."
                              : atCap
                                ? "Đã đủ tối đa"
                                : quotaExhausted
                                  ? "Hết lượt AI"
                                  : "+2 câu hỏi AI"}
                          </button>
                        )}
                      </div>
                      <div className="mt-1 text-xs text-ink-600">
                        {idm.definitionEn || idm.meaningEn}
                      </div>
                      {(idm.definitionVn || idm.meaningVn) && (
                        <div className="text-xs text-brand-700">
                          → {idm.definitionVn || idm.meaningVn}
                        </div>
                      )}
                      {idm.usageContextVn && (
                        <div className="mt-1.5 rounded-lg border border-honey-100 bg-honey-50/75 px-2.5 py-1 text-[11px] text-ink-800">
                          <span className="font-bold text-honey-600">Hoàn cảnh sử dụng: </span>
                          {idm.usageContextVn}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Phrasal Verbs Section */}
          {item.availablePhrasalVerbs.length > 0 && (
            <div>
              <h3 className="text-sm font-bold text-ink-900">
                Phrasal Verbs ({selectedPhrasalVerbIds.length}/
                {item.availablePhrasalVerbs.length})
              </h3>
              <div className="mt-2 space-y-2">
                {item.availablePhrasalVerbs.map((pv) => {
                  const checked = selectedPhrasalVerbIds.includes(pv.id);
                  const currentCount = pv.questionCount ?? 0;
                  const atCap = currentCount >= maxQuestionsPerPhrase;
                  const quotaExhausted =
                    dailyCallsRemaining !== undefined && dailyCallsRemaining <= 0;
                  return (
                    <div
                      key={pv.id}
                      onClick={() =>
                        toggleId(
                          pv.id,
                          selectedPhrasalVerbIds,
                          setSelectedPhrasalVerbIds
                        )
                      }
                      className={`cursor-pointer rounded-xl border p-3 ${
                        checked
                          ? "border-brand-500 bg-brand-50/40"
                          : "border-ink-200 bg-white"
                      }`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-semibold text-xs text-ink-900">
                            {pv.phrase}
                          </span>
                          <span className="text-[11px] text-ink-400">
                            • {currentCount}/{maxQuestionsPerPhrase} câu hỏi AI
                          </span>
                        </div>
                        {isOwner && onGenerateMoreForPhrasalVerb && (
                          <button
                            type="button"
                            disabled={
                              generatingTargetId === pv.id ||
                              atCap ||
                              quotaExhausted
                            }
                            onClick={async (e) => {
                              e.stopPropagation();
                              setActionError(null);
                              setGeneratingTargetId(pv.id);
                              try {
                                await onGenerateMoreForPhrasalVerb(pv.id);
                              } catch (err: unknown) {
                                const msg = (
                                  err as {
                                    response?: { data?: { message?: string } };
                                  }
                                )?.response?.data?.message;
                                setActionError(
                                  msg ||
                                    "Không thể tạo thêm câu hỏi AI cho phrasal verb này."
                                );
                              } finally {
                                setGeneratingTargetId(null);
                              }
                            }}
                            className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-brand-200 bg-white px-2.5 py-1 text-[11px] font-semibold text-brand-700 hover:bg-brand-50 disabled:cursor-not-allowed disabled:opacity-50"
                          >
                            <Sparkles className="h-3 w-3" />
                            {generatingTargetId === pv.id
                              ? "Đang tạo..."
                              : atCap
                                ? "Đã đủ tối đa"
                                : quotaExhausted
                                  ? "Hết lượt AI"
                                  : "+2 câu hỏi AI"}
                          </button>
                        )}
                      </div>
                      <div className="mt-1 text-xs text-ink-600">
                        {pv.definitionEn || pv.meaningEn}
                      </div>
                      {(pv.definitionVn || pv.meaningVn) && (
                        <div className="text-xs text-brand-700">
                          → {pv.definitionVn || pv.meaningVn}
                        </div>
                      )}
                      {pv.usageContextVn && (
                        <div className="mt-1.5 rounded-lg border border-honey-100 bg-honey-50/75 px-2.5 py-1 text-[11px] text-ink-800">
                          <span className="font-bold text-honey-600">Hoàn cảnh sử dụng: </span>
                          {pv.usageContextVn}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-end gap-2 border-t border-ink-100 px-6 py-4">
          <button
            type="button"
            onClick={onClose}
            className="rounded-xl px-4 py-2 text-xs font-semibold text-ink-600 hover:bg-ink-100"
          >
            Đóng
          </button>
          {isOwner && (
            <button
              type="button"
              disabled={saving || totalSelectedCount === 0}
              onClick={handleSave}
              className="rounded-xl bg-brand-600 px-5 py-2 text-xs font-semibold text-white hover:bg-brand-700 disabled:opacity-50"
            >
              {saving ? "Đang lưu..." : "Lưu lựa chọn"}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
