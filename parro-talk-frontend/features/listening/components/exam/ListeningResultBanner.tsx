"use client";

import React, { useState } from "react";
import { Award, ChevronDown, ChevronUp, Clock, Filter, RotateCcw } from "lucide-react";
import type { ListeningGradingResultDto } from "../../types/listening";
import {
  formatClockSeconds,
  formatListeningQuestionTypeLabel,
} from "../../utils/listeningLabels";

interface ListeningResultBannerProps {
  grading: ListeningGradingResultDto;
  elapsedSeconds: number;
  filterWrongOnly: boolean;
  onToggleFilterWrongOnly: () => void;
  onRetake: () => void;
}

export function ListeningResultBanner({
  grading,
  elapsedSeconds,
  filterWrongOnly,
  onToggleFilterWrongOnly,
  onRetake,
}: ListeningResultBannerProps) {
  const [expanded, setExpanded] = useState(true);

  return (
    <div className="shrink-0 bg-gradient-to-r from-emerald-50 via-white to-brand-50 dark:from-slate-900 dark:via-slate-900 dark:to-emerald-950/30 border-b border-emerald-200 dark:border-slate-700 px-4 sm:px-6 py-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-4">
          <div className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-2xl bg-brand-600 text-white font-extrabold text-sm shadow-sm">
            <Award className="w-4 h-4" />
            Band {grading.estimatedBand.toFixed(1)}
          </div>
          <div className="text-xs sm:text-sm font-bold text-slate-800 dark:text-slate-100">
            Đúng {grading.correctCount}/{grading.totalQuestions} câu ({grading.accuracyPercent}%)
          </div>
          <div className="inline-flex items-center gap-1 text-xs font-semibold text-slate-600 dark:text-slate-300">
            <Clock className="w-3.5 h-3.5" />
            {formatClockSeconds(elapsedSeconds)}
          </div>
          {grading.scaledBandNote && (
            <span className="text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">
              {grading.scaledBandNote}
            </span>
          )}
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={onToggleFilterWrongOnly}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold border ${
              filterWrongOnly
                ? "bg-rose-600 text-white border-rose-600"
                : "bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-200 border-slate-200 dark:border-slate-700"
            }`}
          >
            <Filter className="w-3.5 h-3.5" />
            {filterWrongOnly ? "Đang lọc câu sai" : "Chỉ xem câu sai"}
          </button>
          <button
            type="button"
            onClick={onRetake}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:border-brand-500"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            Làm lại
          </button>
          <button
            type="button"
            onClick={() => setExpanded((v) => !v)}
            aria-label="Thu gọn hoặc mở rộng thống kê"
            className="p-1.5 rounded-lg text-slate-500 hover:bg-slate-200/60 dark:hover:bg-slate-800"
          >
            {expanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </button>
        </div>
      </div>

      {expanded && grading.typeBreakdown.length > 0 && (
        <div className="flex flex-wrap gap-2 mt-2.5 pt-2.5 border-t border-emerald-200/60 dark:border-slate-800">
          {grading.typeBreakdown.map((tb) => (
            <div
              key={tb.questionType}
              className="px-3 py-1 rounded-xl bg-white dark:bg-slate-800 border border-slate-200/80 dark:border-slate-700 text-[11px] font-bold flex items-center gap-2"
            >
              <span className="text-slate-600 dark:text-slate-300">
                {formatListeningQuestionTypeLabel(tb.questionType)}:
              </span>
              <span
                className={
                  tb.accuracyPercent >= 70
                    ? "text-emerald-600 dark:text-emerald-400"
                    : "text-amber-600 dark:text-amber-400"
                }
              >
                {tb.correctCount}/{tb.totalCount} ({tb.accuracyPercent}%)
              </span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
