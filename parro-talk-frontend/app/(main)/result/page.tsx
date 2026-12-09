"use client";

import { Suspense, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import {
  ArrowRight,
  Award,
  CheckCircle,
  Headphones,
  RotateCcw,
  XCircle,
} from "lucide-react";
import { lessonService, type DictationMode } from "@/features/lesson/services/lessonService";
import { useLessonStudyNotes } from "@/features/practice/hooks/useLessonStudyNotes";
import LessonStudyNotesPanel from "@/features/practice/components/LessonStudyNotesPanel";
import VocabularyDetailPopup from "@/components/vocabulary/VocabularyDetailPopup";

interface StoredResultState {
  lessonId: string;
  lessonTitle?: string;
  mode?: DictationMode;
  score: number;
  passed: boolean;
  struggledSegmentIds?: string[];
}

function ResultPageContent() {
  const searchParams = useSearchParams();
  const queryLessonId = searchParams.get("lessonId");
  const queryMode = searchParams.get("mode") as DictationMode | null;

  const [result, setResult] = useState<StoredResultState | null>(null);
  const [loadingResult, setLoadingResult] = useState(true);
  const [selectedWord, setSelectedWord] = useState<string | null>(null);

  useEffect(() => {
    let active = true;

    const hydrate = async () => {
      setLoadingResult(true);
      let stored: StoredResultState | null = null;
      const raw = localStorage.getItem("parrotalk_last_result");
      if (raw) {
        try {
          const parsed = JSON.parse(raw) as StoredResultState;
          if (parsed && parsed.lessonId) {
            stored = parsed;
          }
        } catch (e) {
          console.error("Failed to parse result data", e);
        }
      }

      if (stored && (!queryLessonId || stored.lessonId === queryLessonId)) {
        if (!active) return;
        setResult(stored);
        setLoadingResult(false);
        return;
      }

      const targetLessonId = queryLessonId || stored?.lessonId;
      if (!targetLessonId) {
        if (!active) return;
        setResult(null);
        setLoadingResult(false);
        return;
      }

      try {
        const latest = await lessonService.getLatestLessonResult(
          targetLessonId,
          queryMode ?? undefined
        );
        if (!active) return;
        setResult({
          lessonId: latest.lessonId,
          lessonTitle: latest.lessonTitle ?? undefined,
          mode: latest.mode,
          score: latest.score,
          passed: latest.passed,
          struggledSegmentIds: latest.struggledSegmentIds ?? [],
        });
      } catch {
        if (!active) return;
        if (queryLessonId) {
          // Even if no history record exists, keep lessonId so user can still view lesson study notes
          setResult({
            lessonId: queryLessonId,
            mode: queryMode ?? "FULL",
            score: 0,
            passed: true,
            struggledSegmentIds: [],
          });
        } else {
          setResult(null);
        }
      } finally {
        if (active) setLoadingResult(false);
      }
    };

    void hydrate();
    return () => {
      active = false;
    };
  }, [queryLessonId, queryMode]);

  const effectiveLessonId = result?.lessonId ?? queryLessonId ?? "";

  const studyNotes = useLessonStudyNotes({
    lessonId: effectiveLessonId,
    enabled: Boolean(effectiveLessonId),
  });

  const struggledSegmentIds = useMemo(
    () => new Set(result?.struggledSegmentIds ?? []),
    [result?.struggledSegmentIds]
  );

  if (loadingResult) {
    return (
      <div className="flex flex-col items-center justify-center min-h-[calc(100vh-80px)] bg-gray-50 dark:bg-slate-950 p-6 animate-pulse">
        <div className="w-12 h-12 border-4 border-gray-200 dark:border-slate-800 border-t-green-500 rounded-full animate-spin mb-4" />
        <p className="text-gray-400 dark:text-slate-400 font-bold">Loading results...</p>
      </div>
    );
  }

  if (!result) {
    return (
      <div className="flex flex-col items-center justify-center min-h-[calc(100vh-80px)] bg-gray-50 dark:bg-slate-950 p-6 text-center">
        <div className="bg-white dark:bg-slate-900 p-8 rounded-3xl shadow-lg border border-gray-100 dark:border-slate-800 max-w-md w-full space-y-4">
          <h1 className="text-xl font-black text-gray-800 dark:text-slate-100">
            Không tìm thấy kết quả bài nghe
          </h1>
          <p className="text-sm text-gray-500 dark:text-slate-400">
            Hãy chọn một bài học từ thư viện để luyện nghe và xem tổng hợp kiến thức.
          </p>
          <Link
            href="/library"
            className="w-full py-3.5 rounded-xl bg-gray-900 dark:bg-emerald-600 text-white font-bold inline-flex items-center justify-center gap-2 hover:bg-gray-800 dark:hover:bg-emerald-700 transition-colors"
          >
            <span>Về Thư viện</span>
            <ArrowRight size={16} />
          </Link>
        </div>
      </div>
    );
  }

  const { score, passed: isPassed, lessonId, lessonTitle } = result;

  return (
    <div className="min-h-[calc(100vh-80px)] bg-gray-50 dark:bg-slate-950 px-4 py-6 sm:px-6 sm:py-8">
      <div className="max-w-5xl mx-auto space-y-6">
        {/* Top Score Summary Card */}
        <div className="bg-white dark:bg-slate-900 p-6 sm:p-8 rounded-3xl shadow-md border border-gray-100 dark:border-slate-800 flex flex-col md:flex-row items-center justify-between gap-6">
          <div className="flex items-center gap-5 text-center md:text-left flex-col sm:flex-row">
            {isPassed ? (
              <div className="w-20 h-20 bg-green-100 dark:bg-emerald-950/60 text-green-500 dark:text-emerald-400 rounded-full flex items-center justify-center shrink-0">
                <CheckCircle size={40} />
              </div>
            ) : (
              <div className="w-20 h-20 bg-red-100 dark:bg-rose-950/60 text-red-500 dark:text-rose-400 rounded-full flex items-center justify-center shrink-0">
                <XCircle size={40} />
              </div>
            )}

            <div>
              {lessonTitle && (
                <p className="text-xs font-extrabold uppercase tracking-wider text-emerald-600 dark:text-emerald-400 mb-1">
                  {lessonTitle}
                </p>
              )}
              <h1 className="text-2xl sm:text-3xl font-black text-gray-800 dark:text-slate-100">
                {isPassed ? "Great Job!" : "Keep Trying!"}
              </h1>
              <p className="text-sm text-gray-500 dark:text-slate-400 font-medium mt-1">
                {isPassed
                  ? "Bạn đã hoàn thành bài nghe. Hãy ôn lại từ vựng và cấu trúc câu quan trọng bên dưới."
                  : "Bạn có thể ôn lại kiến thức bên dưới và thử nghe lại bài học này."}
              </p>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row items-center gap-4 w-full md:w-auto shrink-0">
            <div className="bg-gray-50 dark:bg-slate-800/80 px-6 py-4 rounded-2xl flex items-center gap-3 border border-gray-100 dark:border-slate-700 w-full sm:w-auto justify-center">
              <Award className="text-yellow-500 shrink-0" size={28} />
              <div className="text-left">
                <span className="block text-[10px] font-bold text-gray-400 dark:text-slate-400 tracking-widest uppercase">
                  Your Score
                </span>
                <span
                  className={`text-3xl font-black tabular-nums ${
                    isPassed
                      ? "text-green-500 dark:text-emerald-400"
                      : "text-red-500 dark:text-rose-400"
                  }`}
                >
                  {score.toFixed(1)}{" "}
                  <span className="text-base text-gray-400 dark:text-slate-500">/10</span>
                </span>
              </div>
            </div>

            <div className="flex flex-col gap-2 w-full sm:w-auto">
              {lessonId && (
                <Link
                  href={`/practice/${lessonId}?tab=takeaways`}
                  className="px-4 py-2.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 font-bold text-xs sm:text-sm hover:bg-emerald-100 dark:hover:bg-emerald-900/60 transition-colors flex items-center justify-center gap-2 whitespace-nowrap"
                >
                  <Headphones size={16} />
                  <span>Xem cùng audio/video</span>
                </Link>
              )}
              <div className="flex gap-2">
                {lessonId && !isPassed && (
                  <Link
                    href={`/practice/${lessonId}`}
                    className="flex-1 px-4 py-2.5 rounded-xl bg-orange-100 dark:bg-amber-950/60 text-orange-600 dark:text-amber-300 font-bold text-xs sm:text-sm hover:bg-orange-200 transition-colors flex items-center justify-center gap-1.5"
                  >
                    <RotateCcw size={15} />
                    <span>Try Again</span>
                  </Link>
                )}
                <Link
                  href="/library"
                  className="flex-1 px-5 py-2.5 rounded-xl bg-gray-900 dark:bg-emerald-600 text-white font-bold text-xs sm:text-sm shadow-sm hover:bg-gray-800 dark:hover:bg-emerald-700 transition-colors flex items-center justify-center gap-1.5 whitespace-nowrap"
                >
                  <span>Continue Learning</span>
                  <ArrowRight size={15} />
                </Link>
              </div>
            </div>
          </div>
        </div>

        {/* Study Notes Section */}
        <div className="bg-white dark:bg-slate-900 p-5 sm:p-7 rounded-3xl shadow-sm border border-gray-100 dark:border-slate-800 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-gray-100 dark:border-slate-800 pb-3">
            <div>
              <h2 className="text-lg sm:text-xl font-black text-gray-900 dark:text-slate-100">
                Tổng hợp kiến thức bài nghe
              </h2>
              <p className="text-xs text-gray-500 dark:text-slate-400">
                Từ vựng trọng tâm, cấu trúc câu và ví dụ mở rộng từ bài dictation bạn vừa hoàn thành.
              </p>
            </div>
          </div>

          <LessonStudyNotesPanel
            lessonId={effectiveLessonId}
            lessonTitle={lessonTitle}
            data={studyNotes.data}
            loading={studyNotes.loading}
            error={studyNotes.error}
            isPolling={studyNotes.isPolling}
            onRetry={() => void studyNotes.retry()}
            progressiveUnlock={false}
            struggledSegmentIds={struggledSegmentIds}
            onWordClick={setSelectedWord}
          />
        </div>
      </div>

      {selectedWord && (
        <VocabularyDetailPopup
          word={selectedWord}
          onClose={() => setSelectedWord(null)}
        />
      )}
    </div>
  );
}

export default function ResultPage() {
  return (
    <Suspense
      fallback={
        <div className="flex flex-col items-center justify-center min-h-[calc(100vh-80px)] bg-gray-50 dark:bg-slate-950 p-6 animate-pulse">
          <div className="w-12 h-12 border-4 border-gray-200 dark:border-slate-800 border-t-green-500 rounded-full animate-spin mb-4" />
          <p className="text-gray-400 dark:text-slate-400 font-bold">Loading results...</p>
        </div>
      }
    >
      <ResultPageContent />
    </Suspense>
  );
}
