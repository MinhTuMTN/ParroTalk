"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertTriangle,
  BookOpenCheck,
  Clock,
  GraduationCap,
  Loader2,
  Play,
  Sparkles,
  X,
} from "lucide-react";
import { readingService } from "../../services/readingService";
import type {
  ReadingPracticeMode,
  ReadingTestType,
  ReadingAnswerSource,
  ReadingTimerMode,
} from "../../types/reading";
import { formatTestTypeLabel } from "../../utils/questionLabels";

export interface StartReadingTarget {
  testId: string;
  title: string;
  testType: ReadingTestType;
  passageCount: number;
  totalQuestions: number;
  recommendedTimeMinutes: number;
  answerSource: ReadingAnswerSource;
}

interface StartReadingModalProps {
  target: StartReadingTarget | null;
  onClose: () => void;
}

export function StartReadingModal({ target, onClose }: StartReadingModalProps) {
  const router = useRouter();
  const [mode, setMode] = useState<ReadingPracticeMode>("EXAM");
  const [selectedPassages, setSelectedPassages] = useState<number[]>([1]);
  const [timerMode, setTimerMode] = useState<ReadingTimerMode>("COUNTUP");
  const [customMinutes, setCustomMinutes] = useState<number>(20);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!target) return;
    const all = Array.from({ length: Math.max(1, target.passageCount) }, (_, idx) => idx + 1);
    setSelectedPassages(all);
    setMode("EXAM");
    setTimerMode("COUNTUP");
    setCustomMinutes(all.length >= 3 ? 60 : all.length * 20);
    setError(null);
  }, [target]);

  if (!target) return null;

  const allPassageNumbers = Array.from(
    { length: Math.max(1, target.passageCount) },
    (_, idx) => idx + 1
  );

  const defaultMinutesForSelection =
    selectedPassages.length >= 3 ? 60 : Math.max(15, selectedPassages.length * 20);

  const togglePassage = (num: number) => {
    setSelectedPassages((prev) => {
      if (prev.includes(num)) {
        if (prev.length === 1) return prev; // Keep at least 1 selected
        const next = prev.filter((n) => n !== num);
        setCustomMinutes(next.length >= 3 ? 60 : next.length * 20);
        return next;
      }
      const next = [...prev, num].sort((a, b) => a - b);
      setCustomMinutes(next.length >= 3 ? 60 : next.length * 20);
      return next;
    });
  };

  const selectAllPassages = () => {
    setSelectedPassages(allPassageNumbers);
    setCustomMinutes(target.recommendedTimeMinutes || defaultMinutesForSelection);
  };

  const handleStart = async () => {
    setSubmitting(true);
    setError(null);
    try {
      const session = await readingService.startSession({
        testId: target.testId,
        mode,
        timerMode: mode === "EXAM" ? "COUNTDOWN" : timerMode,
        customTimeMinutes:
          mode === "DICTIONARY" && timerMode === "COUNTDOWN"
            ? customMinutes
            : undefined,
        selectedPassageNumbers: selectedPassages,
      });
      onClose();
      router.push(`/reading/session/${session.sessionId}`);
    } catch (err: unknown) {
      const message =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Không thể khởi tạo phiên luyện đọc. Vui lòng thử lại.";
      setError(message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="start-reading-title"
    >
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-2xl w-full max-w-2xl max-h-[92vh] overflow-y-auto">
        <div className="flex items-start justify-between gap-4 px-6 pt-6 pb-4 border-b border-slate-100 dark:border-slate-800">
          <div>
            <div className="flex items-center gap-2 mb-1">
              <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                {formatTestTypeLabel(target.testType)}
              </span>
              <span className="text-xs text-ink-500 dark:text-slate-400 font-medium">
                {target.passageCount} Passage · {target.totalQuestions} câu hỏi
              </span>
            </div>
            <h2
              id="start-reading-title"
              className="text-xl font-bold text-ink-900 dark:text-slate-100"
            >
              {target.title}
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng"
            className="p-2 rounded-xl text-slate-400 hover:text-slate-700 dark:hover:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-6 space-y-6">
          {target.answerSource === "MISSING" && (
            <div className="flex items-start gap-3 p-3.5 rounded-2xl bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800 text-amber-900 dark:text-amber-200 text-sm">
              <AlertTriangle className="w-5 h-5 shrink-0 mt-0.5 text-amber-600" />
              <p>
                Đề này hiện chưa có Answer Key. Bạn vẫn có thể luyện làm bài bình thường hoặc quay lại bước xác nhận đề để dán/nhờ AI giải đáp án.
              </p>
            </div>
          )}

          {/* Mode Selection */}
          <div>
            <p className="text-sm font-bold text-ink-800 dark:text-slate-200 mb-3">
              1. Chọn chế độ luyện tập
            </p>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <button
                type="button"
                onClick={() => setMode("EXAM")}
                className={`text-left p-4 rounded-2xl border-2 transition-all ${
                  mode === "EXAM"
                    ? "border-brand-600 bg-brand-50/70 dark:bg-emerald-950/40 shadow-sm"
                    : "border-slate-200 dark:border-slate-700 hover:border-brand-300"
                }`}
              >
                <div className="flex items-center justify-between mb-2">
                  <span className="inline-flex items-center gap-2 font-bold text-ink-900 dark:text-slate-100">
                    <GraduationCap className="w-5 h-5 text-brand-600 dark:text-emerald-400" />
                    Chế độ 1: Thi thật IELTS
                  </span>
                  {mode === "EXAM" && (
                    <span className="w-2.5 h-2.5 rounded-full bg-brand-600" />
                  )}
                </div>
                <p className="text-xs text-ink-600 dark:text-slate-300 leading-relaxed">
                  Giao diện chuẩn CD-IELTS (Inspera), Highlight &amp; Note, đếm ngược nghiêm ngặt {defaultMinutesForSelection} phút và <strong>không tra từ điển</strong> khi đang thi.
                </p>
              </button>

              <button
                type="button"
                onClick={() => setMode("DICTIONARY")}
                className={`text-left p-4 rounded-2xl border-2 transition-all ${
                  mode === "DICTIONARY"
                    ? "border-brand-600 bg-brand-50/70 dark:bg-emerald-950/40 shadow-sm"
                    : "border-slate-200 dark:border-slate-700 hover:border-brand-300"
                }`}
              >
                <div className="flex items-center justify-between mb-2">
                  <span className="inline-flex items-center gap-2 font-bold text-ink-900 dark:text-slate-100">
                    <BookOpenCheck className="w-5 h-5 text-brand-600 dark:text-emerald-400" />
                    Chế độ 2: Thi + Từ điển
                  </span>
                  {mode === "DICTIONARY" && (
                    <span className="w-2.5 h-2.5 rounded-full bg-brand-600" />
                  )}
                </div>
                <p className="text-xs text-ink-600 dark:text-slate-300 leading-relaxed">
                  Đầy đủ giao diện như Chế độ 1 kèm <strong>tra từ điển &amp; ngữ cảnh tức thì</strong> (double-click hoặc bôi đen), lưu Sổ từ vựng và tùy chỉnh đồng hồ.
                </p>
              </button>
            </div>
          </div>

          {/* Passage slicing */}
          {target.passageCount > 1 && (
            <div>
              <div className="flex items-center justify-between mb-2.5">
                <p className="text-sm font-bold text-ink-800 dark:text-slate-200">
                  2. Chọn phạm vi Passage
                </p>
                <button
                  type="button"
                  onClick={selectAllPassages}
                  className="text-xs font-semibold text-brand-600 dark:text-emerald-400 hover:underline"
                >
                  Chọn Full Test ({target.passageCount} Passages)
                </button>
              </div>
              <div className="flex flex-wrap gap-2.5">
                {allPassageNumbers.map((num) => {
                  const checked = selectedPassages.includes(num);
                  return (
                    <button
                      key={num}
                      type="button"
                      onClick={() => togglePassage(num)}
                      className={`px-4 py-2.5 rounded-xl text-sm font-semibold border transition-all ${
                        checked
                          ? "bg-brand-600 text-white border-brand-600 shadow-sm"
                          : "bg-slate-50 dark:bg-slate-800 text-ink-700 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-brand-400"
                      }`}
                    >
                      Passage {num}
                    </button>
                  );
                })}
              </div>
              <p className="mt-1.5 text-xs text-ink-500 dark:text-slate-400">
                Có thể làm trọn bộ Full Test hoặc tích chọn lẻ từng Passage (20 phút/Passage).
              </p>
            </div>
          )}

          {/* Timer Config for Mode 2 */}
          {mode === "DICTIONARY" && (
            <div className="p-4 rounded-2xl bg-ink-50 dark:bg-slate-800/70 border border-ink-100 dark:border-slate-700 space-y-3">
              <div className="flex items-center gap-2 text-sm font-bold text-ink-800 dark:text-slate-200">
                <Clock className="w-4 h-4 text-brand-600" />
                Tùy chỉnh đồng hồ (Chế độ 2)
              </div>
              <div className="flex flex-wrap gap-2">
                {(
                  [
                    { value: "COUNTUP", label: "Bấm giờ đếm xuôi" },
                    { value: "COUNTDOWN", label: "Đếm ngược giới hạn" },
                    { value: "UNTIMED", label: "Không giới hạn giờ" },
                  ] as const
                ).map((opt) => (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => setTimerMode(opt.value)}
                    className={`px-3.5 py-2 rounded-xl text-xs font-bold border transition-all ${
                      timerMode === opt.value
                        ? "bg-brand-600 text-white border-brand-600"
                        : "bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-300 border-slate-200 dark:border-slate-700"
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
              {timerMode === "COUNTDOWN" && (
                <div className="flex items-center gap-3 pt-1">
                  <label className="text-xs font-semibold text-ink-600 dark:text-slate-300">
                    Thời gian (phút):
                  </label>
                  <input
                    type="number"
                    min={5}
                    max={180}
                    value={customMinutes}
                    onChange={(e) =>
                      setCustomMinutes(Math.max(1, Math.min(180, Number(e.target.value) || 20)))
                    }
                    className="w-24 px-3 py-1.5 rounded-xl border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 text-sm font-bold text-ink-900 dark:text-slate-100"
                  />
                </div>
              )}
            </div>
          )}

          {error && (
            <div className="p-3 rounded-xl bg-rose-50 dark:bg-rose-950/50 border border-rose-200 dark:border-rose-800 text-rose-700 dark:text-rose-300 text-sm">
              {error}
            </div>
          )}
        </div>

        <div className="px-6 py-4 bg-slate-50 dark:bg-slate-800/50 border-t border-slate-100 dark:border-slate-800 flex items-center justify-end gap-3 rounded-b-3xl">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2.5 rounded-xl text-sm font-semibold text-ink-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-700 transition-colors"
          >
            Hủy
          </button>
          <button
            type="button"
            disabled={submitting}
            onClick={handleStart}
            className="inline-flex items-center gap-2 px-6 py-2.5 rounded-xl text-sm font-bold bg-brand-600 hover:bg-brand-700 text-white shadow-sm disabled:opacity-60 transition-all"
          >
            {submitting ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin" />
                Đang mở phòng thi...
              </>
            ) : (
              <>
                {mode === "DICTIONARY" ? (
                  <Sparkles className="w-4 h-4" />
                ) : (
                  <Play className="w-4 h-4" />
                )}
                Bắt đầu làm bài
              </>
            )}
          </button>
        </div>
      </div>
    </div>
  );
}
