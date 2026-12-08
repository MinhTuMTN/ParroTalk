"use client";

import { useEffect, useRef, useState } from "react";
import { Lightbulb, Send } from "lucide-react";
import type {
  CustomListPracticeCardResponse,
  SubmitCustomListAnswerResponse,
} from "../../../types/customList";
import { formatMasteryLabel } from "../customListUtils";
import { PracticeAnswerFeedback } from "./PracticeAnswerFeedback";

export function CustomTypeWordView({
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
  onSubmitAnswer: (userAnswer: string, usedHint: boolean) => void;
  onNext: () => void;
}) {
  const [answer, setAnswer] = useState("");
  const [hintLevel, setHintLevel] = useState(0);
  const inputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => inputRef.current?.focus(), 20);
    return () => clearTimeout(timer);
  }, [card.cardId]);

  const mastery = formatMasteryLabel(card.masteryLevel);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (feedback || submitting || !answer.trim()) return;
    onSubmitAnswer(answer.trim(), hintLevel > 0);
  };

  return (
    <div className="rounded-2xl border border-ink-200 bg-white p-6 shadow-card">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="rounded-full bg-plum-100 px-3 py-0.5 text-xs font-bold text-plum-600">
            Gõ từ (Active Recall)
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

        <span className="rounded-full bg-ink-100 px-2.5 py-0.5 text-[11px] font-semibold text-ink-600">
          Từ điển hệ thống (0-AI)
        </span>
      </div>

      <div className="mt-4 space-y-1.5">
        <p className="text-xs font-semibold uppercase tracking-wide text-ink-400">
          Gõ từ tiếng Anh tương ứng với nghĩa sau:
        </p>
        <h2 className="text-lg font-bold leading-relaxed text-ink-900">
          {card.promptText}
        </h2>
        {card.promptMeaningVn && card.promptMeaningVn !== card.promptText && (
          <p className="text-sm font-semibold text-brand-700">
            → {card.promptMeaningVn}
          </p>
        )}
      </div>

      {hintLevel >= 1 && card.maskedWordHint && (
        <div className="mt-3 rounded-xl border border-honey-200 bg-honey-50/70 px-3 py-2 text-xs text-ink-800">
          <strong>Gợi ý chữ cái:</strong>{" "}
          <code className="font-mono font-bold tracking-wider">
            {card.maskedWordHint}
          </code>
        </div>
      )}
      {hintLevel >= 2 && card.exampleHintEn && (
        <div className="mt-2 rounded-xl border border-ink-200 bg-ink-50 px-3 py-2 text-xs italic text-ink-700">
          <strong>Ví dụ ngữ cảnh:</strong> &ldquo;{card.exampleHintEn}&rdquo;
        </div>
      )}

      {!feedback && (
        <form onSubmit={handleSubmit} className="mt-5 space-y-3">
          <div className="flex flex-col gap-2 sm:flex-row">
            <input
              ref={inputRef}
              type="text"
              value={answer}
              onChange={(e) => setAnswer(e.target.value)}
              disabled={submitting}
              placeholder="Gõ chính xác từ tiếng Anh..."
              className="flex-1 rounded-xl border border-ink-300 bg-white px-4 py-3 text-sm font-medium text-ink-900 outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-100"
            />
            <button
              type="submit"
              disabled={submitting || !answer.trim()}
              className="inline-flex items-center justify-center gap-1.5 rounded-xl bg-brand-600 px-5 py-3 text-xs font-bold text-white hover:bg-brand-700 disabled:opacity-50"
            >
              <Send className="h-3.5 w-3.5" />
              {submitting ? "Đang kiểm tra..." : "Kiểm tra"}
            </button>
          </div>

          <button
            type="button"
            disabled={hintLevel >= 2 || (!card.maskedWordHint && !card.exampleHintEn)}
            onClick={() => setHintLevel((h) => Math.min(2, h + 1))}
            className="inline-flex items-center gap-1.5 rounded-lg border border-honey-200 bg-honey-50 px-3 py-1.5 text-xs font-semibold text-honey-700 hover:bg-honey-100 disabled:opacity-40"
          >
            <Lightbulb className="h-3.5 w-3.5" />
            {hintLevel === 0
              ? "Gợi ý chữ cái đầu"
              : hintLevel === 1 && card.exampleHintEn
                ? "Xem câu ví dụ khuyết"
                : "Đã mở hết gợi ý"}
          </button>
        </form>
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
