"use client";

import React from "react";
import { ChevronLeft, ChevronRight, Flag } from "lucide-react";
import type {
  ReadingPassageDto,
  ReadingQuestionGroupDto,
  ReadingQuestionResultDto,
} from "../../types/reading";

interface ExamBottomPaletteProps {
  passages: ReadingPassageDto[];
  groups: ReadingQuestionGroupDto[];
  activePassageNumber: number;
  activeQuestion: number;
  userAnswers: Record<string, string>;
  reviewFlags: number[];
  isSubmitted: boolean;
  resultsByQuestion: Map<number, ReadingQuestionResultDto>;
  onSelectPassage: (pNum: number) => void;
  onSelectQuestion: (qNum: number, passageNum: number) => void;
  onToggleReviewFlag: (qNum: number) => void;
}

export function ExamBottomPalette({
  passages,
  groups,
  activePassageNumber,
  activeQuestion,
  userAnswers,
  reviewFlags,
  isSubmitted,
  resultsByQuestion,
  onSelectPassage,
  onSelectQuestion,
  onToggleReviewFlag,
}: ExamBottomPaletteProps) {
  const orderedQuestions = groups
    .flatMap((g) =>
      g.questions.map((q) => ({
        questionNumber: q.questionNumber,
        passageNumber: g.passageNumber,
      }))
    )
    .sort((a, b) => a.questionNumber - b.questionNumber);

  const activeIdx = orderedQuestions.findIndex(
    (q) => q.questionNumber === activeQuestion
  );
  const prevItem = activeIdx > 0 ? orderedQuestions[activeIdx - 1] : null;
  const nextItem =
    activeIdx >= 0 && activeIdx < orderedQuestions.length - 1
      ? orderedQuestions[activeIdx + 1]
      : null;

  const isFlagged = reviewFlags.includes(activeQuestion);

  return (
    <footer className="shrink-0 bg-slate-900 text-white border-t border-slate-700 px-3 sm:px-5 py-2 flex flex-wrap items-center justify-between gap-2 z-40">
      {/* Left: Review Flag & Passage Switcher */}
      <div className="flex items-center gap-2">
        {!isSubmitted && (
          <button
            type="button"
            onClick={() => onToggleReviewFlag(activeQuestion)}
            className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-bold border transition-colors ${
              isFlagged
                ? "bg-amber-500 border-amber-400 text-slate-950"
                : "bg-slate-800 border-slate-700 text-slate-300 hover:text-white"
            }`}
          >
            <Flag className="w-3.5 h-3.5" />
            Review Q{activeQuestion}
          </button>
        )}

        {passages.length > 1 && (
          <div className="flex items-center gap-1 bg-slate-800 p-0.5 rounded-lg border border-slate-700">
            {passages.map((p) => (
              <button
                key={p.passageNumber}
                type="button"
                onClick={() => onSelectPassage(p.passageNumber)}
                className={`px-2.5 py-1 rounded-md text-xs font-extrabold transition-all ${
                  activePassageNumber === p.passageNumber
                    ? "bg-brand-600 text-white"
                    : "text-slate-300 hover:text-white"
                }`}
              >
                P{p.passageNumber}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* Center: Question Number Palette */}
      <div className="flex-1 flex items-center gap-1 overflow-x-auto py-0.5 max-w-full">
        {orderedQuestions.map((item) => {
          const answered = Boolean((userAnswers[String(item.questionNumber)] ?? "").trim());
          const flagged = reviewFlags.includes(item.questionNumber);
          const isCurrent = item.questionNumber === activeQuestion;
          const res = resultsByQuestion.get(item.questionNumber);

          let chipClass = "bg-slate-800 text-slate-300 border-slate-700 hover:border-slate-500";
          if (isSubmitted && res) {
            chipClass = res.correct
              ? "bg-emerald-600 text-white border-emerald-500"
              : "bg-rose-600 text-white border-rose-500";
          } else if (flagged) {
            chipClass = "bg-amber-500 text-slate-950 border-amber-400";
          } else if (answered) {
            chipClass = "bg-emerald-700 text-white border-emerald-500";
          }

          return (
            <button
              key={item.questionNumber}
              type="button"
              onClick={() => onSelectQuestion(item.questionNumber, item.passageNumber)}
              aria-label={`Jump to question ${item.questionNumber}`}
              className={`min-w-[28px] h-7 px-1.5 rounded-md border text-[11px] font-extrabold shrink-0 transition-all ${chipClass} ${
                isCurrent ? "ring-2 ring-white scale-105" : ""
              }`}
            >
              {item.questionNumber}
            </button>
          );
        })}
      </div>

      {/* Right: Prev / Next */}
      <div className="flex items-center gap-1.5 shrink-0">
        <button
          type="button"
          disabled={!prevItem}
          onClick={() =>
            prevItem && onSelectQuestion(prevItem.questionNumber, prevItem.passageNumber)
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
            nextItem && onSelectQuestion(nextItem.questionNumber, nextItem.passageNumber)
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
