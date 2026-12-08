"use client";

import { useEffect, useState } from "react";
import { CheckCircle2, Sparkles, Volume2, XCircle } from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type {
  CustomListPracticeCardResponse,
  SubmitCustomListAnswerResponse,
} from "../../../types/customList";
import {
  formatGenerationSourceBadge,
  formatMasteryLabel,
  formatQuestionCategoryLabel,
  playPronunciationWithFallback,
} from "../customListUtils";
import { PracticeAnswerFeedback } from "./PracticeAnswerFeedback";

export function CustomMcqView({
  card,
  submitting,
  feedback,
  isLastCard,
  retryAttempt,
  onSubmitAnswer,
  onNext,
}: {
  card: CustomListPracticeCardResponse;
  submitting: boolean;
  feedback: SubmitCustomListAnswerResponse | null;
  isLastCard: boolean;
  retryAttempt?: boolean;
  onSubmitAnswer: (selectedOption: string) => void;
  onNext: () => void;
}) {
  const [selectedOption, setSelectedOption] = useState<string | null>(null);

  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      if (feedback || submitting || e.ctrlKey || e.metaKey || e.altKey) return;
      const target = e.target as HTMLElement | null;
      const tag = target?.tagName;
      const isEditable =
        Boolean(target?.isContentEditable) ||
        tag === "INPUT" ||
        tag === "TEXTAREA" ||
        tag === "SELECT";
      if (isEditable) return;
      const num = Number(e.key);
      if (num >= 1 && num <= 4 && card.options[num - 1]) {
        e.preventDefault();
        const chosen = card.options[num - 1];
        setSelectedOption(chosen);
        onSubmitAnswer(chosen);
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [card.options, feedback, submitting, onSubmitAnswer]);

  const mastery = formatMasteryLabel(card.masteryLevel);
  const isWordToDef = card.deterministicSubtype === "WORD_TO_DEF";

  return (
    <div className="rounded-2xl border border-ink-200 bg-white p-6 shadow-card">
      {/* Badges — NEVER display targetWord upfront! */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="rounded-full bg-brand-100 px-3 py-0.5 text-xs font-bold text-brand-700">
            {formatQuestionCategoryLabel(card.questionCategory ?? undefined)}
          </span>
          {card.difficulty && (
            <span className="rounded-md bg-ink-100 px-2 py-0.5 text-xs font-bold text-ink-700">
              {card.difficulty}
            </span>
          )}
          {card.partOfSpeech && (
            <span className="text-xs italic font-semibold text-ink-500">
              {card.partOfSpeech}
            </span>
          )}
          <span
            className={`rounded-full border px-2 py-0.5 text-[11px] font-semibold ${mastery.badgeClass}`}
          >
            {mastery.label}
          </span>
        </div>

        <span className="inline-flex items-center gap-1 rounded-full border border-ocean-200 bg-ocean-50 px-2.5 py-0.5 text-[11px] font-semibold text-ocean-700">
          <Sparkles className="h-3 w-3" />
          {formatGenerationSourceBadge(card.generationSource ?? undefined)}
        </span>
      </div>

      {/* For WORD_TO_DEF deterministic cards, pronunciation audio can help */}
      {isWordToDef && (card.audioUkUrl || card.audioUsUrl) && (
        <div className="mt-3 flex flex-wrap items-center gap-2">
          {card.audioUkUrl && (
            <button
              type="button"
              onClick={() =>
                playPronunciationWithFallback(
                  card.audioUkUrl,
                  "",
                  "UK",
                  BACKEND_URL
                )
              }
              className="inline-flex items-center gap-1 rounded-lg bg-ink-50 px-2.5 py-1 text-xs text-ink-700 hover:bg-brand-50 hover:text-brand-700"
            >
              <Volume2 className="h-3.5 w-3.5" /> UK {card.phoneticUk || ""}
            </button>
          )}
          {card.audioUsUrl && (
            <button
              type="button"
              onClick={() =>
                playPronunciationWithFallback(
                  card.audioUsUrl,
                  "",
                  "US",
                  BACKEND_URL
                )
              }
              className="inline-flex items-center gap-1 rounded-lg bg-ink-50 px-2.5 py-1 text-xs text-ink-700 hover:bg-brand-50 hover:text-brand-700"
            >
              <Volume2 className="h-3.5 w-3.5" /> US {card.phoneticUs || ""}
            </button>
          )}
        </div>
      )}

      <h2 className="mt-4 text-lg font-bold leading-relaxed text-ink-900">
        {card.promptText}
      </h2>

      <div className="mt-5 grid grid-cols-1 gap-3 sm:grid-cols-2">
        {card.options.map((opt, idx) => {
          const isSelected = selectedOption === opt;
          const isCanonicalCorrect =
            feedback &&
            opt.trim().toLowerCase() ===
              feedback.correctAnswer.trim().toLowerCase();

          let style =
            "border-ink-200 bg-white text-ink-800 hover:border-brand-400 hover:bg-brand-50/30";
          if (feedback) {
            if (isCanonicalCorrect) {
              style =
                "border-emerald-500 bg-emerald-50 text-emerald-900 font-bold";
            } else if (isSelected && !feedback.isCorrect) {
              style = "border-rose-400 bg-rose-50 text-rose-800";
            } else {
              style = "border-ink-100 bg-ink-50/40 text-ink-400";
            }
          } else if (isSelected) {
            style = "border-brand-500 bg-brand-50 text-brand-900";
          }

          return (
            <button
              key={`${opt}-${idx}`}
              type="button"
              disabled={Boolean(feedback) || submitting}
              onClick={() => {
                setSelectedOption(opt);
                onSubmitAnswer(opt);
              }}
              className={`flex items-center justify-between gap-2 rounded-xl border p-4 text-left text-sm transition-all ${style}`}
            >
              <span className="flex items-start gap-2.5">
                <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-md bg-ink-100 text-[11px] font-bold text-ink-600">
                  {idx + 1}
                </span>
                <span>{opt}</span>
              </span>
              {feedback && isCanonicalCorrect && (
                <CheckCircle2 className="h-4.5 w-4.5 shrink-0 text-emerald-600" />
              )}
              {feedback && isSelected && !isCanonicalCorrect && (
                <XCircle className="h-4.5 w-4.5 shrink-0 text-rose-600" />
              )}
            </button>
          );
        })}
      </div>

      {submitting && !feedback && (
        <p className="mt-4 text-xs font-medium text-ink-500">
          Đang chấm đáp án...
        </p>
      )}

      {feedback && (
        <PracticeAnswerFeedback
          feedback={feedback}
          isLastCard={isLastCard}
          retryAttempt={retryAttempt}
          onNext={onNext}
        />
      )}
    </div>
  );
}
