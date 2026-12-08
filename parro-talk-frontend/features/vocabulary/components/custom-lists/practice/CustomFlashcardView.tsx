"use client";

import { useEffect, useState } from "react";
import { Lightbulb, RotateCw, Volume2 } from "lucide-react";
import { BACKEND_URL } from "@/lib/axios";
import type {
  CustomListPracticeCardResponse,
  Sm2Rating,
} from "../../../types/customList";
import {
  formatMasteryLabel,
  playPronunciationWithFallback,
} from "../customListUtils";

export function CustomFlashcardView({
  card,
  submitting,
  onRate,
}: {
  card: CustomListPracticeCardResponse;
  submitting: boolean;
  onRate: (rating: Sm2Rating) => void;
}) {
  const [flipped, setFlipped] = useState(false);

  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      if (submitting || e.ctrlKey || e.metaKey || e.altKey) return;
      const target = e.target as HTMLElement | null;
      const tag = target?.tagName;
      const isEditable =
        Boolean(target?.isContentEditable) ||
        tag === "INPUT" ||
        tag === "TEXTAREA" ||
        tag === "SELECT";
      if (e.code === "Space") {
        if (isEditable || Boolean(target?.closest("button, a"))) return;
        e.preventDefault();
        setFlipped((f) => !f);
        return;
      }
      if (isEditable || !flipped) return;
      if (e.key === "1") onRate("AGAIN");
      if (e.key === "2") onRate("HARD");
      if (e.key === "3") onRate("GOOD");
      if (e.key === "4") onRate("EASY");
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [flipped, submitting, onRate]);

  const back = card.flashcardBack;
  const intervals = back?.projectedIntervals ?? {};
  const mastery = formatMasteryLabel(card.masteryLevel);
  const word = back?.targetWord || card.promptText;

  return (
    <div className="space-y-4">
      <div className="rounded-2xl border border-ink-200 bg-white p-6 shadow-card">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <span className="rounded-full bg-brand-100 px-3 py-0.5 text-xs font-bold text-brand-700">
              Flashcard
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
          </div>
          <span
            className={`rounded-full border px-2.5 py-0.5 text-[11px] font-semibold ${mastery.badgeClass}`}
          >
            {mastery.label}
          </span>
        </div>

        {/* Card Surface */}
        <div
          role="button"
          tabIndex={0}
          onClick={() => setFlipped((f) => !f)}
          onKeyDown={(e) => {
            if (e.key === "Enter") setFlipped((f) => !f);
          }}
          className="mt-5 cursor-pointer rounded-2xl border border-ink-100 bg-ink-50/40 p-6 transition hover:border-brand-300"
        >
          <div className="text-center">
            <h2 className="text-3xl font-extrabold text-ink-900">{word}</h2>

            <div className="mt-3 flex flex-wrap items-center justify-center gap-3">
              {(card.phoneticUk || card.audioUkUrl) && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    playPronunciationWithFallback(
                      card.audioUkUrl,
                      word,
                      "UK",
                      BACKEND_URL
                    );
                  }}
                  className="inline-flex items-center gap-1 rounded-xl border border-ink-200 bg-white px-3 py-1 text-xs font-semibold text-ink-700 hover:border-brand-400 hover:text-brand-700"
                >
                  <Volume2 className="h-3.5 w-3.5" /> UK {card.phoneticUk || ""}
                </button>
              )}
              {(card.phoneticUs || card.audioUsUrl) && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    playPronunciationWithFallback(
                      card.audioUsUrl,
                      word,
                      "US",
                      BACKEND_URL
                    );
                  }}
                  className="inline-flex items-center gap-1 rounded-xl border border-ink-200 bg-white px-3 py-1 text-xs font-semibold text-ink-700 hover:border-brand-400 hover:text-brand-700"
                >
                  <Volume2 className="h-3.5 w-3.5" /> US {card.phoneticUs || ""}
                </button>
              )}
            </div>

            {!flipped && (
              <div className="mt-6 inline-flex items-center gap-1.5 rounded-xl bg-white px-4 py-2 text-xs font-semibold text-ink-500 shadow-xs border border-ink-200">
                <RotateCw className="h-3.5 w-3.5" /> Bấm thẻ hoặc nhấn Space để
                lật xem nghĩa
              </div>
            )}
          </div>

          {flipped && back && (
            <div
              onClick={(e) => e.stopPropagation()}
              className="mt-6 space-y-3 border-t border-ink-200 pt-5 text-left text-xs"
            >
              {back.definitionEn && (
                <p className="text-sm font-bold text-ink-900">
                  {back.definitionEn}
                </p>
              )}
              {back.definitionVn && (
                <p className="text-sm font-semibold text-brand-700">
                  → {back.definitionVn}
                </p>
              )}

              {back.usageContextVn && (
                <div className="flex items-start gap-1.5 rounded-xl border border-honey-100 bg-honey-50/80 px-3 py-2 text-ink-800">
                  <Lightbulb className="mt-0.5 h-3.5 w-3.5 shrink-0 text-honey-600" />
                  <span>
                    <strong className="text-honey-600">
                      Hoàn cảnh sử dụng:{" "}
                    </strong>
                    {back.usageContextVn}
                  </span>
                </div>
              )}

              {(back.exampleEn ||
                (back.extraExamples && back.extraExamples.length > 0)) && (
                <div className="space-y-1.5 border-l-2 border-brand-300 pl-3">
                  {back.exampleEn && (
                    <div>
                      <p className="italic text-ink-800">
                        &ldquo;{back.exampleEn}&rdquo;
                      </p>
                      {back.exampleVn && (
                        <p className="text-ink-500">{back.exampleVn}</p>
                      )}
                    </div>
                  )}
                  {back.extraExamples?.map((ex, i) => (
                    <div key={i}>
                      <p className="italic text-ink-800">
                        &ldquo;{ex.en}&rdquo;
                      </p>
                      {ex.vn && <p className="text-ink-500">{ex.vn}</p>}
                    </div>
                  ))}
                </div>
              )}

              {back.collocations && back.collocations.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="font-bold text-ink-500">Collocations:</span>
                  {back.collocations.slice(0, 5).map((col, idx) => (
                    <span
                      key={idx}
                      className="rounded-md border border-ocean-100 bg-ocean-50 px-2 py-0.5 text-[11px] font-medium text-ocean-700"
                    >
                      {col.phrase || col.collocationWord}
                      {col.meaningVn ? ` (${col.meaningVn})` : ""}
                    </span>
                  ))}
                </div>
              )}

              {((back.synonyms && back.synonyms.length > 0) ||
                (back.antonyms && back.antonyms.length > 0) ||
                (back.relatedWords && back.relatedWords.length > 0)) && (
                <div className="flex flex-wrap gap-1.5">
                  {back.synonyms?.slice(0, 4).map((s, idx) => (
                    <span
                      key={`syn-${idx}`}
                      className="rounded-md bg-emerald-50 px-2 py-0.5 text-[11px] text-emerald-700"
                    >
                      ≈ {s.word}
                      {s.meaningVn ? ` (${s.meaningVn})` : ""}
                    </span>
                  ))}
                  {back.antonyms?.slice(0, 3).map((a, idx) => (
                    <span
                      key={`ant-${idx}`}
                      className="rounded-md bg-coral-50 px-2 py-0.5 text-[11px] text-coral-700"
                    >
                      ≠ {a.word}
                      {a.meaningVn ? ` (${a.meaningVn})` : ""}
                    </span>
                  ))}
                  {back.relatedWords?.slice(0, 3).map((r, idx) => (
                    <span
                      key={`rel-${idx}`}
                      className="rounded-md bg-ink-100 px-2 py-0.5 text-[11px] text-ink-700"
                    >
                      • {r.word}
                      {r.meaningVn ? ` (${r.meaningVn})` : ""}
                    </span>
                  ))}
                </div>
              )}

              {back.userNote && (
                <p className="rounded-xl bg-white px-3 py-2 text-ink-700 border border-ink-100">
                  <strong>Ghi chú của bạn:</strong> {back.userNote}
                </p>
              )}
            </div>
          )}
        </div>

        {/* SM-2 Rating Buttons */}
        {flipped && (
          <div className="mt-5 grid grid-cols-2 gap-2.5 sm:grid-cols-4">
            <button
              type="button"
              disabled={submitting}
              onClick={() => onRate("AGAIN")}
              className="flex flex-col items-center rounded-xl border border-rose-200 bg-rose-50 px-3 py-2.5 text-xs font-bold text-rose-700 hover:bg-rose-100 disabled:opacity-50"
            >
              <span>1. Quên (Again)</span>
              <span className="mt-0.5 text-[10px] font-medium text-rose-600">
                {intervals.AGAIN || "4 giờ"}
              </span>
            </button>
            <button
              type="button"
              disabled={submitting}
              onClick={() => onRate("HARD")}
              className="flex flex-col items-center rounded-xl border border-amber-200 bg-amber-50 px-3 py-2.5 text-xs font-bold text-amber-800 hover:bg-amber-100 disabled:opacity-50"
            >
              <span>2. Khó (Hard)</span>
              <span className="mt-0.5 text-[10px] font-medium text-amber-700">
                {intervals.HARD || "1 ngày"}
              </span>
            </button>
            <button
              type="button"
              disabled={submitting}
              onClick={() => onRate("GOOD")}
              className="flex flex-col items-center rounded-xl border border-brand-200 bg-brand-50 px-3 py-2.5 text-xs font-bold text-brand-800 hover:bg-brand-100 disabled:opacity-50"
            >
              <span>3. Nhớ (Good)</span>
              <span className="mt-0.5 text-[10px] font-medium text-brand-700">
                {intervals.GOOD || "1 ngày"}
              </span>
            </button>
            <button
              type="button"
              disabled={submitting}
              onClick={() => onRate("EASY")}
              className="flex flex-col items-center rounded-xl border border-emerald-200 bg-emerald-50 px-3 py-2.5 text-xs font-bold text-emerald-800 hover:bg-emerald-100 disabled:opacity-50"
            >
              <span>4. Dễ (Easy)</span>
              <span className="mt-0.5 text-[10px] font-medium text-emerald-700">
                {intervals.EASY || "4 ngày"}
              </span>
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
