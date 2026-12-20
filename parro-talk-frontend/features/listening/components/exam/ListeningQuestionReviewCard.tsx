"use client";

import React, { useState } from "react";
import { CheckCircle2, Crosshair, Loader2, Sparkles, XCircle } from "lucide-react";
import { listeningService } from "../../services/listeningService";
import type {
  ListeningAnswerSpecDto,
  ListeningQuestionResultDto,
} from "../../types/listening";
import { formatClockSeconds } from "../../utils/listeningLabels";

interface ListeningQuestionReviewCardProps {
  testId: string;
  partNumber: number;
  result: ListeningQuestionResultDto;
  isAuthenticated: boolean;
  onLocateEvidence: (payload: {
    partNumber: number;
    segmentId?: string | null;
    timestampSec?: number | null;
    quote?: string | null;
  }) => void;
  onExplanationUpdated: (spec: ListeningAnswerSpecDto) => void;
}

export function ListeningQuestionReviewCard({
  testId,
  partNumber,
  result,
  isAuthenticated,
  onLocateEvidence,
  onExplanationUpdated,
}: ListeningQuestionReviewCardProps) {
  const [explaining, setExplaining] = useState(false);
  const [explainError, setExplainError] = useState<string | null>(null);

  const handleExplainAi = async () => {
    setExplaining(true);
    setExplainError(null);
    try {
      const updated = await listeningService.explainQuestion(testId, result.questionNumber);
      onExplanationUpdated(updated);
    } catch {
      setExplainError("Không thể tạo giải thích AI lúc này.");
    } finally {
      setExplaining(false);
    }
  };

  const hasEvidence = Boolean(
    result.evidenceQuote ||
      result.evidenceSegmentId ||
      typeof result.evidenceTimestampSec === "number"
  );

  return (
    <div
      className={`mt-2.5 p-3 rounded-2xl border text-xs space-y-2 ${
        result.correct
          ? "bg-emerald-50/80 dark:bg-emerald-950/30 border-emerald-200 dark:border-emerald-800/60"
          : "bg-rose-50/80 dark:bg-rose-950/30 border-rose-200 dark:border-rose-800/60"
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          {result.correct ? (
            <span className="inline-flex items-center gap-1 font-extrabold text-emerald-700 dark:text-emerald-300">
              <CheckCircle2 className="w-4 h-4" />
              Q{result.questionNumber}: Đúng
            </span>
          ) : (
            <span className="inline-flex items-center gap-1 font-extrabold text-rose-700 dark:text-rose-300">
              <XCircle className="w-4 h-4" />
              Q{result.questionNumber}: {result.skipped ? "Bỏ trống" : "Chưa đúng"}
            </span>
          )}

          {result.aiGenerated && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300">
              <Sparkles className="w-3 h-3" />
              AI gợi ý
            </span>
          )}
        </div>

        <div className="flex items-center gap-2">
          {hasEvidence && (
            <button
              type="button"
              onClick={() =>
                onLocateEvidence({
                  partNumber,
                  segmentId: result.evidenceSegmentId,
                  timestampSec: result.evidenceTimestampSec,
                  quote: result.evidenceQuote,
                })
              }
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg font-bold bg-white dark:bg-slate-900 border border-emerald-300 dark:border-emerald-700 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-50"
            >
              <Crosshair className="w-3.5 h-3.5" />
              Định vị dẫn chứng
              {typeof result.evidenceTimestampSec === "number" && (
                <span className="font-mono opacity-80">
                  ({formatClockSeconds(result.evidenceTimestampSec)})
                </span>
              )}
            </button>
          )}
          {(!result.explanationVn || !result.evidenceQuote) && isAuthenticated && (
            <button
              type="button"
              disabled={explaining}
              onClick={handleExplainAi}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg font-bold bg-amber-500 hover:bg-amber-600 text-white disabled:opacity-60"
            >
              {explaining ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Sparkles className="w-3.5 h-3.5" />
              )}
              Giải thích bằng AI
            </button>
          )}
        </div>
      </div>

      <div className="flex flex-wrap gap-x-5 gap-y-1 text-slate-700 dark:text-slate-300">
        <span>
          Bạn chọn:{" "}
          <strong
            className={
              result.correct
                ? "text-emerald-700 dark:text-emerald-300"
                : "text-rose-700 dark:text-rose-300"
            }
          >
            {result.userAnswer || "(trống)"}
          </strong>
        </span>
        <span>
          Đáp án đúng:{" "}
          <strong className="text-emerald-800 dark:text-emerald-200">
            {result.correctAnswer || "Chưa có"}
          </strong>
        </span>
      </div>

      {result.explanationVn && (
        <p className="text-slate-700 dark:text-slate-200 leading-relaxed pt-1 border-t border-black/5 dark:border-white/10">
          {result.explanationVn}
        </p>
      )}
      {explainError && <p className="text-rose-600">{explainError}</p>}
    </div>
  );
}
