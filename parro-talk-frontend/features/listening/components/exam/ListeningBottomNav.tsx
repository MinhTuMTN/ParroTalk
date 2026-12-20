"use client";

import React from "react";
import { ChevronLeft, ChevronRight, Flag } from "lucide-react";
import type {
  ListeningPartDto,
  ListeningQuestionGroupDto,
  ListeningQuestionResultDto,
} from "../../types/listening";

interface ListeningBottomNavProps {
  parts: ListeningPartDto[];
  groups: ListeningQuestionGroupDto[];
  activePartNumber: number;
  activeQuestion: number;
  userAnswers: Record<string, string>;
  reviewFlags: number[];
  isSubmitted: boolean;
  resultsByQuestion: Map<number, ListeningQuestionResultDto>;
  onSelectPart: (partNum: number) => void;
  onSelectQuestion: (qNum: number, partNum: number) => void;
  onToggleReviewFlag: (qNum: number) => void;
}

export function ListeningBottomNav({
  parts,
  groups,
  activePartNumber,
  activeQuestion,
  userAnswers,
  reviewFlags,
  isSubmitted,
  resultsByQuestion,
  onSelectPart,
  onSelectQuestion,
  onToggleReviewFlag,
}: ListeningBottomNavProps) {
  const orderedQuestions = groups
    .flatMap((g) =>
      g.questions.map((q) => ({
        questionNumber: q.questionNumber,
        partNumber: g.partNumber,
      }))
    )
    .sort((a, b) => a.questionNumber - b.questionNumber);

  const activeIdx = orderedQuestions.findIndex((q) => q.questionNumber === activeQuestion);
  const prevItem = activeIdx > 0 ? orderedQuestions[activeIdx - 1] : null;
  const nextItem =
    activeIdx >= 0 && activeIdx < orderedQuestions.length - 1
      ? orderedQuestions[activeIdx + 1]
      : null;

  const isFlagged = reviewFlags.includes(activeQuestion);

  return (
    <footer className="shrink-0 bg-slate-900 text-white border-t border-slate-700 px-3 sm:px-5 py-2 flex flex-wrap items-center justify-between gap-2 z-40">
      {/* Left: Review flag button */}
      <div className="flex items-center gap-2 shrink-0">
        {!isSubmitted && (
          <button
            type="button"
            onClick={() => onToggleReviewFlag(activeQuestion)}
            className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-xs font-bold border transition-colors ${
              isFlagged
                ? "bg-amber-500 border-amber-400 text-slate-950"
                : "bg-slate-800 border-slate-700 text-slate-300 hover:text-white"
            }`}
          >
            <Flag className="w-3.5 h-3.5" />
            Review Q{activeQuestion}
          </button>
        )}
      </div>

      {/* Center: Inspera-style Part tabs — active Part expands pills, inactive Part collapses to "X of Y" */}
      <div className="flex-1 flex items-center gap-2 overflow-x-auto py-0.5">
        {parts.map((part) => {
          const partQuestions = orderedQuestions.filter((q) => q.partNumber === part.partNumber);
          const attemptedCount = partQuestions.filter((q) =>
            Boolean((userAnswers[String(q.questionNumber)] ?? "").trim())
          ).length;
          const isActivePart = part.partNumber === activePartNumber;

          if (!isActivePart) {
            return (
              <button
                key={part.partNumber}
                type="button"
                onClick={() => onSelectPart(part.partNumber)}
                className="shrink-0 px-3 py-1.5 rounded-xl bg-slate-800 hover:bg-slate-700 border border-slate-700 text-xs font-bold text-slate-300 flex items-center gap-2 transition-colors"
              >
                <span className="text-white">Part {part.partNumber}</span>
                <span className="text-[11px] opacity-80">
                  {attemptedCount} of {partQuestions.length}
                </span>
              </button>
            );
          }

          return (
            <div
              key={part.partNumber}
              className="shrink-0 flex items-center gap-1.5 bg-slate-800/90 border border-slate-600 rounded-xl px-2.5 py-1"
            >
              <span className="text-xs font-extrabold text-white mr-1">
                Part {part.partNumber}
              </span>
              {partQuestions.map((item) => {
                const answered = Boolean((userAnswers[String(item.questionNumber)] ?? "").trim());
                const flagged = reviewFlags.includes(item.questionNumber);
                const isCurrent = item.questionNumber === activeQuestion;
                const res = resultsByQuestion.get(item.questionNumber);

                let topBarClass = "bg-slate-500";
                if (isSubmitted && res) {
                  topBarClass = res.correct ? "bg-emerald-400" : "bg-rose-400";
                } else if (flagged) {
                  topBarClass = "bg-amber-400";
                } else if (answered) {
                  topBarClass = "bg-emerald-400";
                }

                return (
                  <button
                    key={item.questionNumber}
                    type="button"
                    onClick={() => onSelectQuestion(item.questionNumber, item.partNumber)}
                    aria-label={`Jump to question ${item.questionNumber}`}
                    className={`relative min-w-[26px] h-7 px-1 rounded-md text-[11px] font-extrabold transition-all overflow-hidden ${
                      isCurrent
                        ? "bg-sky-600/30 ring-2 ring-sky-400 text-white"
                        : "bg-slate-900 hover:bg-slate-700 text-slate-200"
                    }`}
                  >
                    <span
                      className={`absolute top-0 left-0 right-0 h-[3px] ${topBarClass}`}
                    />
                    <span className="mt-0.5 inline-block">{item.questionNumber}</span>
                  </button>
                );
              })}
            </div>
          );
        })}
      </div>

      {/* Right: Prev / Next */}
      <div className="flex items-center gap-1.5 shrink-0">
        <button
          type="button"
          disabled={!prevItem}
          onClick={() =>
            prevItem && onSelectQuestion(prevItem.questionNumber, prevItem.partNumber)
          }
          aria-label="Câu trước"
          className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 border border-slate-700 disabled:opacity-35"
        >
          <ChevronLeft className="w-4 h-4" />
        </button>
        <button
          type="button"
          disabled={!nextItem}
          onClick={() =>
            nextItem && onSelectQuestion(nextItem.questionNumber, nextItem.partNumber)
          }
          aria-label="Câu tiếp theo"
          className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 border border-slate-700 disabled:opacity-35"
        >
          <ChevronRight className="w-4 h-4" />
        </button>
      </div>
    </footer>
  );
}
