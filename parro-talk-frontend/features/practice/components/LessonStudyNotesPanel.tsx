"use client";

import React, { useMemo, useState } from "react";
import {
  AlertTriangle,
  BookmarkPlus,
  BookOpen,
  Check,
  Eye,
  EyeOff,
  Loader2,
  Lock,
  Play,
  RefreshCw,
  Search,
  Sparkles,
  Volume2,
} from "lucide-react";
import type {
  LessonStudyNotesResponse,
  StudyNoteStructureItem,
  StudyNoteVocabCategory,
  StudyNoteVocabItem,
} from "@/features/practice/types/studyNotes";
import SaveToVocabListModal from "@/features/practice/components/SaveToVocabListModal";
import { playAudioOrTTS, playTTS } from "@/lib/tts";

interface LessonStudyNotesPanelProps {
  lessonId: string;
  lessonTitle?: string;
  data: LessonStudyNotesResponse | null;
  loading?: boolean;
  error?: string | null;
  isPolling?: boolean;
  onRetry?: () => void;
  completedSegmentIds?: Set<string>;
  totalSegments?: number;
  progressiveUnlock?: boolean;
  struggledSegmentIds?: Set<string>;
  onPlaySegment?: (segmentId: string) => void;
  onWordClick?: (word: string) => void;
  readOnly?: boolean;
}

type VocabFilter = "ALL" | "STRUGGLED" | "WORD" | "PHRASES";

const CATEGORY_LABELS: Record<StudyNoteVocabCategory, string> = {
  WORD: "Từ vựng",
  PHRASAL_VERB: "Phrasal Verb",
  COLLOCATION: "Collocation",
  IDIOM: "Thành ngữ",
};

const CATEGORY_BADGE_CLASSES: Record<StudyNoteVocabCategory, string> = {
  WORD: "bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300",
  PHRASAL_VERB: "bg-violet-100 dark:bg-violet-950/70 text-violet-700 dark:text-violet-300",
  COLLOCATION: "bg-sky-100 dark:bg-sky-950/70 text-sky-700 dark:text-sky-300",
  IDIOM: "bg-rose-100 dark:bg-rose-950/70 text-rose-700 dark:text-rose-300",
};

function formatTimestamp(seconds?: number | null): string | null {
  if (typeof seconds !== "number" || !Number.isFinite(seconds) || seconds < 0) {
    return null;
  }
  const mins = Math.floor(seconds / 60);
  const secs = Math.floor(seconds % 60);
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export default function LessonStudyNotesPanel({
  lessonTitle,
  data,
  loading = false,
  error = null,
  isPolling = false,
  onRetry,
  completedSegmentIds,
  totalSegments = 0,
  progressiveUnlock = false,
  struggledSegmentIds,
  onPlaySegment,
  onWordClick,
  readOnly = false,
}: LessonStudyNotesPanelProps) {
  const [revealAll, setRevealAll] = useState(false);
  const [vocabFilter, setVocabFilter] = useState<VocabFilter>("ALL");
  const [savedVocabIds, setSavedVocabIds] = useState<Set<string>>(new Set());
  const [saveModalItems, setSaveModalItems] = useState<StudyNoteVocabItem[] | null>(
    null
  );

  const isLessonCompleted =
    !progressiveUnlock ||
    totalSegments <= 0 ||
    (completedSegmentIds?.size ?? 0) >= totalSegments;

  const shouldLockFuture = progressiveUnlock && !isLessonCompleted && !revealAll;

  const isSegmentUnlocked = (segmentId?: string | null) => {
    if (!shouldLockFuture) return true;
    if (!segmentId) return false;
    return Boolean(completedSegmentIds?.has(segmentId));
  };

  const isStruggled = (segmentId?: string | null) => {
    if (!segmentId || !struggledSegmentIds) return false;
    return struggledSegmentIds.has(segmentId);
  };

  const allVocabs = data?.vocabularies ?? [];
  const allStructures = data?.structures ?? [];

  const visibleVocabs = useMemo(
    () => allVocabs.filter((v) => isSegmentUnlocked(v.segmentId)),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [allVocabs, shouldLockFuture, completedSegmentIds]
  );

  const visibleStructures = useMemo(
    () => allStructures.filter((s) => isSegmentUnlocked(s.segmentId)),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [allStructures, shouldLockFuture, completedSegmentIds]
  );

  const hiddenCount =
    allVocabs.length -
    visibleVocabs.length +
    (allStructures.length - visibleStructures.length);
  const totalItemCount = allVocabs.length + allStructures.length;
  const unlockedItemCount = visibleVocabs.length + visibleStructures.length;

  const hasStruggledItems = useMemo(
    () => visibleVocabs.some((v) => isStruggled(v.segmentId)),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [visibleVocabs, struggledSegmentIds]
  );

  const filteredVocabs = useMemo(() => {
    return visibleVocabs.filter((item) => {
      if (vocabFilter === "STRUGGLED") {
        return isStruggled(item.segmentId);
      }
      if (vocabFilter === "WORD") {
        return item.category === "WORD";
      }
      if (vocabFilter === "PHRASES") {
        return item.category !== "WORD";
      }
      return true;
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [visibleVocabs, vocabFilter, struggledSegmentIds]);

  const status = data?.status;

  if ((loading && !data) || status === "GENERATING" || (status === "PENDING" && !error)) {
    return (
      <div className="space-y-4 pb-8" data-testid="study-notes-loading">
        <div className="rounded-2xl border border-emerald-200/80 dark:border-emerald-800/70 bg-emerald-50/70 dark:bg-emerald-950/40 p-4 flex items-center gap-3">
          <Loader2
            size={18}
            className="animate-spin text-emerald-600 dark:text-emerald-400 shrink-0"
          />
          <div>
            <p className="text-sm font-bold text-emerald-900 dark:text-emerald-200">
              AI đang tổng hợp từ vựng &amp; cấu trúc câu cho bài nghe...
            </p>
            <p className="text-xs text-emerald-700/80 dark:text-emerald-300/80 mt-0.5">
              {isPolling
                ? "Quá trình này thường mất vài giây và kết quả sẽ được lưu lại cho các lần học sau."
                : "Đang tải dữ liệu tổng hợp kiến thức..."}
            </p>
          </div>
        </div>

        <div className="space-y-3 animate-pulse">
          <div className="h-24 rounded-2xl bg-slate-100 dark:bg-slate-800/80" />
          <div className="h-32 rounded-2xl bg-slate-100 dark:bg-slate-800/80" />
          <div className="h-32 rounded-2xl bg-slate-100 dark:bg-slate-800/80" />
        </div>
      </div>
    );
  }

  if (error || status === "FAILED") {
    return (
      <div
        className="rounded-2xl border border-rose-200 dark:border-rose-900/70 bg-rose-50/70 dark:bg-rose-950/30 p-5 text-center space-y-3"
        data-testid="study-notes-error"
      >
        <div className="w-10 h-10 mx-auto rounded-full bg-rose-100 dark:bg-rose-900/60 text-rose-600 dark:text-rose-300 flex items-center justify-center">
          <AlertTriangle size={20} />
        </div>
        <div>
          <p className="text-sm font-bold text-rose-900 dark:text-rose-200">
            Không thể tổng hợp kiến thức cho bài nghe này
          </p>
          <p className="text-xs text-rose-700/80 dark:text-rose-300/80 mt-1">
            {error || data?.errorMessage || "Vui lòng thử tạo lại sau giây lát."}
          </p>
        </div>
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-bold transition-colors cursor-pointer"
          >
            <RefreshCw size={14} />
            <span>Thử tạo lại</span>
          </button>
        )}
      </div>
    );
  }

  if (!data) {
    return null;
  }

  return (
    <div className="space-y-5 pb-8" data-testid="study-notes-ready">
      {data.stale && (
        <div className="rounded-xl border border-amber-200 dark:border-amber-800/70 bg-amber-50/80 dark:bg-amber-950/40 px-3.5 py-2.5 flex items-center gap-2 text-xs font-semibold text-amber-800 dark:text-amber-200">
          <AlertTriangle size={14} className="shrink-0" />
          <span>
            Nội dung transcript của bài học vừa được cập nhật — một số trích dẫn có thể đã thay đổi.
          </span>
        </div>
      )}

      {progressiveUnlock && !isLessonCompleted && totalItemCount > 0 && (
        <div className="rounded-2xl border border-slate-200 dark:border-slate-700/80 bg-slate-50/90 dark:bg-slate-800/70 px-4 py-3 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="w-8 h-8 rounded-xl bg-amber-100 dark:bg-amber-950/70 text-amber-700 dark:text-amber-300 flex items-center justify-center shrink-0">
              {revealAll ? <Eye size={15} /> : <Lock size={15} />}
            </div>
            <div className="min-w-0">
              <p className="text-xs font-bold text-slate-800 dark:text-slate-100">
                {revealAll
                  ? `Đang hiển thị toàn bộ ${totalItemCount} mục kiến thức`
                  : `Đã mở ${unlockedItemCount}/${totalItemCount} mục theo tiến độ nghe`}
              </p>
              <p className="text-[11px] text-slate-500 dark:text-slate-400">
                {revealAll
                  ? "Bạn có thể ẩn lại các câu chưa nghe để tránh lộ đáp án chép chính tả."
                  : `Đang ẩn ${hiddenCount} mục thuộc các câu chưa hoàn thành để tránh lộ đáp án.`}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={() => setRevealAll((prev) => !prev)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-600 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-bold text-slate-700 dark:text-slate-200 transition-colors cursor-pointer shrink-0"
          >
            {revealAll ? <EyeOff size={13} /> : <Eye size={13} />}
            <span>{revealAll ? "Ẩn câu chưa nghe" : "Xem toàn bộ"}</span>
          </button>
        </div>
      )}

      {/* Section 1: Overview */}
      {data.overview && (
        <section className="rounded-2xl border border-emerald-100 dark:border-emerald-900/60 bg-gradient-to-br from-emerald-50/80 to-white dark:from-emerald-950/30 dark:to-slate-900 p-4 sm:p-5 space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="inline-flex items-center gap-2 text-xs font-extrabold uppercase tracking-wider text-emerald-700 dark:text-emerald-300">
              <Sparkles size={14} />
              <span>Tóm tắt &amp; Ngữ cảnh</span>
            </div>
            <div className="flex flex-wrap items-center gap-1.5">
              {data.overview.topicLabel && (
                <span className="px-2.5 py-0.5 rounded-full bg-emerald-100 dark:bg-emerald-900/60 text-emerald-800 dark:text-emerald-200 text-[11px] font-bold">
                  {data.overview.topicLabel}
                </span>
              )}
              {data.overview.registerTone && (
                <span className="px-2.5 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 text-[11px] font-bold">
                  {data.overview.registerTone}
                </span>
              )}
            </div>
          </div>

          <p className="text-sm text-slate-800 dark:text-slate-100 leading-relaxed font-medium">
            {data.overview.summaryVi}
          </p>

          {data.overview.communicativePurposeVi && (
            <p className="text-xs text-slate-600 dark:text-slate-300 bg-white/70 dark:bg-slate-800/60 rounded-xl px-3 py-2 border border-emerald-100/80 dark:border-slate-700">
              <span className="font-bold text-emerald-700 dark:text-emerald-300">Mục đích giao tiếp: </span>
              {data.overview.communicativePurposeVi}
            </p>
          )}
        </section>
      )}

      {/* Spoiler-guard empty unlocked state */}
      {shouldLockFuture && unlockedItemCount === 0 && totalItemCount > 0 ? (
        <div
          className="rounded-2xl border border-dashed border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900/70 p-6 text-center space-y-3"
          data-testid="study-notes-spoiler-guard"
        >
          <div className="w-11 h-11 mx-auto rounded-full bg-amber-50 dark:bg-amber-950/60 text-amber-600 dark:text-amber-300 flex items-center justify-center">
            <Lock size={20} />
          </div>
          <div>
            <p className="text-sm font-bold text-slate-800 dark:text-slate-100">
              {totalItemCount} từ vựng &amp; cấu trúc câu đang chờ bạn mở khóa
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-1 max-w-md mx-auto">
              Hoàn thành từng câu nghe để tự động mở khóa kiến thức tương ứng, hoặc bấm nút bên dưới nếu bạn muốn xem trước toàn bộ bài học.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setRevealAll(true)}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold transition-colors cursor-pointer"
          >
            <Eye size={14} />
            <span>Xem toàn bộ trước khi nghe</span>
          </button>
        </div>
      ) : (
        <>
          {/* Section 2: Key Vocabulary & Phrases */}
          <section className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <BookOpen size={16} className="text-emerald-600 dark:text-emerald-400" />
                <h3 className="text-sm sm:text-base font-black text-slate-900 dark:text-slate-100">
                  Từ vựng &amp; Cụm từ trọng tâm ({visibleVocabs.length})
                </h3>
              </div>

              {!readOnly && visibleVocabs.length > 0 && (
                <button
                  type="button"
                  onClick={() => setSaveModalItems(visibleVocabs)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold shadow-xs transition-colors cursor-pointer"
                >
                  <BookmarkPlus size={14} />
                  <span>Lưu tất cả thành 1 bộ từ</span>
                </button>
              )}
            </div>

            {visibleVocabs.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                <button
                  type="button"
                  onClick={() => setVocabFilter("ALL")}
                  className={`px-2.5 py-1 rounded-lg text-xs font-bold transition-colors cursor-pointer ${
                    vocabFilter === "ALL"
                      ? "bg-slate-900 dark:bg-emerald-500 text-white"
                      : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700"
                  }`}
                >
                  Tất cả ({visibleVocabs.length})
                </button>
                {hasStruggledItems && (
                  <button
                    type="button"
                    onClick={() => setVocabFilter("STRUGGLED")}
                    className={`px-2.5 py-1 rounded-lg text-xs font-bold transition-colors cursor-pointer ${
                      vocabFilter === "STRUGGLED"
                        ? "bg-amber-500 text-white"
                        : "bg-amber-50 dark:bg-amber-950/50 text-amber-800 dark:text-amber-300 hover:bg-amber-100 dark:hover:bg-amber-900/60"
                    }`}
                  >
                    Cần chú ý
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setVocabFilter("WORD")}
                  className={`px-2.5 py-1 rounded-lg text-xs font-bold transition-colors cursor-pointer ${
                    vocabFilter === "WORD"
                      ? "bg-slate-900 dark:bg-emerald-500 text-white"
                      : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700"
                  }`}
                >
                  Từ đơn
                </button>
                <button
                  type="button"
                  onClick={() => setVocabFilter("PHRASES")}
                  className={`px-2.5 py-1 rounded-lg text-xs font-bold transition-colors cursor-pointer ${
                    vocabFilter === "PHRASES"
                      ? "bg-slate-900 dark:bg-emerald-500 text-white"
                      : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700"
                  }`}
                >
                  Cụm từ &amp; Thành ngữ
                </button>
              </div>
            )}

            {filteredVocabs.length === 0 ? (
              <p className="text-xs text-slate-500 dark:text-slate-400 italic py-2">
                Chưa có mục từ vựng nào khớp với bộ lọc hiện tại.
              </p>
            ) : (
              <div className="grid grid-cols-1 gap-3">
                {filteredVocabs.map((item) => {
                  const struggled = isStruggled(item.segmentId);
                  const isSaved = savedVocabIds.has(item.id);
                  const timeLabel = formatTimestamp(item.startTime);

                  return (
                    <article
                      key={item.id}
                      className={`rounded-2xl border p-4 transition-all ${
                        struggled
                          ? "border-amber-300 dark:border-amber-700/80 bg-amber-50/40 dark:bg-amber-950/20"
                          : "border-slate-200/80 dark:border-slate-800 bg-white dark:bg-slate-900"
                      }`}
                    >
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-2 min-w-0">
                          <h4 className="text-base font-extrabold text-slate-900 dark:text-slate-100">
                            {item.term}
                          </h4>
                          {item.ipa && (
                            <span className="text-xs font-mono text-slate-500 dark:text-slate-400">
                              {item.ipa}
                            </span>
                          )}
                          <button
                            type="button"
                            aria-label={`Nghe phát âm ${item.term}`}
                            onClick={() =>
                              playAudioOrTTS(item.term, item.audioUrl ?? undefined)
                            }
                            className="p-1.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-100 dark:hover:bg-emerald-900/60 transition-colors cursor-pointer"
                          >
                            <Volume2 size={14} />
                          </button>
                          <span
                            className={`px-2 py-0.5 rounded-md text-[10px] font-bold uppercase ${
                              CATEGORY_BADGE_CLASSES[item.category] ??
                              CATEGORY_BADGE_CLASSES.WORD
                            }`}
                          >
                            {CATEGORY_LABELS[item.category] ?? item.category}
                          </span>
                          {item.partOfSpeech && (
                            <span className="px-2 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 text-[10px] font-bold">
                              {item.partOfSpeech}
                            </span>
                          )}
                          {item.cefrLevel && (
                            <span className="px-2 py-0.5 rounded-md bg-amber-100 dark:bg-amber-900/60 text-amber-800 dark:text-amber-200 text-[10px] font-extrabold uppercase">
                              {item.cefrLevel}
                            </span>
                          )}
                          {struggled && (
                            <span className="px-2 py-0.5 rounded-md bg-amber-500 text-white text-[10px] font-extrabold">
                              Cần chú ý
                            </span>
                          )}
                        </div>

                        {!readOnly && (
                          <div className="flex items-center gap-1.5 shrink-0">
                            {onWordClick && (
                              <button
                                type="button"
                                onClick={() => onWordClick(item.lookupWord || item.term)}
                                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-bold text-slate-700 dark:text-slate-200 transition-colors cursor-pointer"
                              >
                                <Search size={12} />
                                <span>Tra cứu</span>
                              </button>
                            )}
                            <button
                              type="button"
                              onClick={() => setSaveModalItems([item])}
                              className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-bold transition-colors cursor-pointer ${
                                isSaved
                                  ? "bg-emerald-100 dark:bg-emerald-900/60 text-emerald-700 dark:text-emerald-300"
                                  : "bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-100 dark:hover:bg-emerald-900/60"
                              }`}
                            >
                              {isSaved ? <Check size={12} /> : <BookmarkPlus size={12} />}
                              <span>{isSaved ? "Đã lưu" : "Lưu từ"}</span>
                            </button>
                          </div>
                        )}
                      </div>

                      <p className="mt-2 text-sm font-semibold text-emerald-800 dark:text-emerald-300">
                        {item.meaningVi}
                      </p>

                      {item.usageNoteVi && (
                        <p className="mt-1 text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                          {item.usageNoteVi}
                        </p>
                      )}

                      {item.quote && (
                        <button
                          type="button"
                          onClick={() => {
                            if (item.segmentId && onPlaySegment) {
                              onPlaySegment(item.segmentId);
                            } else {
                              playTTS(item.quote || item.term);
                            }
                          }}
                          className="mt-2.5 w-full text-left flex items-start gap-2 rounded-xl bg-slate-50 dark:bg-slate-800/70 hover:bg-emerald-50/70 dark:hover:bg-emerald-950/40 px-3 py-2 border border-slate-200/70 dark:border-slate-700/70 transition-colors group cursor-pointer"
                        >
                          <span className="mt-0.5 inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-emerald-100 dark:bg-emerald-900/60 text-emerald-700 dark:text-emerald-300 text-[10px] font-bold shrink-0">
                            <Play size={10} />
                            {timeLabel ?? "Nghe"}
                          </span>
                          <span className="text-xs italic text-slate-700 dark:text-slate-200 group-hover:text-emerald-900 dark:group-hover:text-emerald-200">
                            &quot;{item.quote}&quot;
                          </span>
                        </button>
                      )}
                    </article>
                  );
                })}
              </div>
            )}
          </section>

          {/* Section 3: Sentence Structures & Grammar */}
          <section className="space-y-3">
            <div className="flex items-center gap-2">
              <Sparkles size={16} className="text-indigo-600 dark:text-indigo-400" />
              <h3 className="text-sm sm:text-base font-black text-slate-900 dark:text-slate-100">
                Cấu trúc câu &amp; Ngữ pháp đáng chú ý ({visibleStructures.length})
              </h3>
            </div>

            {visibleStructures.length === 0 ? (
              <p className="text-xs text-slate-500 dark:text-slate-400 italic py-2">
                Chưa có cấu trúc câu nào được mở khóa ở phần đã nghe.
              </p>
            ) : (
              <div className="grid grid-cols-1 gap-3">
                {visibleStructures.map((st: StudyNoteStructureItem) => {
                  const struggled = isStruggled(st.segmentId);
                  const timeLabel = formatTimestamp(st.startTime);
                  return (
                    <article
                      key={st.id}
                      className={`rounded-2xl border p-4 space-y-2.5 ${
                        struggled
                          ? "border-amber-300 dark:border-amber-700/80 bg-amber-50/40 dark:bg-amber-950/20"
                          : "border-slate-200/80 dark:border-slate-800 bg-white dark:bg-slate-900"
                      }`}
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <code className="px-2.5 py-1 rounded-lg bg-indigo-50 dark:bg-indigo-950/70 text-indigo-800 dark:text-indigo-200 font-bold text-xs sm:text-sm border border-indigo-100 dark:border-indigo-900/60">
                          {st.pattern}
                        </code>
                        {struggled && (
                          <span className="px-2 py-0.5 rounded-md bg-amber-500 text-white text-[10px] font-extrabold">
                            Cần chú ý
                          </span>
                        )}
                      </div>

                      <p className="text-xs sm:text-sm text-slate-700 dark:text-slate-200 leading-relaxed">
                        {st.explanationVi}
                      </p>

                      {st.quote && (
                        <button
                          type="button"
                          onClick={() => {
                            if (st.segmentId && onPlaySegment) {
                              onPlaySegment(st.segmentId);
                            } else {
                              playTTS(st.quote || "");
                            }
                          }}
                          className="w-full text-left flex items-start gap-2 rounded-xl bg-slate-50 dark:bg-slate-800/70 hover:bg-indigo-50/70 dark:hover:bg-indigo-950/40 px-3 py-2 border border-slate-200/70 dark:border-slate-700/70 transition-colors cursor-pointer"
                        >
                          <span className="mt-0.5 inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-indigo-100 dark:bg-indigo-900/60 text-indigo-700 dark:text-indigo-300 text-[10px] font-bold shrink-0">
                            <Play size={10} />
                            {timeLabel ?? "Nghe"}
                          </span>
                          <span className="text-xs italic text-slate-700 dark:text-slate-200">
                            &quot;{st.quote}&quot;
                          </span>
                        </button>
                      )}

                      {st.examples && st.examples.length > 0 && (
                        <div className="pl-3 border-l-2 border-indigo-200 dark:border-indigo-800 space-y-1.5 pt-0.5">
                          <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400 dark:text-slate-500">
                            Ví dụ mở rộng
                          </p>
                          {st.examples.map((ex, exIdx) => (
                            <div key={exIdx} className="text-xs space-y-0.5">
                              <div className="flex items-start gap-1.5">
                                <button
                                  type="button"
                                  aria-label={`Nghe ví dụ: ${ex.en}`}
                                  onClick={() => playTTS(ex.en)}
                                  className="mt-0.5 text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 cursor-pointer shrink-0"
                                >
                                  <Volume2 size={13} />
                                </button>
                                <span className="font-semibold text-slate-800 dark:text-slate-100">
                                  {ex.en}
                                </span>
                              </div>
                              <p className="text-slate-500 dark:text-slate-400 pl-5">
                                {ex.vi}
                              </p>
                            </div>
                          ))}
                        </div>
                      )}
                    </article>
                  );
                })}
              </div>
            )}
          </section>
        </>
      )}

      {saveModalItems && (
        <SaveToVocabListModal
          isOpen={Boolean(saveModalItems)}
          onClose={() => setSaveModalItems(null)}
          items={saveModalItems}
          lessonTitle={lessonTitle}
          onSaved={(savedIds) => {
            setSavedVocabIds((prev) => {
              const next = new Set(prev);
              savedIds.forEach((id) => next.add(id));
              return next;
            });
          }}
        />
      )}
    </div>
  );
}
