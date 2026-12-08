"use client";

import { useEffect } from "react";
import {
  ArrowRight,
  CheckCircle2,
  Clock,
  Lightbulb,
  Volume2,
  XCircle,
} from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type { SubmitCustomListAnswerResponse } from "../../../types/customList";
import {
  formatMasteryLabel,
  playPronunciationWithFallback,
} from "../customListUtils";

export function PracticeAnswerFeedback({
  feedback,
  isLastCard,
  retryAttempt,
  onNext,
}: {
  feedback: SubmitCustomListAnswerResponse;
  isLastCard: boolean;
  retryAttempt?: boolean;
  onNext: () => void;
}) {
  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      if (e.key === "Enter" && !e.shiftKey) {
        const tag = (e.target as HTMLElement)?.tagName;
        if (tag !== "TEXTAREA") {
          e.preventDefault();
          onNext();
        }
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [onNext]);

  const mastery = formatMasteryLabel(feedback.masteryLevel);

  return (
    <div
      className={`mt-6 space-y-3 rounded-2xl border p-4 text-xs ${
        feedback.isCorrect
          ? "border-emerald-200 bg-emerald-50/70"
          : "border-rose-200 bg-rose-50/70"
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div
          className={`inline-flex items-center gap-1.5 text-sm font-bold ${
            feedback.isCorrect ? "text-emerald-800" : "text-rose-800"
          }`}
        >
          {feedback.isCorrect ? (
            <>
              <CheckCircle2 className="h-4.5 w-4.5 text-emerald-600" />
              Chính xác!
            </>
          ) : (
            <>
              <XCircle className="h-4.5 w-4.5 text-rose-600" />
              Chưa đúng — Đáp án đúng:{" "}
              <span className="underline decoration-rose-400">
                {feedback.correctAnswer}
              </span>
            </>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <span
            className={`rounded-full border px-2 py-0.5 text-[11px] font-semibold ${mastery.badgeClass}`}
          >
            {mastery.label}
          </span>
          <span className="inline-flex items-center gap-1 rounded-full bg-white px-2.5 py-0.5 text-[11px] font-semibold text-ink-700 border border-ink-200">
            <Clock className="h-3 w-3 text-brand-600" />
            {retryAttempt ? "Ôn lại trong phiên" : feedback.nextReviewLabel}
          </span>
        </div>
      </div>

      {/* Target word + Phonetics + Audio Reveal */}
      {feedback.targetWord && (
        <div className="flex flex-wrap items-center gap-2 rounded-xl bg-white/90 px-3 py-2 border border-ink-100">
          <span className="text-sm font-extrabold text-ink-900">
            {feedback.targetWord}
          </span>
          {(feedback.phoneticUk || feedback.audioUkUrl) && (
            <button
              type="button"
              onClick={() =>
                playPronunciationWithFallback(
                  feedback.audioUkUrl,
                  feedback.targetWord,
                  "UK",
                  BACKEND_URL
                )
              }
              className="inline-flex items-center gap-1 rounded-lg bg-ink-50 px-2 py-1 text-[11px] font-medium text-ink-700 hover:bg-brand-50 hover:text-brand-700"
            >
              <Volume2 className="h-3.5 w-3.5" /> UK{" "}
              {feedback.phoneticUk || ""}
            </button>
          )}
          {(feedback.phoneticUs || feedback.audioUsUrl) && (
            <button
              type="button"
              onClick={() =>
                playPronunciationWithFallback(
                  feedback.audioUsUrl,
                  feedback.targetWord,
                  "US",
                  BACKEND_URL
                )
              }
              className="inline-flex items-center gap-1 rounded-lg bg-ink-50 px-2 py-1 text-[11px] font-medium text-ink-700 hover:bg-brand-50 hover:text-brand-700"
            >
              <Volume2 className="h-3.5 w-3.5" /> US{" "}
              {feedback.phoneticUs || ""}
            </button>
          )}
        </div>
      )}

      {feedback.completedSentence && (
        <div className="flex items-start justify-between gap-2 rounded-xl bg-white/80 px-3 py-2 border border-ink-100">
          <p className="italic text-ink-800">
            &ldquo;{feedback.completedSentence}&rdquo;
          </p>
          <button
            type="button"
            onClick={() =>
              playPronunciationWithFallback(
                undefined,
                feedback.completedSentence || "",
                "US",
                BACKEND_URL
              )
            }
            className="shrink-0 rounded-lg p-1 text-ink-500 hover:bg-brand-50 hover:text-brand-700"
            title="Nghe cả câu"
          >
            <Volume2 className="h-3.5 w-3.5" />
          </button>
        </div>
      )}

      {feedback.explanationVn && (
        <p className="text-ink-800">
          <strong>Giải thích (VN):</strong> {feedback.explanationVn}
        </p>
      )}
      {feedback.explanationEn && (
        <p className="text-ink-600">
          <strong>Explanation (EN):</strong> {feedback.explanationEn}
        </p>
      )}
      {feedback.usageContextVn && (
        <div className="flex items-start gap-1.5 rounded-lg border border-honey-100 bg-honey-50/80 px-2.5 py-1.5 text-ink-800">
          <Lightbulb className="mt-0.5 h-3.5 w-3.5 shrink-0 text-honey-600" />
          <span>
            <strong className="text-honey-600">Ngữ cảnh: </strong>
            {feedback.usageContextVn}
          </span>
        </div>
      )}
      {feedback.userNote && (
        <p className="rounded-lg bg-white/80 px-2.5 py-1.5 text-ink-700 border border-ink-100">
          <strong>Ghi chú cá nhân:</strong> {feedback.userNote}
        </p>
      )}

      <div className="pt-1 text-right">
        <button
          type="button"
          onClick={onNext}
          className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2 text-xs font-bold text-white hover:bg-brand-700"
        >
          {isLastCard ? "Tiếp tục / Hoàn thành" : "Câu tiếp theo (Enter)"}
          <ArrowRight className="h-3.5 w-3.5" />
        </button>
      </div>
    </div>
  );
}
