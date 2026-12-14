"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import Link from "next/link";
import {
  AlertCircle,
  ArrowLeft,
  CheckCircle2,
  CopyPlus,
  Loader2,
  Play,
  Settings2,
  Share2,
  Sparkles,
  Trash2,
  Volume2,
} from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type { VocabularyListDetailResponse } from "@/features/vocabulary/types/customList";
import {
  cloneCustomVocabularyList,
  fetchCustomVocabularyListDetail,
  finalizeCustomListAndGenerateQuestions,
  generateMoreQuestionsForSense,
  removeWordFromCustomList,
  shareCustomVocabularyList,
  updateCustomListItemSelection,
} from "@/features/vocabulary/services/customVocabularyListService";
import { SenseSelectionDrawer } from "@/features/vocabulary/components/custom-lists/SenseSelectionDrawer";
import { ShareCustomListModal } from "@/features/vocabulary/components/custom-lists/ShareCustomListModal";
import { NotificationBellDropdown } from "@/features/vocabulary/components/custom-lists/NotificationBellDropdown";
import { VocabularyLookupWorkspace } from "@/features/vocabulary/components/lookup";
import {
  formatDataSourceBadge,
  playPronunciationWithFallback,
  resolveIsOwner,
  resolveItemDisplayWord,
  resolvePronunciations,
} from "@/features/vocabulary/components/custom-lists/customListUtils";
import { CUSTOM_LIST_AI_QUESTIONS_ENABLED } from "@/features/vocabulary/constants/featureFlags";

export default function CustomVocabularyListDetailPage() {
  const params = useParams<{ id: string }>();
  const searchParams = useSearchParams();
  const router = useRouter();
  const listId = params.id;
  const shareToken = searchParams.get("shareToken") || undefined;

  const [detail, setDetail] = useState<VocabularyListDetailResponse | null>(
    null
  );
  const isOwner = resolveIsOwner(detail);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeItemId, setActiveItemId] = useState<string | null>(null);
  const activeItem =
    detail?.items.find((it) => it.id === activeItemId) ?? null;
  const [shareOpen, setShareOpen] = useState(false);
  const [finalizing, setFinalizing] = useState(false);
  const [cloning, setCloning] = useState(false);

  const loadDetail = useCallback(async () => {
    try {
      setLoadError(null);
      const data = await fetchCustomVocabularyListDetail(listId, shareToken);
      setDetail(data);
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      setLoadError(msg || "Không thể tải danh sách từ vựng này.");
    } finally {
      setLoading(false);
    }
  }, [listId, shareToken]);

  useEffect(() => {
    loadDetail();
  }, [loadDetail]);

  const handleFinalize = async () => {
    setFinalizing(true);
    try {
      await finalizeCustomListAndGenerateQuestions(listId);
      await loadDetail();
    } finally {
      setFinalizing(false);
    }
  };

  const handleClone = async () => {
    setCloning(true);
    try {
      const cloned = await cloneCustomVocabularyList(listId, shareToken);
      router.push(`/vocabulary/lists/${cloned.id}`);
    } finally {
      setCloning(false);
    }
  };

  if (loading) {
    return (
      <div className="mx-auto max-w-[1100px] p-8 text-center text-sm text-ink-500">
        Đang tải chi tiết danh sách từ vựng...
      </div>
    );
  }

  if (loadError || !detail) {
    return (
      <div className="mx-auto max-w-[600px] p-8 text-center">
        <p className="text-sm font-semibold text-rose-600">
          {loadError || "Không tìm thấy danh sách từ vựng."}
        </p>
        <Link
          href="/vocabulary/lists"
          className="mt-4 inline-flex items-center gap-1 text-xs font-semibold text-brand-700 hover:underline"
        >
          Quay lại danh sách
        </Link>
      </div>
    );
  }

  return (
    <div className="min-h-full bg-ink-50 text-ink-800">
      <div className="mx-auto max-w-[1100px] space-y-6 px-4 py-8 sm:px-8">
        {/* Header */}
        <div className="flex flex-wrap items-start justify-between gap-4 rounded-2xl border border-ink-200/80 bg-white p-6 shadow-card">
          <div>
            <Link
              href="/vocabulary/lists"
              className="inline-flex items-center gap-1 text-xs font-semibold text-ink-500 hover:text-brand-600"
            >
              <ArrowLeft className="h-3.5 w-3.5" /> Tất cả danh sách cá nhân
            </Link>
            <div className="mt-2 flex flex-wrap items-center gap-2">
              <h1 className="text-2xl font-extrabold text-ink-900">
                {detail.title}
              </h1>
              {detail.targetCefr && (
                <span className="rounded-full bg-brand-100 px-2.5 py-0.5 text-xs font-bold text-brand-700">
                  Mục tiêu {detail.targetCefr}
                </span>
              )}
              {CUSTOM_LIST_AI_QUESTIONS_ENABLED && (
                <span className="rounded-full bg-ink-100 px-2.5 py-0.5 text-xs font-semibold text-ink-700">
                  {detail.status === "ACTIVE"
                    ? "Đã tạo câu hỏi AI"
                    : detail.status === "GENERATING_QUESTIONS"
                      ? "Đang tạo câu hỏi AI..."
                      : "Bản nháp"}
                </span>
              )}
            </div>
            {detail.description && (
              <p className="mt-1 text-xs text-ink-500">{detail.description}</p>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <NotificationBellDropdown onRealtimeEvent={loadDetail} />

            {isOwner ? (
              <>
                <button
                  type="button"
                  onClick={() => setShareOpen(true)}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 bg-white px-3.5 py-2 text-xs font-semibold text-ink-700 hover:bg-ink-50"
                >
                  <Share2 className="h-4 w-4" /> Chia sẻ
                </button>
                {CUSTOM_LIST_AI_QUESTIONS_ENABLED && (
                  <button
                    type="button"
                    disabled={finalizing || detail.items.length === 0}
                    onClick={handleFinalize}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-ocean-600 px-4 py-2 text-xs font-bold text-white hover:bg-ocean-700 disabled:opacity-50"
                  >
                    <Sparkles className="h-4 w-4" />
                    {finalizing
                      ? "Đang gửi job AI..."
                      : "Chốt từ vựng & Tạo câu hỏi AI (Batch)"}
                  </button>
                )}
              </>
            ) : (
              <button
                type="button"
                disabled={cloning}
                onClick={handleClone}
                className="inline-flex items-center gap-1.5 rounded-xl border border-brand-200 bg-brand-50 px-3.5 py-2 text-xs font-bold text-brand-700 hover:bg-brand-100"
              >
                <CopyPlus className="h-4 w-4" />
                {cloning
                  ? "Đang sao chép..."
                  : "Sao chép (Clone) về danh sách của tôi"}
              </button>
            )}

            {CUSTOM_LIST_AI_QUESTIONS_ENABLED && (
              <Link
                href={`/vocabulary/lists/${detail.id}/practice${
                  shareToken ? `?shareToken=${shareToken}` : ""
                }`}
                className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2 text-xs font-bold text-white hover:bg-brand-700"
              >
                <Play className="h-4 w-4" /> Luyện tập Multiple Choice
              </Link>
            )}
          </div>
        </div>

        {/* Smart Lookup Word Adder (Only for Owner) */}
        {isOwner && (
          <VocabularyLookupWorkspace
            lockedListId={listId}
            lockedListTitle={detail.title}
            onSaved={loadDetail}
          />
        )}

        {/* Word Items List */}
        <div className="space-y-3">
          <h2 className="text-base font-bold text-ink-900">
            Danh sách từ vựng ({detail.items.length})
          </h2>

          {detail.items.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-ink-300 bg-white p-8 text-center text-xs text-ink-500">
              Chưa có từ vựng nào trong danh sách này. Hãy tra cứu từ vựng ở khung phía trên rồi chọn các nét nghĩa cần học để lưu vào danh sách.
            </div>
          ) : (
            detail.items.map((item) => {
              const selectedSenses = item.availableSenses.filter((s) =>
                item.selectedSenseIds.includes(s.id)
              );
              const displayWord = resolveItemDisplayWord(item);
              const { uk, us } = resolvePronunciations(item);
              return (
                <div
                  key={item.id}
                  className="rounded-2xl border border-ink-200/80 bg-white p-5 shadow-card"
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-lg font-extrabold text-ink-900">
                          {displayWord}
                        </span>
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
                            className="inline-flex items-center gap-1 rounded-md bg-ink-50 px-2 py-0.5 text-xs text-ink-600 hover:text-brand-600"
                          >
                            <Volume2 className="h-3 w-3" /> UK{" "}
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
                            className="inline-flex items-center gap-1 rounded-md bg-ink-50 px-2 py-0.5 text-xs text-ink-600 hover:text-brand-600"
                          >
                            <Volume2 className="h-3 w-3" /> US{" "}
                            {us.ipa ? us.ipa : ""}
                          </button>
                        )}
                        {item.dataSource && (
                          <span className="rounded-full bg-ocean-50 px-2.5 py-0.5 text-[11px] font-semibold text-ocean-700">
                            {formatDataSourceBadge(item.dataSource)}
                          </span>
                        )}
                        {item.crawlStatus === "PENDING_CRAWL" ||
                        item.crawlStatus === "ENRICHING_AI" ? (
                          <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2.5 py-0.5 text-xs font-semibold text-amber-700">
                            <Loader2 className="h-3 w-3 animate-spin" /> Đang
                            cào dữ liệu ngầm từ Oxford...
                          </span>
                        ) : item.crawlStatus === "FAILED" ? (
                          <span className="inline-flex items-center gap-1 rounded-full bg-red-50 px-2.5 py-0.5 text-xs font-semibold text-red-700">
                            <AlertCircle className="h-3 w-3" />{" "}
                            {item.crawlErrorMessage || "Không tìm thấy từ"}
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-700">
                            <CheckCircle2 className="h-3 w-3" /> Đã chọn{" "}
                            {item.selectedSenseIds.length}/
                            {item.availableSenses.length} nghĩa
                          </span>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center gap-2">
                      {(item.availableSenses.length > 0 ||
                        item.availableIdioms.length > 0 ||
                        item.availablePhrasalVerbs.length > 0) && (
                        <button
                          type="button"
                          onClick={() => setActiveItemId(item.id)}
                          className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 px-3 py-1.5 text-xs font-semibold text-ink-700 hover:bg-ink-50"
                        >
                          <Settings2 className="h-3.5 w-3.5" />{" "}
                          {CUSTOM_LIST_AI_QUESTIONS_ENABLED
                            ? "Chọn nghĩa CEFR / Idioms / Tạo thêm câu hỏi"
                            : "Chọn nghĩa CEFR / Idioms"}
                        </button>
                      )}
                      {isOwner && (
                        <button
                          type="button"
                          onClick={async () => {
                            await removeWordFromCustomList(listId, item.id);
                            await loadDetail();
                          }}
                          className="rounded-lg p-1.5 text-ink-400 hover:bg-red-50 hover:text-red-600"
                          title="Xoá từ khỏi danh sách"
                        >
                          <Trash2 className="h-4 w-4" />
                        </button>
                      )}
                    </div>
                  </div>

                  {selectedSenses.length > 0 && (
                    <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
                      {selectedSenses.map((s) => (
                        <div
                          key={s.id}
                          className="rounded-xl border border-ink-100 bg-ink-50/50 p-3 text-xs"
                        >
                          <div className="flex items-center gap-1.5">
                            {s.cefrLevel && (
                              <span className="rounded bg-brand-100 px-1.5 py-0.5 text-[10px] font-bold text-brand-700">
                                {s.cefrLevel}
                              </span>
                            )}
                            <span className="font-semibold italic text-ink-600">
                              {s.partOfSpeech}
                            </span>
                            {CUSTOM_LIST_AI_QUESTIONS_ENABLED && (
                              <span className="ml-auto text-[10px] text-ink-400">
                                {s.questionCount ?? 0} câu hỏi
                              </span>
                            )}
                          </div>
                          <p className="mt-1 font-medium text-ink-900">
                            {s.definitionEn}
                          </p>
                          {s.definitionVn && (
                            <p className="mt-0.5 text-brand-700">
                              → {s.definitionVn}
                            </p>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              );
            })
          )}
        </div>
      </div>

      <SenseSelectionDrawer
        item={activeItem}
        isOwner={isOwner}
        onClose={() => setActiveItemId(null)}
        onSaveSelection={async (itemId, payload) => {
          await updateCustomListItemSelection(listId, itemId, payload);
          await loadDetail();
        }}
        onGenerateMoreForSense={
          CUSTOM_LIST_AI_QUESTIONS_ENABLED
            ? async (senseId) => {
                await generateMoreQuestionsForSense(listId, senseId, 3);
                await loadDetail();
              }
            : undefined
        }
      />

      <ShareCustomListModal
        open={shareOpen}
        listId={detail.id}
        listTitle={detail.title}
        shareToken={detail.shareToken}
        shares={detail.shares}
        onClose={() => setShareOpen(false)}
        onShareSubmit={async (payload) => {
          await shareCustomVocabularyList(detail.id, payload);
          await loadDetail();
        }}
      />
    </div>
  );
}
