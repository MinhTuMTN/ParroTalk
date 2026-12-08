"use client";

import React, { useState } from "react";
import {
  ArrowLeft,
  BookOpenCheck,
  Check,
  Clock,
  Eye,
  EyeOff,
  GraduationCap,
  Loader2,
  Send,
  SlidersHorizontal,
} from "lucide-react";
import type {
  ReadingContrastTheme,
  ReadingFontSize,
  ReadingPracticeMode,
  ReadingSessionStatus,
  ReadingTimerMode,
  ReadingUiPreferencesDto,
} from "../../types/reading";
import { formatClockSeconds } from "../../utils/questionLabels";

interface ExamTopBarProps {
  testTitle: string;
  mode: ReadingPracticeMode;
  timerMode: ReadingTimerMode;
  status: ReadingSessionStatus;
  timeLimitSeconds?: number | null;
  elapsedSeconds: number;
  uiPreferences: ReadingUiPreferencesDto;
  onChangeUiPreferences: (next: ReadingUiPreferencesDto) => void;
  savingState: "IDLE" | "SAVING" | "SAVED" | "ERROR";
  unansweredCount: number;
  reviewFlagCount: number;
  submitting: boolean;
  onExit: () => void;
  onSubmit: () => void;
}

export function ExamTopBar({
  testTitle,
  mode,
  timerMode,
  status,
  timeLimitSeconds,
  elapsedSeconds,
  uiPreferences,
  onChangeUiPreferences,
  savingState,
  unansweredCount,
  reviewFlagCount,
  submitting,
  onExit,
  onSubmit,
}: ExamTopBarProps) {
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [hideClock, setHideClock] = useState(false);

  const isCountdown = timerMode === "COUNTDOWN" && typeof timeLimitSeconds === "number";
  const remainingSeconds = isCountdown
    ? Math.max(0, (timeLimitSeconds ?? 0) - elapsedSeconds)
    : elapsedSeconds;
  const isCriticalTime = isCountdown && status === "IN_PROGRESS" && remainingSeconds <= 300;

  return (
    <>
      <header className="h-14 shrink-0 px-3 sm:px-5 bg-slate-900 text-white border-b border-slate-700 flex items-center justify-between gap-3 z-40">
        <div className="flex items-center gap-2.5 min-w-0">
          <button
            type="button"
            onClick={onExit}
            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-slate-800 hover:bg-slate-700 text-slate-200 shrink-0"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Thoát</span>
          </button>

          <span
            className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-[11px] font-extrabold shrink-0 ${
              mode === "EXAM"
                ? "bg-slate-700 text-slate-100"
                : "bg-emerald-600 text-white"
            }`}
          >
            {mode === "EXAM" ? (
              <>
                <GraduationCap className="w-3.5 h-3.5" />
                Thi thật IELTS
              </>
            ) : (
              <>
                <BookOpenCheck className="w-3.5 h-3.5" />
                Thi + Từ điển
              </>
            )}
          </span>

          <h1 className="text-xs sm:text-sm font-bold truncate text-slate-100">
            {testTitle}
          </h1>
        </div>

        {/* Center Clock */}
        <div className="flex items-center gap-2 shrink-0">
          {timerMode !== "UNTIMED" && (
            <div
              className={`inline-flex items-center gap-2 px-3 py-1 rounded-xl font-mono text-sm font-extrabold border ${
                isCriticalTime
                  ? "bg-rose-600/20 border-rose-500 text-rose-300 animate-pulse"
                  : "bg-slate-800 border-slate-700 text-white"
              }`}
            >
              <Clock className="w-4 h-4" />
              <span>
                {hideClock ? "••:••" : formatClockSeconds(remainingSeconds)}
              </span>
              {mode === "DICTIONARY" && (
                <button
                  type="button"
                  onClick={() => setHideClock((v) => !v)}
                  aria-label="Ẩn hoặc hiện đồng hồ"
                  className="text-slate-400 hover:text-white"
                >
                  {hideClock ? <Eye className="w-3.5 h-3.5" /> : <EyeOff className="w-3.5 h-3.5" />}
                </button>
              )}
            </div>
          )}
        </div>

        {/* Right Controls */}
        <div className="flex items-center gap-2 shrink-0 relative">
          {status === "IN_PROGRESS" && (
            <span className="hidden md:inline-flex items-center gap-1 text-[11px] text-slate-400 mr-1">
              {savingState === "SAVING" ? (
                <>
                  <Loader2 className="w-3 h-3 animate-spin" /> Đang lưu...
                </>
              ) : savingState === "SAVED" ? (
                <>
                  <Check className="w-3 h-3 text-emerald-400" /> Đã lưu
                </>
              ) : null}
            </span>
          )}

          {/* Display Settings Popover Trigger */}
          <button
            type="button"
            onClick={() => setSettingsOpen((v) => !v)}
            aria-label="Cài đặt hiển thị"
            className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700"
          >
            <SlidersHorizontal className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Hiển thị</span>
          </button>

          {settingsOpen && (
            <div className="absolute right-0 top-12 w-72 bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 rounded-2xl shadow-2xl border border-slate-200 dark:border-slate-700 p-4 space-y-4 z-50">
              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2">
                  Cỡ chữ (Text size)
                </p>
                <div className="grid grid-cols-3 gap-1.5">
                  {(
                    [
                      { value: "standard", label: "Chuẩn" },
                      { value: "large", label: "Lớn" },
                      { value: "xlarge", label: "Rất lớn" },
                    ] as { value: ReadingFontSize; label: string }[]
                  ).map((opt) => (
                    <button
                      key={opt.value}
                      type="button"
                      onClick={() =>
                        onChangeUiPreferences({ ...uiPreferences, fontSize: opt.value })
                      }
                      className={`py-1.5 rounded-lg text-xs font-bold border ${
                        uiPreferences.fontSize === opt.value
                          ? "bg-brand-600 text-white border-brand-600"
                          : "border-slate-200 dark:border-slate-700"
                      }`}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2">
                  Độ tương phản (Contrast)
                </p>
                <div className="space-y-1.5">
                  {(
                    [
                      { value: "black-on-white", label: "Chữ đen nền trắng" },
                      { value: "white-on-black", label: "Chữ trắng nền đen" },
                      { value: "yellow-on-black", label: "Chữ vàng nền đen" },
                    ] as { value: ReadingContrastTheme; label: string }[]
                  ).map((opt) => (
                    <button
                      key={opt.value}
                      type="button"
                      onClick={() =>
                        onChangeUiPreferences({
                          ...uiPreferences,
                          contrastTheme: opt.value,
                        })
                      }
                      className={`w-full text-left px-3 py-1.5 rounded-lg text-xs font-bold border ${
                        uiPreferences.contrastTheme === opt.value
                          ? "bg-brand-600 text-white border-brand-600"
                          : "border-slate-200 dark:border-slate-700"
                      }`}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          )}

          {status === "IN_PROGRESS" && (
            <button
              type="button"
              onClick={() => setConfirmOpen(true)}
              disabled={submitting}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-extrabold bg-emerald-600 hover:bg-emerald-500 text-white shadow-sm disabled:opacity-60"
            >
              <Send className="w-3.5 h-3.5" />
              Nộp bài
            </button>
          )}
        </div>
      </header>

      {/* Submit Confirmation Modal */}
      {confirmOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-sm p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-700 shadow-2xl max-w-md w-full p-6 space-y-4">
            <h2 className="text-lg font-extrabold text-slate-900 dark:text-slate-100">
              Xác nhận nộp bài Reading?
            </h2>
            <div className="space-y-2 text-sm text-slate-600 dark:text-slate-300">
              <p>
                Số câu chưa điền:{" "}
                <strong className={unansweredCount > 0 ? "text-amber-600" : "text-emerald-600"}>
                  {unansweredCount} câu
                </strong>
              </p>
              <p>
                Số câu đánh dấu Review:{" "}
                <strong className="text-slate-900 dark:text-slate-100">
                  {reviewFlagCount} câu
                </strong>
              </p>
              <p className="text-xs text-slate-500">
                Sau khi nộp bài, hệ thống sẽ chấm điểm, tính Band IELTS và mở khóa chế độ xem dẫn chứng + giải thích chi tiết.
              </p>
            </div>
            <div className="flex justify-end gap-2.5 pt-2">
              <button
                type="button"
                onClick={() => setConfirmOpen(false)}
                className="px-4 py-2 rounded-xl text-sm font-semibold text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
              >
                Làm tiếp
              </button>
              <button
                type="button"
                disabled={submitting}
                onClick={() => {
                  setConfirmOpen(false);
                  onSubmit();
                }}
                className="inline-flex items-center gap-2 px-5 py-2 rounded-xl text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white"
              >
                {submitting && <Loader2 className="w-4 h-4 animate-spin" />}
                Xác nhận nộp bài
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
