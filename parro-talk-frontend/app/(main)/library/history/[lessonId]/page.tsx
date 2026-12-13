"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState, Suspense } from "react";
import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  Award,
  Calendar,
  CheckCircle2,
  Clock,
  History,
  Menu,
  Pause,
  Play,
  RotateCcw,
  Trash2,
  Volume2,
} from "lucide-react";

import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import ConfirmationModal from "@/components/ui/ConfirmationModal";
import VideoPlayer from "@/features/practice/components/VideoPlayer";
import {
  lessonService,
  type LessonHistoryAnswerDetail,
  type LessonHistoryDetailResponse,
} from "@/features/lesson/services/lessonService";
import {
  formatDateTimeVi,
  formatDictationModeLabel,
  getModeBadgeClass,
  getScoreColorClass,
} from "@/components/library/LessonHistorySection";

type AnswerFilter = "ALL" | "NEEDS_REVIEW" | "PERFECT";

function formatTimestamp(seconds: number): string {
  const safe = Math.max(0, Math.floor(seconds));
  const mins = Math.floor(safe / 60);
  const secs = safe % 60;
  return `${mins}:${String(secs).padStart(2, "0")}`;
}

function formatStudyDuration(seconds?: number | null): string | null {
  if (!seconds || seconds <= 0) return null;
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  if (mins === 0) return `${secs} giây`;
  return secs > 0 ? `${mins} phút ${secs} giây` : `${mins} phút`;
}

function normalizeToken(word: string): string {
  return word.toLowerCase().replace(/[^a-z0-9']/gi, "");
}

function renderHighlightedUserAnswer(referenceText: string, userAnswer: string | null) {
  const trimmed = (userAnswer ?? "").trim();
  if (!trimmed) {
    return (
      <span className="italic text-slate-400 dark:text-slate-500">
        (Không có câu trả lời được lưu)
      </span>
    );
  }

  const refTokens = new Set(
    referenceText
      .split(/\s+/)
      .map(normalizeToken)
      .filter(Boolean),
  );

  const userWords = trimmed.split(/\s+/);
  return (
    <span className="leading-relaxed">
      {userWords.map((word, idx) => {
        const normalized = normalizeToken(word);
        const isMatch = !normalized || refTokens.has(normalized);
        return (
          <React.Fragment key={`${idx}-${word}`}>
            <span
              className={
                isMatch
                  ? "text-emerald-700 dark:text-emerald-300 font-semibold"
                  : "text-rose-600 dark:text-rose-400 bg-rose-50 dark:bg-rose-950/50 px-1 rounded font-semibold underline decoration-rose-300 dark:decoration-rose-700 underline-offset-2"
              }
            >
              {word}
            </span>
            {idx < userWords.length - 1 ? " " : ""}
          </React.Fragment>
        );
      })}
    </span>
  );
}

function LessonHistoryDetailContent() {
  const params = useParams();
  const router = useRouter();
  const searchParams = useSearchParams();
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { openMobileMenu } = useUI();

  const lessonId = typeof params?.lessonId === "string" ? params.lessonId : "";
  const attemptParam = searchParams.get("attempt") || undefined;

  const [detail, setDetail] = useState<LessonHistoryDetailResponse | null>(null);
  const [selectedAttemptId, setSelectedAttemptId] = useState<string | undefined>(
    attemptParam,
  );
  const [loading, setLoading] = useState(true);
  const [switchingAttempt, setSwitchingAttempt] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [answerFilter, setAnswerFilter] = useState<AnswerFilter>("ALL");

  const requestIdRef = useRef(0);
  const hasLoadedLessonRef = useRef<string | null>(null);

  // Audio / Video playback state
  const [activeAnswerId, setActiveAnswerId] = useState<string | null>(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [replayTrigger, setReplayTrigger] = useState(0);
  const [playbackSpeed, setPlaybackSpeed] = useState(1);

  // Delete confirmation modal state
  const [deleteModalOpen, setDeleteModalOpen] = useState(false);
  const [isDeleting, setIsDeleting] = useState(false);

  useEffect(() => {
    if (!isAuthLoading && !isAuthenticated) {
      router.push("/login");
    }
  }, [isAuthLoading, isAuthenticated, router]);

  const loadDetail = useCallback(
    async (attemptId?: string, opts: { isSwitch?: boolean } = {}) => {
      if (!lessonId) return;
      const requestId = ++requestIdRef.current;

      if (opts.isSwitch) {
        setSwitchingAttempt(true);
      } else {
        setLoading(true);
      }
      setErrorMessage(null);
      setActionError(null);

      try {
        const res = await lessonService.getLessonHistoryDetail(lessonId, attemptId);
        if (requestId !== requestIdRef.current) return;

        hasLoadedLessonRef.current = lessonId;
        setDetail(res);
        setSelectedAttemptId(res.selectedAttemptId);
        setActiveAnswerId(null);
        setIsPlaying(false);
      } catch (err: any) {
        if (requestId !== requestIdRef.current) return;
        console.error("Failed to load lesson history detail:", err);
        const status = err?.response?.status;
        if (status === 404) {
          setErrorMessage("Không tìm thấy lịch sử học tập cho bài học này.");
        } else {
          setErrorMessage("Không thể tải chi tiết lịch sử học tập. Vui lòng thử lại.");
        }
      } finally {
        if (requestId === requestIdRef.current) {
          setLoading(false);
          setSwitchingAttempt(false);
        }
      }
    },
    [lessonId],
  );

  useEffect(() => {
    if (!isAuthLoading && isAuthenticated && lessonId) {
      const isSwitch = hasLoadedLessonRef.current === lessonId;
      loadDetail(attemptParam, { isSwitch });
    }
  }, [isAuthLoading, isAuthenticated, lessonId, attemptParam, loadDetail]);

  const handleSelectAttempt = (historyId: string) => {
    if (historyId === selectedAttemptId || switchingAttempt) return;
    setSelectedAttemptId(historyId);
    setActionError(null);
    router.replace(
      `/library/history/${encodeURIComponent(lessonId)}?attempt=${encodeURIComponent(historyId)}`,
      { scroll: false },
    );
  };

  const handleConfirmDeleteAttempt = async () => {
    if (!selectedAttemptId || !detail) return;
    setIsDeleting(true);
    setActionError(null);
    try {
      await lessonService.deleteLessonHistoryAttempt(selectedAttemptId);
      setDeleteModalOpen(false);

      const remaining = detail.attempts.filter(
        (a) => a.historyId !== selectedAttemptId,
      );
      if (remaining.length === 0) {
        router.push("/library?tab=history");
        return;
      }

      const nextAttemptId = remaining[0].historyId;
      setSelectedAttemptId(nextAttemptId);
      router.replace(
        `/library/history/${encodeURIComponent(lessonId)}?attempt=${encodeURIComponent(nextAttemptId)}`,
        { scroll: false },
      );
    } catch (err) {
      console.error("Failed to delete history attempt:", err);
      setActionError("Không thể xóa lần nộp bài này. Vui lòng thử lại.");
      setDeleteModalOpen(false);
    } finally {
      setIsDeleting(false);
    }
  };

  const selectedAttempt = useMemo(() => {
    if (!detail) return null;
    return (
      detail.attempts.find((a) => a.historyId === detail.selectedAttemptId) ??
      detail.attempts[0] ??
      null
    );
  }, [detail]);

  const bestScore = useMemo(() => {
    if (!detail || detail.attempts.length === 0) return 0;
    return Math.max(...detail.attempts.map((a) => a.overallScore));
  }, [detail]);

  const activeSegment = useMemo(() => {
    if (!detail || !activeAnswerId || detail.answers.length === 0) return undefined;
    const found = detail.answers.find((a) => a.id === activeAnswerId);
    if (!found) return undefined;
    return {
      start: found.startTime,
      end: found.endTime,
      text: found.referenceText,
    };
  }, [detail, activeAnswerId]);

  const filteredAnswers = useMemo(() => {
    if (!detail) return [];
    if (answerFilter === "NEEDS_REVIEW") {
      return detail.answers.filter((a) => a.score < 100);
    }
    if (answerFilter === "PERFECT") {
      return detail.answers.filter((a) => a.score >= 100);
    }
    return detail.answers;
  }, [detail, answerFilter]);

  const perfectCount = useMemo(
    () => detail?.answers.filter((a) => a.score >= 100).length ?? 0,
    [detail],
  );
  const needsReviewCount = useMemo(
    () => detail?.answers.filter((a) => a.score < 100).length ?? 0,
    [detail],
  );

  const handlePlaySegment = (answer: LessonHistoryAnswerDetail) => {
    if (activeAnswerId === answer.id && isPlaying) {
      setIsPlaying(false);
      return;
    }
    setActiveAnswerId(answer.id);
    setReplayTrigger((prev) => prev + 1);
    setIsPlaying(true);
  };

  return (
    <div className="bg-[#F8FAF9] dark:bg-slate-950 flex flex-col flex-1 min-w-0 min-h-screen text-slate-900 dark:text-slate-100">
      {/* Top Sticky Header */}
      <header className="px-4 md:px-8 py-3.5 sm:py-4 flex items-center justify-between border-b border-emerald-100/70 dark:border-slate-800 bg-white/90 dark:bg-slate-900/90 backdrop-blur-md sticky top-0 z-40 shadow-2xs">
        <div className="flex items-center gap-3 min-w-0">
          <button
            type="button"
            onClick={openMobileMenu}
            aria-label="Mở menu điều hướng"
            className="lg:hidden p-2 hover:bg-emerald-50 dark:hover:bg-slate-800 rounded-xl text-slate-600 dark:text-slate-300 transition-all cursor-pointer"
          >
            <Menu size={22} />
          </button>

          <Link
            href="/library?tab=history"
            className="inline-flex items-center gap-2 text-sm font-bold text-slate-600 dark:text-slate-300 hover:text-emerald-700 dark:hover:text-emerald-400 transition-colors shrink-0"
          >
            <ArrowLeft className="w-4 h-4" />
            <span className="hidden sm:inline">Quay lại lịch sử học tập</span>
            <span className="sm:hidden">Lịch sử</span>
          </Link>
        </div>

        <div className="flex items-center gap-3">
          <UserMenu />
        </div>
      </header>

      <main className="flex-1 w-full max-w-6xl mx-auto px-4 md:px-8 py-6 sm:py-8 pb-24 space-y-6">
        {loading ? (
          <div className="space-y-6 animate-pulse">
            <div className="h-36 rounded-3xl bg-white dark:bg-slate-900 border border-slate-200/70 dark:border-slate-800" />
            <div className="h-24 rounded-3xl bg-white dark:bg-slate-900 border border-slate-200/70 dark:border-slate-800" />
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
              <div className="lg:col-span-5 h-64 rounded-3xl bg-white dark:bg-slate-900 border border-slate-200/70 dark:border-slate-800" />
              <div className="lg:col-span-7 space-y-3">
                <div className="h-28 rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/70 dark:border-slate-800" />
                <div className="h-28 rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/70 dark:border-slate-800" />
                <div className="h-28 rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/70 dark:border-slate-800" />
              </div>
            </div>
          </div>
        ) : errorMessage || !detail ? (
          <div className="bg-white dark:bg-slate-900 rounded-3xl border border-rose-100 dark:border-rose-900/50 p-10 text-center flex flex-col items-center gap-3 shadow-2xs">
            <div className="w-12 h-12 rounded-full bg-rose-50 dark:bg-rose-950/60 text-rose-600 dark:text-rose-400 flex items-center justify-center">
              <AlertCircle className="w-6 h-6" />
            </div>
            <h2 className="text-lg font-extrabold text-slate-900 dark:text-slate-100">
              {errorMessage || "Không thể hiển thị lịch sử bài học"}
            </h2>
            <div className="flex flex-wrap items-center justify-center gap-3 mt-2">
              <Link
                href="/library?tab=history"
                className="inline-flex items-center gap-2 px-5 py-2.5 rounded-full border border-slate-200 dark:border-slate-700 text-sm font-bold text-slate-700 dark:text-slate-200 hover:border-emerald-400 transition-all"
              >
                <ArrowLeft className="w-4 h-4" />
                <span>Về lịch sử học tập</span>
              </Link>
              <button
                type="button"
                onClick={() => loadDetail(selectedAttemptId)}
                className="inline-flex items-center gap-2 px-5 py-2.5 rounded-full bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-bold transition-all cursor-pointer"
              >
                <RotateCcw className="w-4 h-4" />
                <span>Thử lại</span>
              </button>
            </div>
          </div>
        ) : (
          <>
            {/* Lesson Summary Header Card */}
            <section className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-5 sm:p-6 shadow-2xs flex flex-col md:flex-row md:items-center justify-between gap-5">
              <div className="space-y-2 min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  {detail.lesson.program && (
                    <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200/70 dark:border-emerald-800/60">
                      {detail.lesson.program}
                    </span>
                  )}
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-slate-500 dark:text-slate-400">
                    <History className="w-3.5 h-3.5" />
                    {detail.attempts.length} lần nộp bài
                  </span>
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-slate-500 dark:text-slate-400">
                    <Award className="w-3.5 h-3.5 text-amber-500" />
                    Cao nhất: <strong className={getScoreColorClass(bestScore)}>{bestScore}%</strong>
                  </span>
                </div>

                <h1 className="text-xl sm:text-2xl font-black text-slate-900 dark:text-slate-100 leading-snug">
                  {detail.lesson.title || "Bài học Nghe chép chính tả"}
                </h1>
              </div>

              <div className="flex flex-wrap items-center gap-2.5 shrink-0">
                <Link
                  href={`/practice/${detail.lesson.id}`}
                  className="inline-flex items-center gap-2 px-5 py-2.5 rounded-2xl bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-extrabold shadow-xs transition-all active:scale-95"
                >
                  <Play className="w-4 h-4 fill-current" />
                  <span>Luyện lại bài này</span>
                </Link>
              </div>
            </section>

            {actionError && (
              <div
                role="alert"
                className="flex items-center justify-between gap-3 rounded-2xl border border-rose-200 dark:border-rose-900/60 bg-rose-50 dark:bg-rose-950/40 px-4 py-3 text-sm font-medium text-rose-700 dark:text-rose-300"
              >
                <div className="flex items-center gap-2 min-w-0">
                  <AlertCircle className="w-4 h-4 shrink-0" />
                  <span>{actionError}</span>
                </div>
                <button
                  type="button"
                  onClick={() => setActionError(null)}
                  className="text-xs font-bold underline shrink-0 cursor-pointer hover:text-rose-900 dark:hover:text-rose-100"
                >
                  Đóng
                </button>
              </div>
            )}

            {/* Attempt Selector Strip */}
            <section className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-4 sm:p-5 shadow-2xs space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2">
                  <History className="w-4 h-4 text-emerald-600 dark:text-emerald-400" />
                  <h2 className="text-sm font-extrabold text-slate-800 dark:text-slate-100">
                    Chọn lần nộp bài để xem lại
                  </h2>
                </div>

                {selectedAttempt && (
                  <button
                    type="button"
                    onClick={() => setDeleteModalOpen(true)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/50 border border-rose-200/70 dark:border-rose-900/60 transition-all cursor-pointer"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Xóa lần nộp #{selectedAttempt.attemptNumber}</span>
                  </button>
                )}
              </div>

              <div className="flex gap-2.5 overflow-x-auto pb-1">
                {detail.attempts.map((attempt) => {
                  const isSelected = attempt.historyId === detail.selectedAttemptId;
                  const studyTimeLabel = formatStudyDuration(attempt.totalTimeSpent);
                  return (
                    <button
                      key={attempt.historyId}
                      type="button"
                      onClick={() => handleSelectAttempt(attempt.historyId)}
                      disabled={switchingAttempt}
                      className={`text-left shrink-0 min-w-[205px] p-3.5 rounded-2xl border transition-all cursor-pointer ${
                        isSelected
                          ? "bg-emerald-50/90 dark:bg-emerald-950/50 border-emerald-500 ring-2 ring-emerald-500/20"
                          : "bg-slate-50/70 dark:bg-slate-800/50 border-slate-200 dark:border-slate-700 hover:border-emerald-300"
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2 mb-1.5">
                        <span className="text-xs font-extrabold text-slate-800 dark:text-slate-100">
                          Lần #{attempt.attemptNumber}
                        </span>
                        <span
                          className={`text-sm font-black ${getScoreColorClass(
                            attempt.overallScore,
                          )}`}
                        >
                          {attempt.overallScore}%
                        </span>
                      </div>

                      <div className="flex flex-wrap items-center gap-1.5 mb-1.5">
                        <span
                          className={`px-2 py-0.5 rounded-full text-[10px] font-bold border ${getModeBadgeClass(
                            attempt.dictationMode,
                          )}`}
                        >
                          {formatDictationModeLabel(attempt.dictationMode)}
                        </span>
                      </div>

                      <div className="space-y-0.5 text-[11px] text-slate-500 dark:text-slate-400 font-medium">
                        <div className="flex items-center gap-1">
                          <Calendar className="w-3 h-3 shrink-0" />
                          <span>{formatDateTimeVi(attempt.submittedAt)}</span>
                        </div>
                        {studyTimeLabel && (
                          <div className="flex items-center gap-1">
                            <Clock className="w-3 h-3 shrink-0" />
                            <span>{studyTimeLabel}</span>
                          </div>
                        )}
                      </div>
                    </button>
                  );
                })}
              </div>
            </section>

            {/* Main Review Grid: Sticky Media Player + Segment Answers */}
            <div
              className={`grid grid-cols-1 lg:grid-cols-12 gap-6 items-start transition-opacity duration-150 ${
                switchingAttempt ? "opacity-60 pointer-events-none" : "opacity-100"
              }`}
            >
              {/* Left Column: Audio / Video Player */}
              <div className="lg:col-span-5 lg:sticky lg:top-24 space-y-4">
                <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-4 shadow-2xs space-y-3">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2 text-xs font-extrabold uppercase tracking-wider text-emerald-700 dark:text-emerald-400">
                      <Volume2 className="w-4 h-4" />
                      <span>Nghe lại đoạn audio</span>
                    </div>
                    {activeSegment && (
                      <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                        {formatTimestamp(activeSegment.start)} – {formatTimestamp(activeSegment.end)}
                      </span>
                    )}
                  </div>

                  <VideoPlayer
                    src={detail.lesson.fileUrl}
                    activeSegment={activeSegment}
                    isPlaying={isPlaying}
                    setIsPlaying={setIsPlaying}
                    replayTrigger={replayTrigger}
                    speed={playbackSpeed}
                    setSpeed={setPlaybackSpeed}
                    lessonTitle={detail.lesson.title || undefined}
                    lessonDuration={detail.lesson.duration || undefined}
                    totalSegments={detail.answers.length}
                  />

                  <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
                    Bấm nút <strong>Nghe lại</strong> ở bất kỳ câu nào bên cạnh để phát đúng đoạn audio của câu đó.
                  </p>
                </div>
              </div>

              {/* Right Column: Segment-by-Segment Answer Comparison */}
              <div className="lg:col-span-7 space-y-4">
                {/* Filter Chips */}
                <div className="flex flex-wrap items-center justify-between gap-3 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200/80 dark:border-slate-800 px-4 py-3 shadow-2xs">
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      onClick={() => setAnswerFilter("ALL")}
                      className={`px-3 py-1.5 rounded-full text-xs font-bold transition-all cursor-pointer ${
                        answerFilter === "ALL"
                          ? "bg-emerald-600 text-white"
                          : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-emerald-50"
                      }`}
                    >
                      Tất cả ({detail.answers.length})
                    </button>
                    <button
                      type="button"
                      onClick={() => setAnswerFilter("NEEDS_REVIEW")}
                      className={`px-3 py-1.5 rounded-full text-xs font-bold transition-all cursor-pointer ${
                        answerFilter === "NEEDS_REVIEW"
                          ? "bg-amber-600 text-white"
                          : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-amber-50"
                      }`}
                    >
                      Cần ôn lại ({needsReviewCount})
                    </button>
                    <button
                      type="button"
                      onClick={() => setAnswerFilter("PERFECT")}
                      className={`px-3 py-1.5 rounded-full text-xs font-bold transition-all cursor-pointer ${
                        answerFilter === "PERFECT"
                          ? "bg-emerald-600 text-white"
                          : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-emerald-50"
                      }`}
                    >
                      Hoàn hảo ({perfectCount})
                    </button>
                  </div>
                </div>

                {/* Answer Cards */}
                {filteredAnswers.length === 0 ? (
                  <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-8 text-center text-sm text-slate-500 dark:text-slate-400">
                    {detail.answers.length === 0
                      ? "Lần nộp này không có dữ liệu chi tiết từng câu."
                      : "Không có câu nào thuộc bộ lọc này."}
                  </div>
                ) : (
                  <div className="space-y-3">
                    {filteredAnswers.map((answer, idx) => {
                      const isActive = activeAnswerId === answer.id;
                      const isCurrentlyPlaying = isActive && isPlaying;
                      return (
                        <article
                          key={answer.id}
                          className={`bg-white dark:bg-slate-900 rounded-3xl border p-4 sm:p-5 transition-all shadow-2xs space-y-3 ${
                            isActive
                              ? "border-emerald-500 ring-2 ring-emerald-500/15"
                              : "border-slate-200/80 dark:border-slate-800 hover:border-emerald-300 dark:hover:border-slate-700"
                          }`}
                        >
                          {/* Card Top Bar */}
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <div className="flex items-center gap-2.5">
                              <span className="inline-flex items-center justify-center w-7 h-7 rounded-xl bg-slate-100 dark:bg-slate-800 text-xs font-black text-slate-700 dark:text-slate-200">
                                #{answer.displayOrder > 0 ? answer.displayOrder : idx + 1}
                              </span>
                              <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                                {formatTimestamp(answer.startTime)} – {formatTimestamp(answer.endTime)}
                              </span>
                              <span
                                className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-extrabold bg-slate-50 dark:bg-slate-800 ${getScoreColorClass(
                                  answer.score,
                                )}`}
                              >
                                {answer.score >= 100 && <CheckCircle2 className="w-3.5 h-3.5" />}
                                {answer.score}%
                              </span>
                            </div>

                            <button
                              type="button"
                              onClick={() => handlePlaySegment(answer)}
                              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold transition-all cursor-pointer ${
                                isCurrentlyPlaying
                                  ? "bg-emerald-600 text-white shadow-2xs"
                                  : "bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-100 dark:hover:bg-emerald-900/70"
                              }`}
                            >
                              {isCurrentlyPlaying ? (
                                <>
                                  <Pause className="w-3.5 h-3.5 fill-current" />
                                  <span>Tạm dừng</span>
                                </>
                              ) : (
                                <>
                                  <Volume2 className="w-3.5 h-3.5" />
                                  <span>Nghe lại</span>
                                </>
                              )}
                            </button>
                          </div>

                          {/* Reference Answer */}
                          <div className="rounded-2xl bg-slate-50 dark:bg-slate-800/60 p-3.5 space-y-1">
                            <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400 dark:text-slate-500">
                              Đáp án chuẩn
                            </p>
                            <p className="text-sm sm:text-[15px] font-semibold text-slate-900 dark:text-slate-100 leading-relaxed">
                              {answer.referenceText}
                            </p>
                          </div>

                          {/* User Answer */}
                          <div className="rounded-2xl bg-white dark:bg-slate-950/60 border border-slate-100 dark:border-slate-800 p-3.5 space-y-1">
                            <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400 dark:text-slate-500">
                              Câu trả lời của bạn
                            </p>
                            <p className="text-sm sm:text-[15px]">
                              {renderHighlightedUserAnswer(
                                answer.referenceText,
                                answer.userAnswer,
                              )}
                            </p>
                          </div>
                        </article>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>
          </>
        )}
      </main>

      {/* Delete Attempt Confirmation Modal */}
      <ConfirmationModal
        isOpen={deleteModalOpen}
        onClose={() => {
          if (!isDeleting) setDeleteModalOpen(false);
        }}
        onConfirm={handleConfirmDeleteAttempt}
        isLoading={isDeleting}
        title="Xóa lần nộp bài này?"
        message={
          selectedAttempt
            ? `Bạn có chắc muốn xóa Lần #${selectedAttempt.attemptNumber} (${selectedAttempt.overallScore}% - ${formatDictationModeLabel(selectedAttempt.dictationMode)}) khỏi lịch sử học tập không? Hành động này không thể hoàn tác.`
            : "Bạn có chắc muốn xóa lần nộp bài này khỏi lịch sử học tập không?"
        }
        confirmText="Xóa lần nộp"
        cancelText="Hủy"
      />
    </div>
  );
}

export default function LessonHistoryDetailPage() {
  return (
    <Suspense
      fallback={
        <div className="min-h-screen bg-[#F8FAF9] dark:bg-slate-950 flex items-center justify-center">
          <div className="w-10 h-10 border-4 border-emerald-200 border-t-emerald-600 rounded-full animate-spin" />
        </div>
      }
    >
      <LessonHistoryDetailContent />
    </Suspense>
  );
}
