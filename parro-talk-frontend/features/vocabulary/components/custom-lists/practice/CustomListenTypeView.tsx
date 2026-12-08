"use client";

import { useEffect, useRef, useState } from "react";
import { Headphones, Lightbulb, Send, Volume2 } from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type {
  CustomListPracticeCardResponse,
  SubmitCustomListAnswerResponse,
} from "../../../types/customList";
import {
  formatMasteryLabel,
  resolveAudioUrlWithBackend,
} from "../customListUtils";
import { PracticeAnswerFeedback } from "./PracticeAnswerFeedback";

export function CustomListenTypeView({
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
  const [audioError, setAudioError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);

  const playAccent = (accent: "UK" | "US", allowFallback = true) => {
    const raw = accent === "UK" ? card.audioUkUrl : card.audioUsUrl;
    const altAccent: "UK" | "US" = accent === "UK" ? "US" : "UK";
    const altRaw = altAccent === "UK" ? card.audioUkUrl : card.audioUsUrl;
    const url = resolveAudioUrlWithBackend(raw, BACKEND_URL);
    if (!url) {
      if (allowFallback && altRaw) {
        playAccent(altAccent, false);
        return;
      }
      setAudioError("Không thể phát âm thanh lúc này. Hãy thử bấm nghe lại hoặc dùng gợi ý.");
      return;
    }

    setAudioError(null);
    let handledFailure = false;
    const handleFailure = () => {
      if (handledFailure) return;
      handledFailure = true;
      if (allowFallback && altRaw) {
        playAccent(altAccent, false);
        return;
      }
      setAudioError("Không thể phát âm thanh lúc này. Hãy thử bấm nghe lại hoặc dùng gợi ý.");
    };

    try {
      const audio = new Audio(url);
      audio.onerror = handleFailure;
      const p = audio.play();
      if (p && typeof p.catch === "function") {
        p.catch(handleFailure);
      }
    } catch {
      handleFailure();
    }
  };

  useEffect(() => {
    const focusTimer = setTimeout(() => inputRef.current?.focus(), 20);
    let audioTimer: ReturnType<typeof setTimeout> | undefined;
    if (card.audioUsUrl || card.audioUkUrl) {
      const preferred = card.audioUsUrl ? "US" : "UK";
      audioTimer = setTimeout(() => playAccent(preferred), 120);
    }
    return () => {
      clearTimeout(focusTimer);
      if (audioTimer) clearTimeout(audioTimer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
          <span className="inline-flex items-center gap-1 rounded-full bg-ocean-100 px-3 py-0.5 text-xs font-bold text-ocean-700">
            <Headphones className="h-3.5 w-3.5" /> Nghe &amp; Gõ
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

      <p className="mt-4 text-sm font-semibold text-ink-700">
        {card.promptText}
      </p>

      <div className="mt-4 flex flex-wrap items-center gap-3">
        {card.audioUsUrl && (
          <button
            type="button"
            onClick={() => playAccent("US")}
            className="inline-flex items-center gap-2 rounded-xl border border-brand-200 bg-brand-50 px-4 py-2.5 text-xs font-bold text-brand-700 hover:bg-brand-100"
          >
            <Volume2 className="h-4 w-4" /> Nghe giọng US
          </button>
        )}
        {card.audioUkUrl && (
          <button
            type="button"
            onClick={() => playAccent("UK")}
            className="inline-flex items-center gap-2 rounded-xl border border-ocean-200 bg-ocean-50 px-4 py-2.5 text-xs font-bold text-ocean-700 hover:bg-ocean-100"
          >
            <Volume2 className="h-4 w-4" /> Nghe giọng UK
          </button>
        )}
      </div>
      {audioError && (
        <p className="mt-2 text-xs font-medium text-rose-600">{audioError}</p>
      )}

      {hintLevel >= 1 && card.maskedWordHint && (
        <div className="mt-3 rounded-xl border border-honey-200 bg-honey-50/70 px-3 py-2 text-xs text-ink-800">
          <strong>Gợi ý chữ cái:</strong>{" "}
          <code className="font-mono font-bold tracking-wider">
            {card.maskedWordHint}
          </code>
        </div>
      )}
      {hintLevel >= 2 && card.promptMeaningVn && (
        <div className="mt-2 rounded-xl border border-ink-200 bg-ink-50 px-3 py-2 text-xs text-ink-700">
          <strong>Nghĩa tiếng Việt:</strong> {card.promptMeaningVn}
        </div>
      )}
      {hintLevel >= 3 && card.exampleHintEn && (
        <div className="mt-2 rounded-xl border border-ink-200 bg-ink-50 px-3 py-2 text-xs italic text-ink-700">
          <strong>Câu ví dụ:</strong> &ldquo;{card.exampleHintEn}&rdquo;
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
              placeholder="Gõ lại từ hoặc cụm từ bạn vừa nghe..."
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
            disabled={hintLevel >= 3}
            onClick={() => setHintLevel((h) => Math.min(3, h + 1))}
            className="inline-flex items-center gap-1.5 rounded-lg border border-honey-200 bg-honey-50 px-3 py-1.5 text-xs font-semibold text-honey-700 hover:bg-honey-100 disabled:opacity-40"
          >
            <Lightbulb className="h-3.5 w-3.5" />
            {hintLevel === 0
              ? "Gợi ý 1: Chữ cái"
              : hintLevel === 1
                ? "Gợi ý 2: Nghĩa tiếng Việt"
                : hintLevel === 2
                  ? "Gợi ý 3: Ví dụ khuyết"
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
