"use client";

import React, { useEffect, useRef } from "react";
import {
  AlertCircle,
  BookOpenCheck,
  Clock,
  GraduationCap,
  History,
  Play,
  RotateCcw,
  X,
} from "lucide-react";
import type { ReadingSessionSummaryDto } from "../../types/reading";
import {
  formatClockSeconds,
  formatTestTypeLabel,
} from "../../utils/questionLabels";

export interface ResumeOrRestartSessionModalProps {
  session: ReadingSessionSummaryDto | null;
  onClose: () => void;
  onResume: (session: ReadingSessionSummaryDto) => void;
  onStartNew: (session: ReadingSessionSummaryDto) => void;
}

function formatLastUpdatedLabel(isoString?: string | null): string {
  if (!isoString) return "Chưa rõ thời điểm";
  const parsed = new Date(isoString);
  if (Number.isNaN(parsed.getTime())) return "Chưa rõ thời điểm";

  const diffMs = Date.now() - parsed.getTime();
  const diffMinutes = Math.floor(diffMs / 60_000);

  if (diffMs >= 0 && diffMinutes < 1) {
    return "Vừa xong";
  }
  if (diffMs >= 0 && diffMinutes < 60) {
    return `${diffMinutes} phút trước`;
  }
  const diffHours = Math.floor(diffMinutes / 60);
  if (diffMs >= 0 && diffHours < 24) {
    return `${diffHours} giờ trước`;
  }
  const diffDays = Math.floor(diffHours / 24);
  if (diffMs >= 0 && diffDays < 7) {
    return `${diffDays} ngày trước`;
  }

  return new Intl.DateTimeFormat("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(parsed);
}

export function ResumeOrRestartSessionModal({
  session,
  onClose,
  onResume,
  onStartNew,
}: ResumeOrRestartSessionModalProps) {
  const resumeButtonRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!session) return;

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        onClose();
      }
    };

    window.addEventListener("keydown", handleKeyDown);
    const focusTimer = window.setTimeout(() => {
      resumeButtonRef.current?.focus();
    }, 0);

    return () => {
      window.removeEventListener("keydown", handleKeyDown);
      window.clearTimeout(focusTimer);
    };
  }, [session, onClose]);

  if (!session) return null;

  const totalQuestions = Math.max(0, session.totalQuestions ?? 0);
  const answeredCount = Math.max(
    0,
    totalQuestions > 0
      ? Math.min(session.answeredCount ?? 0, totalQuestions)
      : (session.answeredCount ?? 0)
  );
  const progressPercent =
    totalQuestions > 0 ? Math.round((answeredCount / totalQuestions) * 100) : 0;
  const lastUpdatedText = formatLastUpdatedLabel(
    session.updatedAt ?? session.createdAt
  );
  const modeLabel =
    session.mode === "EXAM" ? "Thi thật IELTS" : "Thi + Từ điển";

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 dark:bg-slate-950/75 backdrop-blur-sm p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="resume-or-restart-title"
      aria-describedby="resume-or-restart-desc"
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-2xl w-full max-w-lg max-h-[92vh] overflow-y-auto">
        {/* Header */}
        <div className="flex items-start justify-between gap-4 px-6 pt-6 pb-4 border-b border-slate-100 dark:border-slate-800">
          <div className="flex items-start gap-3 min-w-0">
            <div className="w-10 h-10 rounded-2xl bg-amber-100 dark:bg-amber-950/80 border border-amber-200 dark:border-amber-800/80 text-amber-700 dark:text-amber-300 flex items-center justify-center shrink-0">
              <Clock className="w-5 h-5" aria-hidden="true" />
            </div>
            <div className="min-w-0">
              <h2
                id="resume-or-restart-title"
                className="text-lg font-extrabold text-ink-900 dark:text-slate-100 leading-snug"
              >
                Bạn đang có phiên làm bài dở
              </h2>
              <p
                id="resume-or-restart-desc"
                className="mt-1 text-xs sm:text-sm text-ink-600 dark:text-slate-300 leading-relaxed"
              >
                Đề này đã có bản nháp đang lưu tự động. Chọn tiếp tục làm tiếp hoặc bắt đầu phiên mới.
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng hộp thoại"
            className="p-2 rounded-xl text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
          >
            <X className="w-5 h-5" aria-hidden="true" />
          </button>
        </div>

        {/* Body */}
        <div className="p-6 space-y-5">
          {/* Existing Session Summary Card */}
          <div className="rounded-2xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200/90 dark:border-slate-700/80 p-4 sm:p-5 space-y-4">
            <div className="flex flex-wrap items-center gap-2">
              <span className="px-2.5 py-0.5 rounded-full text-[11px] font-bold whitespace-nowrap bg-brand-50 dark:bg-emerald-950/70 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                {formatTestTypeLabel(session.testType)}
              </span>
              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-bold whitespace-nowrap bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-200 border border-slate-200 dark:border-slate-700">
                {session.mode === "EXAM" ? (
                  <GraduationCap
                    className="w-3.5 h-3.5 text-brand-600 dark:text-emerald-400 shrink-0"
                    aria-hidden="true"
                  />
                ) : (
                  <BookOpenCheck
                    className="w-3.5 h-3.5 text-brand-600 dark:text-emerald-400 shrink-0"
                    aria-hidden="true"
                  />
                )}
                {modeLabel}
              </span>
              {session.selectedPassages.length > 0 && (
                <span className="px-2.5 py-0.5 rounded-full text-[11px] font-semibold whitespace-nowrap bg-slate-200/70 dark:bg-slate-700/80 text-ink-700 dark:text-slate-200">
                  Passage {session.selectedPassages.join(", ")}
                </span>
              )}
            </div>

            <h3 className="text-base font-extrabold text-ink-900 dark:text-slate-100 leading-snug line-clamp-2">
              {session.testTitle}
            </h3>

            {/* Progress Bar */}
            <div className="space-y-2">
              <div className="flex items-center justify-between gap-2 text-xs">
                <span className="font-semibold text-ink-600 dark:text-slate-300">
                  Tiến độ hiện tại
                </span>
                <span className="font-extrabold text-ink-900 dark:text-slate-100 tabular-nums">
                  Đã trả lời {answeredCount} / {totalQuestions} câu
                </span>
              </div>
              <div
                className="h-2 w-full rounded-full bg-slate-200 dark:bg-slate-700 overflow-hidden"
                role="progressbar"
                aria-label="Tiến độ trả lời câu hỏi"
                aria-valuenow={answeredCount}
                aria-valuemin={0}
                aria-valuemax={totalQuestions}
              >
                <div
                  className="h-full rounded-full bg-brand-600 dark:bg-emerald-500 transition-all duration-300"
                  style={{ width: `${progressPercent}%` }}
                />
              </div>
            </div>

            {/* Elapsed Time & Last Updated */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 pt-1 border-t border-slate-200/80 dark:border-slate-700/80">
              <div className="flex items-center gap-2 text-xs text-ink-700 dark:text-slate-200 pt-2">
                <Clock
                  className="w-4 h-4 text-brand-600 dark:text-emerald-400 shrink-0"
                  aria-hidden="true"
                />
                <span className="text-ink-500 dark:text-slate-400">Đã làm:</span>
                <span className="font-bold tabular-nums">
                  {formatClockSeconds(session.elapsedSeconds)}
                </span>
              </div>
              <div className="flex items-center gap-2 text-xs text-ink-700 dark:text-slate-200 pt-2">
                <History
                  className="w-4 h-4 text-amber-600 dark:text-amber-400 shrink-0"
                  aria-hidden="true"
                />
                <span className="text-ink-500 dark:text-slate-400">Cập nhật:</span>
                <span className="font-bold truncate">{lastUpdatedText}</span>
              </div>
            </div>
          </div>

          {/* Safe Destructive Hint */}
          <div className="flex items-start gap-2.5 rounded-2xl bg-amber-50/90 dark:bg-amber-950/35 border border-amber-200/90 dark:border-amber-800/70 px-3.5 py-3 text-xs text-amber-900 dark:text-amber-200 leading-relaxed">
            <AlertCircle
              className="w-4 h-4 text-amber-700 dark:text-amber-400 shrink-0 mt-0.5"
              aria-hidden="true"
            />
            <p>
              Nếu chọn <strong>Làm phiên mới &amp; xóa phiên cũ</strong>, bản nháp hiện tại chỉ bị xóa vĩnh viễn sau khi bạn xác nhận nhấn <strong>Bắt đầu làm bài</strong> ở bước tiếp theo.
            </p>
          </div>

          {/* Primary & Secondary Actions */}
          <div className="space-y-2.5">
            <button
              ref={resumeButtonRef}
              type="button"
              onClick={() => onResume(session)}
              className="w-full inline-flex items-center justify-center gap-2 px-5 py-3 rounded-2xl text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
            >
              <Play className="w-4 h-4 shrink-0" aria-hidden="true" />
              Tiếp tục phiên cũ
            </button>

            <button
              type="button"
              onClick={() => onStartNew(session)}
              className="w-full inline-flex items-center justify-center gap-2 px-5 py-3 rounded-2xl text-sm font-bold border border-rose-200 dark:border-rose-800/80 bg-rose-50/80 hover:bg-rose-100 dark:bg-rose-950/40 dark:hover:bg-rose-950/70 text-rose-700 dark:text-rose-300 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
            >
              <RotateCcw className="w-4 h-4 shrink-0" aria-hidden="true" />
              Làm phiên mới &amp; xóa phiên cũ
            </button>
          </div>
        </div>

        {/* Footer */}
        <div className="px-6 py-3.5 bg-slate-50 dark:bg-slate-800/50 border-t border-slate-100 dark:border-slate-800 flex items-center justify-end rounded-b-3xl">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl text-sm font-semibold text-ink-600 dark:text-slate-300 hover:bg-slate-200/70 dark:hover:bg-slate-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
          >
            Đóng
          </button>
        </div>
      </div>
    </div>
  );
}
