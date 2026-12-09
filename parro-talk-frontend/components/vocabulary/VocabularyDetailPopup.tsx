"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { ExternalLink, Volume2, X } from "lucide-react";
import { getVocabularyByWord } from "@/features/vocabulary/services/api";
import { playAudioOrTTS } from "@/lib/tts";

interface VocabularyDetailPopupProps {
  word: string;
  onClose: () => void;
}

interface VocabularyData {
  word: string;
  matchedFrom?: string | null;
  commonMeaningVn?: string;
  pronunciations?: { accent: string; ipa: string; audioUrl?: string }[];
  senses?: {
    partOfSpeech?: string;
    cefrLevel?: string;
    definitionEn: string;
    definitionVn?: string;
    exampleEn?: string;
    exampleVn?: string;
  }[];
  idioms?: { phrase: string; definitionEn: string }[];
}

export default function VocabularyDetailPopup({ word, onClose }: VocabularyDetailPopupProps) {
  const [data, setData] = useState<VocabularyData | null>(null);
  const [loadedWord, setLoadedWord] = useState<string | null>(null);
  const loading = Boolean(word) && loadedWord !== word;

  useEffect(() => {
    if (!word) return;
    let active = true;
    getVocabularyByWord(word)
      .then(resData => {
        if (!active) return;
        if (resData.code === 1000) {
          setData(resData.result);
        } else {
          setData(null);
        }
      })
      .catch(() => {
        if (active) setData(null);
      })
      .finally(() => {
        if (active) setLoadedWord(word);
      });
    return () => {
      active = false;
    };
  }, [word]);

  if (!word) return null;

  const lookupHref = `/vocabulary/lookup?q=${encodeURIComponent(word.trim())}`;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4">
      <div className="bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 rounded-2xl shadow-xl border border-slate-200/80 dark:border-slate-700 w-full max-w-2xl max-h-[90vh] overflow-y-auto relative">
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng"
          className="absolute top-4 right-4 text-slate-400 hover:text-slate-600 dark:text-slate-400 dark:hover:text-slate-200 p-2 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
        >
          <X size={18} />
        </button>

        {loading ? (
          <div className="p-12 flex justify-center text-emerald-600 dark:text-emerald-400">
            <span className="animate-pulse font-semibold">Đang tải từ vựng...</span>
          </div>
        ) : !data ? (
          <div className="p-10 text-center space-y-4">
            <p className="text-slate-600 dark:text-slate-300 font-medium">
              Chưa tìm thấy thông tin cho &quot;{word}&quot; trong từ điển nhanh.
            </p>
            <Link
              href={lookupHref}
              onClick={onClose}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-bold transition-colors"
            >
              <span>Tra cứu AI chi tiết</span>
              <ExternalLink size={14} />
            </Link>
          </div>
        ) : (
          <div className="p-6 sm:p-8">
            <div className="mb-6 pr-8">
              <div className="flex flex-wrap items-center justify-between gap-2 mb-2">
                <h2 className="text-2xl sm:text-3xl font-bold text-slate-900 dark:text-slate-100">
                  {data.word}
                </h2>
                <Link
                  href={lookupHref}
                  onClick={onClose}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-emerald-200 dark:border-emerald-800 bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 text-xs font-bold hover:bg-emerald-100 dark:hover:bg-emerald-900/60 transition-colors"
                >
                  <span>Tra cứu AI chi tiết</span>
                  <ExternalLink size={13} />
                </Link>
              </div>
              {data.matchedFrom && data.matchedFrom.toLowerCase() !== data.word.toLowerCase() && (
                <p className="text-xs text-slate-500 dark:text-slate-400 mb-2">
                  Đang hiển thị từ gốc của &quot;{data.matchedFrom}&quot;
                </p>
              )}
              {data.commonMeaningVn && (
                <p className="text-lg text-emerald-700 dark:text-emerald-300 font-medium">
                  {data.commonMeaningVn}
                </p>
              )}

              {(data.pronunciations?.length ?? 0) > 0 && (
                <div className="flex flex-wrap gap-2.5 mt-3">
                  {data.pronunciations?.map((p, i) => (
                    <div
                      key={i}
                      className="flex items-center gap-2 text-sm text-slate-600 dark:text-slate-300 bg-slate-50 dark:bg-slate-800 px-3 py-1 rounded-full border border-slate-200 dark:border-slate-700"
                    >
                      <span className="font-semibold text-emerald-700 dark:text-emerald-400">{p.accent}</span>
                      <span>{p.ipa}</span>
                      <button
                        type="button"
                        aria-label={`Phát âm ${p.accent}`}
                        className="text-emerald-600 dark:text-emerald-400 hover:text-emerald-700 dark:hover:text-emerald-300 cursor-pointer"
                        onClick={() =>
                          playAudioOrTTS(
                            data.word,
                            p.audioUrl,
                            p.accent?.toUpperCase().includes("UK") ? "en-GB" : "en-US"
                          )
                        }
                      >
                        <Volume2 size={14} />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {(data.senses?.length ?? 0) > 0 && (
              <div className="space-y-4">
                <h3 className="font-bold text-slate-800 dark:text-slate-200 text-lg border-b border-slate-200 dark:border-slate-800 pb-2">
                  Định nghĩa
                </h3>
                {data.senses?.map((sense, i) => (
                  <div
                    key={i}
                    className="bg-emerald-50/50 dark:bg-emerald-950/30 p-4 rounded-xl border border-emerald-100 dark:border-emerald-900/60"
                  >
                    <div className="flex items-center gap-2 mb-2">
                      {sense.partOfSpeech && (
                        <span className="px-2 py-0.5 bg-emerald-100 dark:bg-emerald-900/60 text-emerald-800 dark:text-emerald-200 text-xs font-bold rounded uppercase">
                          {sense.partOfSpeech}
                        </span>
                      )}
                      {sense.cefrLevel && (
                        <span className="px-2 py-0.5 bg-amber-100 dark:bg-amber-900/60 text-amber-800 dark:text-amber-200 text-xs font-bold rounded uppercase">
                          {sense.cefrLevel}
                        </span>
                      )}
                    </div>

                    <p className="text-slate-800 dark:text-slate-100 font-medium">{sense.definitionEn}</p>
                    {sense.definitionVn && (
                      <p className="text-slate-600 dark:text-slate-300 mt-1">{sense.definitionVn}</p>
                    )}

                    {sense.exampleEn && (
                      <div className="mt-3 pl-3 border-l-2 border-emerald-300 dark:border-emerald-700 italic text-slate-600 dark:text-slate-300 text-sm">
                        <p>&quot;{sense.exampleEn}&quot;</p>
                        {sense.exampleVn && (
                          <p className="text-slate-500 dark:text-slate-400 mt-0.5">{sense.exampleVn}</p>
                        )}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}

            {(data.idioms?.length ?? 0) > 0 && (
              <div className="mt-6">
                <h3 className="font-bold text-slate-800 dark:text-slate-200 text-lg border-b border-slate-200 dark:border-slate-800 pb-2 mb-3">
                  Thành ngữ (Idioms)
                </h3>
                <ul className="space-y-2">
                  {data.idioms?.map((idm, i) => (
                    <li key={i} className="text-sm">
                      <span className="font-bold text-slate-800 dark:text-slate-100">{idm.phrase}: </span>
                      <span className="text-slate-600 dark:text-slate-300">{idm.definitionEn}</span>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
