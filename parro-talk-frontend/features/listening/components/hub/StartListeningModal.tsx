"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertTriangle,
  Clock,
  GraduationCap,
  Headphones,
  Loader2,
  Play,
  Sparkles,
  X,
} from "lucide-react";
import { listeningService } from "../../services/listeningService";
import type {
  ListeningAnswerSource,
  ListeningPracticeMode,
  ListeningTimerMode,
} from "../../types/listening";
import { formatClockSeconds } from "../../utils/listeningLabels";

export interface StartListeningTarget {
  testId: string;
  title: string;
  partCount: number;
  totalQuestions: number;
  audioDurationSeconds: number;
  answerSource: ListeningAnswerSource;
}

interface StartListeningModalProps {
  target: StartListeningTarget | null;
  onClose: () => void;
}

export function StartListeningModal({ target, onClose }: StartListeningModalProps) {
  const router = useRouter();
  const [mode, setMode] = useState<ListeningPracticeMode>("EXAM");
  const [selectedParts, setSelectedParts] = useState<number[]>([1]);
  const [timerMode, setTimerMode] = useState<ListeningTimerMode>("COUNTUP");
  const [customMinutes, setCustomMinutes] = useState<number>(30);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!target) return;
    const all = Array.from({ length: Math.max(1, target.partCount) }, (_, idx) => idx + 1);
    setSelectedParts(all);
    setMode("EXAM");
    setTimerMode("COUNTUP");
    setCustomMinutes(Math.max(5, Math.ceil(((target.audioDurationSeconds || 1800) + 120) / 60)));
    setError(null);
  }, [target]);

  if (!target) return null;

  const allPartNumbers = Array.from(
    { length: Math.max(1, target.partCount) },
    (_, idx) => idx + 1
  );

  const togglePart = (num: number) => {
    setSelectedParts((prev) => {
      if (prev.includes(num)) {
        if (prev.length === 1) return prev;
        return prev.filter((n) => n !== num);
      }
      return [...prev, num].sort((a, b) => a - b);
    });
  };

  const handleStart = async () => {
    setSubmitting(true);
    setError(null);
    try {
      const session = await listeningService.startSession({
        testId: target.testId,
        mode,
        timerMode: mode === "EXAM" ? "COUNTDOWN" : timerMode,
        customTimeMinutes:
          mode === "PRACTICE" && timerMode === "COUNTDOWN" ? customMinutes : undefined,
        selectedPartNumbers: selectedParts,
      });
      onClose();
      router.push(`/listening/session/${session.sessionId}`);
    } catch (err: unknown) {
      const message =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Không thể khởi tạo phiên luyện nghe. Vui lòng thử lại.";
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
      aria-labelledby="start-listening-title"
    >
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-2xl w-full max-w-2xl max-h-[92vh] overflow-y-auto">
        <div className="flex items-start justify-between gap-4 px-6 pt-6 pb-4 border-b border-slate-100 dark:border-slate-800">
          <div>
            <div className="flex items-center gap-2 mb-1">
              <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                IELTS Listening
              </span>
              <span className="text-xs text-ink-500 dark:text-slate-400 font-medium">
                {target.partCount} Parts · {target.totalQuestions} câu hỏi
                {target.audioDurationSeconds > 0
                  ? ` · Audio ${formatClockSeconds(target.audioDurationSeconds)}`
                  : ""}
              </span>
            </div>
            <h2
              id="start-listening-title"
              className="text-xl font-bold text-ink-900 dark:text-slate-100"
            >
              {target.title}
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng"
            className="p-2 rounded-xl text-slate-400 hover:text-slate-700 dark:hover:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-6 space-y-6">
          {target.answerSource === "MISSING" && (
            <div className="flex items-start gap-3 p-3.5 rounded-2xl bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800 text-amber-900 dark:text-amber-200 text-sm">
              <AlertTriangle className="w-5 h-5 shrink-0 mt-0.5 text-amber-600" />
              <p>
                Đề này hiện chưa có Answer Key. Bạn vẫn có thể luyện nghe và bổ sung đáp án sau trong trình chỉnh sửa.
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
                    Chế độ 1: Thi thật IDP
                  </span>
                  {mode === "EXAM" && <span className="w-2.5 h-2.5 rounded-full bg-brand-600" />}
                </div>
                <p className="text-xs text-ink-600 dark:text-slate-300 leading-relaxed">
                  Màn hình <strong>Test Sound</strong> → audio chạy 1 lần duy nhất (không pause/tua), thêm <strong>2 phút</strong> kiểm tra cuối, khóa từ điển &amp; transcript.
                </p>
              </button>

              <button
                type="button"
                onClick={() => setMode("PRACTICE")}
                className={`text-left p-4 rounded-2xl border-2 transition-all ${
                  mode === "PRACTICE"
                    ? "border-brand-600 bg-brand-50/70 dark:bg-emerald-950/40 shadow-sm"
                    : "border-slate-200 dark:border-slate-700 hover:border-brand-300"
                }`}
              >
                <div className="flex items-center justify-between mb-2">
                  <span className="inline-flex items-center gap-2 font-bold text-ink-900 dark:text-slate-100">
                    <Headphones className="w-5 h-5 text-brand-600 dark:text-emerald-400" />
                    Chế độ 2: Luyện tập
                  </span>
                  {mode === "PRACTICE" && <span className="w-2.5 h-2.5 rounded-full bg-brand-600" />}
                </div>
                <p className="text-xs text-ink-600 dark:text-slate-300 leading-relaxed">
                  Đầy đủ điều khiển audio (<strong>pause, tua ±5s, tốc độ 0.75–1.5x</strong>), mở tra từ điển ngữ cảnh và tùy chọn bật/tắt <strong>Transcript</strong>.
                </p>
              </button>
            </div>
          </div>

          {/* Part Selection */}
          {target.partCount > 1 && (
            <div>
              <div className="flex items-center justify-between mb-2.5">
                <p className="text-sm font-bold text-ink-800 dark:text-slate-200">
                  2. Chọn phạm vi Part
                </p>
                <button
                  type="button"
                  onClick={() => setSelectedParts(allPartNumbers)}
                  className="text-xs font-semibold text-brand-600 dark:text-emerald-400 hover:underline"
                >
                  Chọn Full Test ({target.partCount} Parts)
                </button>
              </div>
              <div className="flex flex-wrap gap-2.5">
                {allPartNumbers.map((num) => {
                  const checked = selectedParts.includes(num);
                  return (
                    <button
                      key={num}
                      type="button"
                      onClick={() => togglePart(num)}
                      className={`px-4 py-2.5 rounded-xl text-sm font-semibold border transition-all ${
                        checked
                          ? "bg-brand-600 text-white border-brand-600 shadow-sm"
                          : "bg-slate-50 dark:bg-slate-800 text-ink-700 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-brand-400"
                      }`}
                    >
                      Part {num}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          {/* Timer Config for Practice Mode */}
          {mode === "PRACTICE" && (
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
                    className={`px-3.5 py-2 rounded-xl text-xs font-bold border ${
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
                    min={1}
                    max={120}
                    value={customMinutes}
                    onChange={(e) =>
                      setCustomMinutes(Math.max(1, Math.min(120, Number(e.target.value) || 30)))
                    }
                    className="w-24 px-3 py-1.5 rounded-xl border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 text-sm font-bold"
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
            className="px-4 py-2.5 rounded-xl text-sm font-semibold text-ink-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-700"
          >
            Hủy
          </button>
          <button
            type="button"
            disabled={submitting}
            onClick={handleStart}
            className="inline-flex items-center gap-2 px-6 py-2.5 rounded-xl text-sm font-bold bg-brand-600 hover:bg-brand-700 text-white shadow-sm disabled:opacity-60"
          >
            {submitting ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin" />
                Đang mở phòng thi...
              </>
            ) : (
              <>
                {mode === "PRACTICE" ? (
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
