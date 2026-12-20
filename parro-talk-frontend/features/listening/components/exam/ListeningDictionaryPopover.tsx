"use client";

import React, { useEffect, useState } from "react";
import { BookOpenCheck, Loader2, X } from "lucide-react";
import { listeningService } from "../../services/listeningService";
import type { ListeningContextualLookupResponseDto } from "../../types/listening";

export interface ListeningDictionaryTarget {
  selectionText: string;
  contextSentence?: string;
  partTitle?: string;
}

interface ListeningDictionaryPopoverProps {
  target: ListeningDictionaryTarget | null;
  onClose: () => void;
}

export function ListeningDictionaryPopover({
  target,
  onClose,
}: ListeningDictionaryPopoverProps) {
  const [loading, setLoading] = useState(false);
  const [data, setData] = useState<ListeningContextualLookupResponseDto | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!target) {
      setData(null);
      setError(null);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    setData(null);
    listeningService
      .contextualLookup(target)
      .then((res) => {
        if (!cancelled) setData(res);
      })
      .catch(() => {
        if (!cancelled) setError("Không thể tra từ điển lúc này.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [target]);

  if (!target) return null;

  return (
    <div
      role="dialog"
      aria-label="Từ điển ngữ cảnh"
      className="fixed bottom-16 right-4 z-50 w-80 sm:w-96 bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 rounded-2xl shadow-2xl border border-slate-200 dark:border-slate-700 p-4 space-y-2.5"
    >
      <div className="flex items-start justify-between gap-2">
        <div className="flex items-center gap-2 text-brand-700 dark:text-emerald-300 font-extrabold text-sm">
          <BookOpenCheck className="w-4 h-4 shrink-0" />
          <span>{target.selectionText}</span>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng từ điển"
          className="p-1 rounded-lg text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      {loading && (
        <div className="flex items-center gap-2 text-xs text-slate-500 py-2">
          <Loader2 className="w-4 h-4 animate-spin" /> Đang tra nghĩa theo ngữ cảnh...
        </div>
      )}

      {error && <p className="text-xs text-rose-600">{error}</p>}

      {data && (
        <div className="space-y-2 text-xs">
          {data.partOfSpeechOrType && (
            <span className="inline-block px-2 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 font-bold text-[10px] uppercase">
              {data.partOfSpeechOrType}
            </span>
          )}
          <p className="text-sm font-bold leading-snug">{data.contextualMeaningVn}</p>
          {data.grammarOrNuanceNoteVn && (
            <p className="text-slate-600 dark:text-slate-300 leading-relaxed">
              {data.grammarOrNuanceNoteVn}
            </p>
          )}
          {data.paraphraseIeltsEn && (
            <p className="text-emerald-700 dark:text-emerald-300 font-semibold">
              Paraphrase: {data.paraphraseIeltsEn}
            </p>
          )}
        </div>
      )}
    </div>
  );
}
