"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import Link from "next/link";
import {
  AlertCircle,
  ArrowLeft,
  BookOpen,
  CheckCircle2,
  Clock,
  CopyPlus,
  Headphones,
  Keyboard,
  Layers,
  ListChecks,
  Loader2,
  PenLine,
  Play,
  RefreshCw,
  Settings2,
  Share2,
  Sparkles,
  Trash2,
  Volume2,
} from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type {
  CustomListGenerationStatusResponse,
  VocabularyListDetailResponse,
} from "@/features/vocabulary/types/customList";
import {
  cloneCustomVocabularyList,
  fetchCustomListGenerationStatus,
  fetchCustomVocabularyListDetail,
  generateMoreQuestionsForIdiom,
  generateMoreQuestionsForPhrasalVerb,
  generateMoreQuestionsForSense,
  removeWordFromCustomList,
  shareCustomVocabularyList,
  triggerCustomListQuestionGeneration,
  updateCustomListItemSelection,
} from "@/features/vocabulary/services/customVocabularyListService";
import { SenseSelectionDrawer } from "@/features/vocabulary/components/custom-lists/SenseSelectionDrawer";
import { ShareCustomListModal } from "@/features/vocabulary/components/custom-lists/ShareCustomListModal";
import { NotificationBellDropdown } from "@/features/vocabulary/components/custom-lists/NotificationBellDropdown";
import { VocabularyLookupWorkspace } from "@/features/vocabulary/components/lookup";
import {
  formatDataSourceBadge,
  formatMasteryLabel,
  formatRelativeNextReview,
  playPronunciationWithFallback,
  resolveIsOwner,
  resolveItemDisplayWord,
  resolvePronunciations,
} from "@/features/vocabulary/components/custom-lists/customListUtils";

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
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  const [genStatus, setGenStatus] =
    useState<CustomListGenerationStatusResponse | null>(null);
  const [cooldownCountdown, setCooldownCountdown] = useState(0);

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
      const msg = (
        err as { response?: { data?: { message?: string } } }
      )?.response?.data?.message;
      setLoadError(msg || "Không thể tải danh sách từ vựng này.");
    } finally {
      setLoading(false);
    }
  }, [listId, shareToken]);

  const loadGenerationStatus = useCallback(
    async (signal?: AbortSignal) => {
      try {
        const status = await fetchCustomListGenerationStatus(
          listId,
          shareToken,
          signal
        );
        setGenStatus(status);
        setCooldownCountdown(status.cooldownRemainingSeconds ?? 0);
        return status;
      } catch {
        return null;
      }
    },
    [listId, shareToken]
  );

  useEffect(() => {
    const controller = new AbortController();
    let cancelled = false;
    (async () => {
      await loadDetail();
      if (!cancelled) {
        await loadGenerationStatus(controller.signal);
      }
    })();
    return () => {
      cancelled = true;
      controller.abort();
    };
  }, [loadDetail, loadGenerationStatus]);

  // Poll generation status ONLY while running === true
  useEffect(() => {
    if (!genStatus?.running) return;
    let active = true;
    const timer = setInterval(async () => {
      if (!active) return;
      const latest = await loadGenerationStatus();
      if (latest && !latest.running && active) {
        await loadDetail();
        if (latest.message) {
          setActionSuccess(latest.message);
        }
      }
    }, 1500);
    return () => {
      active = false;
      clearInterval(timer);
    };
  }, [genStatus?.running, loadGenerationStatus, loadDetail]);

  // Live cooldown countdown ticker
  useEffect(() => {
    if (cooldownCountdown <= 0) return;
    const timer = setInterval(() => {
      setCooldownCountdown((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [cooldownCountdown]);

  const handleGenerateQuestions = async () => {
    setFinalizing(true);
    setActionError(null);
    setActionSuccess(null);
    try {
      const res = await triggerCustomListQuestionGeneration(listId);
      if (res.message) {
        setActionSuccess(res.message);
      }
      await loadGenerationStatus();
      await loadDetail();
    } catch (err: unknown) {
      const msg = (
        err as { response?: { data?: { message?: string } } }
      )?.response?.data?.message;
      setActionError(msg || "Không thể khởi chạy tạo câu hỏi AI lúc này.");
      await loadGenerationStatus();
    } finally {
      setFinalizing(false);
    }
  };

  const handleClone = async () => {
    setCloning(true);
    setActionError(null);
    try {
      const cloned = await cloneCustomVocabularyList(listId, shareToken);
      router.push(`/vocabulary/lists/${cloned.id}`);
    } catch (err: unknown) {
      const msg = (
        err as { response?: { data?: { message?: string } } }
      )?.response?.data?.message;
      setActionError(msg || "Không thể sao chép danh sách này.");
    } finally {
      setCloning(false);
    }
  };

  const handleDeleteItem = async (itemId: string) => {
    setActionError(null);
    try {
      await removeWordFromCustomList(listId, itemId);
      await loadDetail();
      await loadGenerationStatus();
    } catch (err: unknown) {
      const msg = (
        err as { response?: { data?: { message?: string } } }
      )?.response?.data?.message;
      setActionError(msg || "Không thể xoá từ khỏi danh sách.");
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

  const totalItems = detail.items.length;
  const dueCount = detail.dueCount ?? 0;
  const newCount = detail.newCount ?? totalItems;
  const learningCount = detail.learningCount ?? 0;
  const reviewingCount = detail.reviewingCount ?? 0;
  const masteredCount = detail.masteredCount ?? 0;
  const masteryPercent = detail.masteryPercent ?? 0;

  const isRunning = Boolean(genStatus?.running);
  const remainingTargets = genStatus?.remainingTargets ?? 0;
  const nextBatchTargets = genStatus
    ? Math.min(remainingTargets, genStatus.maxTargetsPerTrigger)
    : 0;
  const quotaExhausted =
    genStatus !== null && genStatus.dailyCallsRemaining <= 0;
  const generateDisabled =
    finalizing ||
    isRunning ||
    totalItems === 0 ||
    (genStatus !== null && remainingTargets === 0) ||
    cooldownCountdown > 0 ||
    quotaExhausted;

  const practiceHref = (extraParams: string = "") => {
    const paramsObj = new URLSearchParams();
    if (shareToken) paramsObj.set("shareToken", shareToken);
    if (extraParams) {
      const parsed = new URLSearchParams(extraParams);
      parsed.forEach((v, k) => paramsObj.set(k, v));
    }
    const qs = paramsObj.toString();
    return `/vocabulary/lists/${detail.id}/practice${qs ? `?${qs}` : ""}`;
  };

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
              <span className="rounded-full bg-ink-100 px-2.5 py-0.5 text-xs font-semibold text-ink-700">
                {detail.status === "ACTIVE"
                  ? "Sẵn sàng ôn tập"
                  : detail.status === "GENERATING_QUESTIONS"
                    ? "Đang tạo câu hỏi AI..."
                    : detail.status === "PARTIAL_ERROR"
                      ? "Một phần AI lỗi (vẫn ôn được)"
                      : "Bản nháp (Sẵn sàng ôn 0-AI)"}
              </span>
            </div>
            {detail.description && (
              <p className="mt-1 text-xs text-ink-500">{detail.description}</p>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <NotificationBellDropdown
              onRealtimeEvent={async () => {
                await loadDetail();
                await loadGenerationStatus();
              }}
            />

            {isOwner ? (
              <button
                type="button"
                onClick={() => setShareOpen(true)}
                className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 bg-white px-3.5 py-2 text-xs font-semibold text-ink-700 hover:bg-ink-50"
              >
                <Share2 className="h-4 w-4" /> Chia sẻ
              </button>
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
          </div>
        </div>

        {/* Inline Feedback Banners */}
        {actionError && (
          <div className="flex items-start gap-2 rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 text-xs font-medium text-rose-700">
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
            <span>{actionError}</span>
          </div>
        )}
        {actionSuccess && (
          <div className="flex items-start gap-2 rounded-2xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs font-medium text-emerald-800">
            <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
            <span>{actionSuccess}</span>
          </div>
        )}

        {/* SRS Overview & Hybrid Practice Bar */}
        <div className="rounded-2xl border border-ink-200/80 bg-white p-5 shadow-card">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div className="space-y-1">
              <h2 className="text-sm font-extrabold text-ink-900">
                Ôn tập thông minh (SRS SM-2 + 0-AI & AI Ngữ cảnh)
              </h2>
              <p className="text-xs text-ink-500">
                Ôn ngay bất kỳ lúc nào với Flashcard, Gõ từ, Nghe &amp; Gõ hoặc
                Smart Mix — không cần chờ AI.
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {dueCount > 0 && (
                <Link
                  href={practiceHref("dueOnly=true")}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-coral-500 px-4 py-2 text-xs font-bold text-white shadow-sm hover:bg-coral-600"
                >
                  <Clock className="h-4 w-4" /> Ôn từ đến hạn ({dueCount})
                </Link>
              )}
              {totalItems > 0 ? (
                <Link
                  href={practiceHref("mode=SMART_MIX")}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2 text-xs font-bold text-white shadow-sm hover:bg-brand-700"
                >
                  <Play className="h-4 w-4" /> Luyện tập Smart Mix
                </Link>
              ) : (
                <span className="inline-flex cursor-not-allowed items-center gap-1.5 rounded-xl bg-ink-200 px-4 py-2 text-xs font-bold text-ink-500">
                  <Play className="h-4 w-4" /> Thêm từ để luyện tập
                </span>
              )}
            </div>
          </div>

          {/* SRS Stats Grid */}
          <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-5">
            <div className="rounded-xl border border-coral-100 bg-coral-50/60 px-3 py-2.5">
              <div className="text-[11px] font-semibold text-coral-700">
                Đến hạn ôn
              </div>
              <div className="mt-0.5 text-lg font-extrabold text-coral-800">
                {dueCount}
              </div>
            </div>
            <div className="rounded-xl border border-ink-100 bg-ink-50/70 px-3 py-2.5">
              <div className="text-[11px] font-semibold text-ink-500">
                Từ mới
              </div>
              <div className="mt-0.5 text-lg font-extrabold text-ink-800">
                {newCount}
              </div>
            </div>
            <div className="rounded-xl border border-amber-100 bg-amber-50/60 px-3 py-2.5">
              <div className="text-[11px] font-semibold text-amber-700">
                Đang học
              </div>
              <div className="mt-0.5 text-lg font-extrabold text-amber-800">
                {learningCount}
              </div>
            </div>
            <div className="rounded-xl border border-ocean-100 bg-ocean-50/60 px-3 py-2.5">
              <div className="text-[11px] font-semibold text-ocean-700">
                Đang ôn tập
              </div>
              <div className="mt-0.5 text-lg font-extrabold text-ocean-800">
                {reviewingCount}
              </div>
            </div>
            <div className="col-span-2 rounded-xl border border-emerald-100 bg-emerald-50/60 px-3 py-2.5 sm:col-span-1">
              <div className="text-[11px] font-semibold text-emerald-700">
                Đã thuộc ({masteryPercent}%)
              </div>
              <div className="mt-0.5 text-lg font-extrabold text-emerald-800">
                {masteredCount}/{totalItems}
              </div>
            </div>
          </div>

          {/* Quick Single-Mode Links */}
          {totalItems > 0 && (
            <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-ink-100 pt-3">
              <span className="text-[11px] font-semibold text-ink-500">
                Chế độ riêng:
              </span>
              <Link
                href={practiceHref("mode=FLASHCARD")}
                className="inline-flex items-center gap-1 rounded-lg border border-ink-200 bg-white px-2.5 py-1 text-xs font-semibold text-ink-700 hover:border-brand-300 hover:text-brand-700"
              >
                <BookOpen className="h-3.5 w-3.5" /> Flashcard
              </Link>
              <Link
                href={practiceHref("mode=MULTIPLE_CHOICE")}
                className="inline-flex items-center gap-1 rounded-lg border border-ink-200 bg-white px-2.5 py-1 text-xs font-semibold text-ink-700 hover:border-brand-300 hover:text-brand-700"
              >
                <ListChecks className="h-3.5 w-3.5" /> Trắc nghiệm
              </Link>
              <Link
                href={practiceHref("mode=FILL_BLANK")}
                className="inline-flex items-center gap-1 rounded-lg border border-ink-200 bg-white px-2.5 py-1 text-xs font-semibold text-ink-700 hover:border-brand-300 hover:text-brand-700"
              >
                <PenLine className="h-3.5 w-3.5" /> Điền chỗ trống
              </Link>
              <Link
                href={practiceHref("mode=TYPE_WORD")}
                className="inline-flex items-center gap-1 rounded-lg border border-ink-200 bg-white px-2.5 py-1 text-xs font-semibold text-ink-700 hover:border-brand-300 hover:text-brand-700"
              >
                <Keyboard className="h-3.5 w-3.5" /> Gõ từ
              </Link>
              <Link
                href={practiceHref("mode=LISTEN_TYPE")}
                className="inline-flex items-center gap-1 rounded-lg border border-ink-200 bg-white px-2.5 py-1 text-xs font-semibold text-ink-700 hover:border-brand-300 hover:text-brand-700"
              >
                <Headphones className="h-3.5 w-3.5" /> Nghe &amp; Gõ
              </Link>
            </div>
          )}
        </div>

        {/* Owner AI Question Generation Progress & Quota Panel */}
        {isOwner && genStatus && (
          <div className="rounded-2xl border border-ocean-200/80 bg-white p-5 shadow-card">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <Sparkles className="h-4 w-4 text-ocean-600" />
                  <h2 className="text-sm font-extrabold text-ink-900">
                    Ngân hàng câu hỏi AI ngữ cảnh
                  </h2>
                  <span className="rounded-full bg-ocean-50 px-2.5 py-0.5 text-[11px] font-bold text-ocean-700">
                    {genStatus.coveredTargets}/{genStatus.totalSelectedTargets}{" "}
                    mục đã có câu hỏi ({genStatus.coveragePercent}%)
                  </span>
                  <span className="rounded-full bg-ink-100 px-2.5 py-0.5 text-[11px] font-semibold text-ink-600">
                    {genStatus.totalAiQuestions} câu trong kho
                  </span>
                </div>
                <p className="text-xs text-ink-500">
                  Mỗi lượt bấm chỉ gọi tối đa{" "}
                  <strong>{genStatus.maxCallsPerTrigger}</strong> request AI (gom{" "}
                  {genStatus.maxTargetsPerTrigger} mục/lượt) để bảo vệ hạn mức
                  Groq. Còn lại:{" "}
                  <strong
                    className={
                      quotaExhausted ? "text-rose-600" : "text-brand-700"
                    }
                  >
                    {genStatus.dailyCallsRemaining}/{genStatus.dailyCallsLimit}{" "}
                    lượt AI hôm nay
                  </strong>
                  .
                </p>
              </div>

              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => loadGenerationStatus()}
                  className="rounded-xl border border-ink-200 p-2 text-ink-500 hover:bg-ink-50"
                  title="Làm mới trạng thái"
                >
                  <RefreshCw
                    className={`h-4 w-4 ${isRunning ? "animate-spin text-ocean-600" : ""}`}
                  />
                </button>
                <button
                  type="button"
                  disabled={generateDisabled}
                  onClick={handleGenerateQuestions}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-ocean-600 px-4 py-2 text-xs font-bold text-white shadow-sm hover:bg-ocean-700 disabled:cursor-not-allowed disabled:opacity-50"
                >
                  {isRunning || finalizing ? (
                    <Loader2 className="h-4 w-4 animate-spin" />
                  ) : (
                    <Sparkles className="h-4 w-4" />
                  )}
                  {isRunning || finalizing
                    ? "Đang tạo câu hỏi AI..."
                    : totalItems === 0
                      ? "Chưa có từ để tạo"
                      : remainingTargets === 0
                        ? "Đã đủ câu hỏi AI"
                        : quotaExhausted
                          ? "Hết lượt AI hôm nay"
                          : cooldownCountdown > 0
                            ? `Chờ ${cooldownCountdown}s...`
                            : `Tạo câu hỏi AI (${nextBatchTargets} mục tiếp theo)`}
                </button>
              </div>
            </div>

            <div className="mt-3 space-y-1.5">
              <div className="h-2 w-full overflow-hidden rounded-full bg-ink-100">
                <div
                  className={`h-full rounded-full transition-all ${
                    isRunning ? "bg-ocean-500 animate-pulse" : "bg-ocean-600"
                  }`}
                  style={{
                    width: `${Math.min(100, Math.max(0, genStatus.coveragePercent))}%`,
                  }}
                />
              </div>
              {genStatus.message && (
                <p className="text-xs text-ink-600">{genStatus.message}</p>
              )}
              {genStatus.lastError && genStatus.jobState === "FAILED" && (
                <p className="text-xs font-medium text-rose-600">
                  Chi tiết lỗi gần nhất: {genStatus.lastError}
                </p>
              )}
            </div>
          </div>
        )}

        {/* Smart Lookup Word Adder (Only for Owner) */}
        {isOwner && (
          <VocabularyLookupWorkspace
            lockedListId={listId}
            lockedListTitle={detail.title}
            onSaved={async () => {
              await loadDetail();
              await loadGenerationStatus();
            }}
          />
        )}

        {/* Word Items List */}
        <div className="space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold text-ink-900">
              Danh sách từ vựng ({detail.items.length})
            </h2>
            {detail.items.length > 0 && (
              <span className="inline-flex items-center gap-1 text-xs text-ink-500">
                <Layers className="h-3.5 w-3.5 text-brand-600" />
                Tự động ưu tiên từ đến hạn theo SM-2 khi luyện tập
              </span>
            )}
          </div>

          {detail.items.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-ink-300 bg-white p-8 text-center text-xs text-ink-500">
              Chưa có từ vựng nào trong danh sách này. Hãy tra cứu từ vựng ở
              khung phía trên rồi chọn các nét nghĩa cần học để lưu vào danh
              sách.
            </div>
          ) : (
            detail.items.map((item) => {
              const selectedSenses = item.availableSenses.filter((s) =>
                item.selectedSenseIds.includes(s.id)
              );
              const displayWord = resolveItemDisplayWord(item);
              const { uk, us } = resolvePronunciations(item);
              const masteryInfo = formatMasteryLabel(item.masteryLevel);
              const nextReviewLabel = formatRelativeNextReview(
                item.nextReviewAt,
                item.isDue
              );
              const totalAttempts =
                (item.correctCount ?? 0) + (item.wrongCount ?? 0);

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

                      {/* Per-word SRS status row */}
                      <div className="mt-2 flex flex-wrap items-center gap-2 text-[11px]">
                        <span
                          className={`rounded-full border px-2 py-0.5 font-semibold ${masteryInfo.badgeClass}`}
                        >
                          {masteryInfo.label}
                        </span>
                        <span
                          className={`inline-flex items-center gap-1 font-medium ${
                            item.isDue ? "text-coral-700 font-bold" : "text-ink-500"
                          }`}
                        >
                          <Clock className="h-3 w-3" />
                          {nextReviewLabel}
                        </span>
                        {totalAttempts > 0 && (
                          <span className="text-ink-500">
                            • Đúng {item.correctCount ?? 0}/{totalAttempts}
                          </span>
                        )}
                        {item.userNote && (
                          <span className="rounded-md bg-honey-50 px-2 py-0.5 text-ink-700">
                            Ghi chú: {item.userNote}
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
                          <Settings2 className="h-3.5 w-3.5" /> Chọn nghĩa CEFR
                          / Idioms / Tạo thêm câu hỏi
                        </button>
                      )}
                      {isOwner && (
                        <button
                          type="button"
                          onClick={() => handleDeleteItem(item.id)}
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
                            <span className="ml-auto text-[10px] text-ink-400">
                              {s.questionCount ?? 0} câu hỏi AI
                            </span>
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
        maxQuestionsPerSense={genStatus?.maxQuestionsPerSense ?? 9}
        maxQuestionsPerPhrase={genStatus?.maxQuestionsPerPhrase ?? 5}
        dailyCallsRemaining={genStatus?.dailyCallsRemaining}
        onClose={() => setActiveItemId(null)}
        onSaveSelection={async (itemId, payload) => {
          await updateCustomListItemSelection(listId, itemId, payload);
          await loadDetail();
          await loadGenerationStatus();
        }}
        onGenerateMoreForSense={async (senseId) => {
          await generateMoreQuestionsForSense(listId, senseId, 3);
          await loadDetail();
          await loadGenerationStatus();
        }}
        onGenerateMoreForIdiom={async (idiomId) => {
          await generateMoreQuestionsForIdiom(listId, idiomId, 2);
          await loadDetail();
          await loadGenerationStatus();
        }}
        onGenerateMoreForPhrasalVerb={async (phrasalVerbId) => {
          await generateMoreQuestionsForPhrasalVerb(listId, phrasalVerbId, 2);
          await loadDetail();
          await loadGenerationStatus();
        }}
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
