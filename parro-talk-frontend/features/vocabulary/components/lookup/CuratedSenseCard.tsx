"use client";

import { Check, Lightbulb, Sparkles } from "lucide-react";
import type {
  LookupBilingualExample,
  LookupCollocationItem,
  LookupRelatedWordItem,
  LookupSenseItem,
} from "../../types/lookup";
import { CUSTOM_LIST_AI_QUESTIONS_ENABLED } from "../../constants/featureFlags";

function resolveCollocationText(item: LookupCollocationItem | string): {
  label: string;
  meaningVn?: string;
} {
  if (typeof item === "string") {
    return { label: item.trim() };
  }
  const rawLabel =
    item.phrase ??
    item.collocation ??
    item.collocationWord ??
    item.text ??
    "";
  const trimmedMeaning = (item.meaningVn ?? item.collocationVn)?.trim();
  return {
    label: rawLabel.trim(),
    meaningVn: trimmedMeaning ? trimmedMeaning : undefined,
  };
}

function resolveRelatedWordText(item: LookupRelatedWordItem | string): {
  label: string;
  meaningVn?: string;
} {
  if (typeof item === "string") {
    return { label: item.trim() };
  }
  const rawLabel =
    item.word ??
    item.synonymWord ??
    item.antonymWord ??
    item.text ??
    "";
  const trimmedMeaning = item.meaningVn?.trim();
  return {
    label: rawLabel.trim(),
    meaningVn: trimmedMeaning ? trimmedMeaning : undefined,
  };
}

function resolveExamples(sense: LookupSenseItem): LookupBilingualExample[] {
  const candidates: LookupBilingualExample[] = [];
  if (sense.exampleEn?.trim()) {
    candidates.push({
      en: sense.exampleEn.trim(),
      vn: sense.exampleVn?.trim() || undefined,
    });
  }
  for (const ex of sense.extraExamples ?? []) {
    if (ex?.en?.trim()) {
      candidates.push({ en: ex.en.trim(), vn: ex.vn?.trim() || undefined });
    }
  }
  for (const ex of sense.examples ?? []) {
    if (ex?.en?.trim()) {
      candidates.push({ en: ex.en.trim(), vn: ex.vn?.trim() || undefined });
    }
  }

  const seen = new Set<string>();
  const deduped: LookupBilingualExample[] = [];
  for (const ex of candidates) {
    const key = ex.en.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    deduped.push(ex);
  }
  return deduped;
}

interface CuratedSenseCardProps {
  sense: LookupSenseItem;
  checked: boolean;
  onToggle: (id: string) => void;
}

export function CuratedSenseCard({
  sense,
  checked,
  onToggle,
}: CuratedSenseCardProps) {
  const examples = resolveExamples(sense);
  const collocations = (sense.collocations ?? [])
    .map(resolveCollocationText)
    .filter((c) => Boolean(c.label));
  const synonyms = (sense.synonyms ?? [])
    .map(resolveRelatedWordText)
    .filter((s) => Boolean(s.label));
  const antonyms = (sense.antonyms ?? [])
    .map(resolveRelatedWordText)
    .filter((a) => Boolean(a.label));
  const relatedWords = (sense.relatedWords ?? [])
    .map(resolveRelatedWordText)
    .filter((r) => Boolean(r.label));

  return (
    <div
      role="checkbox"
      aria-checked={checked}
      tabIndex={0}
      onClick={() => onToggle(sense.id)}
      onKeyDown={(e) => {
        if (e.key === " " || e.key === "Enter") {
          e.preventDefault();
          onToggle(sense.id);
        }
      }}
      className={`cursor-pointer rounded-2xl border p-4 transition-all sm:p-5 ${
        checked
          ? "border-brand-500 bg-brand-50/35 shadow-card"
          : "border-ink-200/80 bg-white hover:border-ink-300"
      }`}
    >
      {/* Top Meta Row */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span
            className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-md border transition-colors ${
              checked
                ? "border-brand-600 bg-brand-600 text-white"
                : "border-ink-300 bg-white text-transparent"
            }`}
          >
            <Check className="h-3.5 w-3.5" />
          </span>

          {sense.partOfSpeech && (
            <span className="rounded-md bg-ink-100 px-2 py-0.5 text-xs font-semibold italic text-ink-700">
              {sense.partOfSpeech}
            </span>
          )}

          {sense.cefrLevel && (
            <span className="rounded-md bg-brand-100 px-2 py-0.5 text-xs font-bold text-brand-700">
              {sense.cefrLevel}
            </span>
          )}

          {sense.recommended && (
            <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2.5 py-0.5 text-[11px] font-bold text-emerald-800">
              <Sparkles className="h-3 w-3" /> Nên học
            </span>
          )}
        </div>

        {CUSTOM_LIST_AI_QUESTIONS_ENABLED &&
          typeof sense.questionCount === "number" &&
          sense.questionCount > 0 && (
            <span className="text-[11px] font-medium text-ink-400">
              {sense.questionCount} câu hỏi trong kho
            </span>
          )}
      </div>

      {/* Definitions */}
      <div className="mt-3 space-y-1">
        {sense.definitionVn && (
          <p className="text-sm font-bold text-brand-800 sm:text-base">
            {sense.definitionVn}
          </p>
        )}
        <p className="text-xs leading-relaxed text-ink-700 sm:text-sm">
          {sense.definitionEn}
        </p>
      </div>

      {/* Usage Context Callout */}
      {sense.usageContextVn && (
        <div className="mt-3 flex items-start gap-2 rounded-xl border border-honey-100 bg-honey-50/75 px-3.5 py-2.5 text-xs text-ink-800">
          <Lightbulb className="mt-0.5 h-4 w-4 shrink-0 text-honey-600" />
          <div>
            <span className="font-bold text-honey-600">
              Hoàn cảnh sử dụng:{" "}
            </span>
            <span className="leading-relaxed">{sense.usageContextVn}</span>
          </div>
        </div>
      )}

      {/* Bilingual Examples */}
      {examples.length > 0 && (
        <div className="mt-3 space-y-2 border-l-2 border-brand-200 pl-3">
          {examples.map((ex, idx) => (
            <div key={idx} className="text-xs">
              <p className="font-medium italic text-ink-800">
                &ldquo;{ex.en}&rdquo;
              </p>
              {ex.vn && (
                <p className="mt-0.5 text-ink-500">{ex.vn}</p>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Collocations, Synonyms, Antonyms, Related Words */}
      {(collocations.length > 0 ||
        synonyms.length > 0 ||
        antonyms.length > 0 ||
        relatedWords.length > 0) && (
        <div className="mt-3.5 space-y-2 border-t border-ink-100 pt-3 text-xs">
          {collocations.length > 0 && (
            <div className="flex flex-wrap items-baseline gap-1.5">
              <span className="mr-1 text-[11px] font-bold uppercase tracking-wide text-ink-500">
                Collocations:
              </span>
              {collocations.map((col, idx) => (
                <span
                  key={`${col.label}-${idx}`}
                  className="inline-flex items-center gap-1 rounded-lg border border-ocean-100 bg-ocean-50 px-2 py-0.5 text-[11px] font-medium text-ocean-700"
                >
                  <span className="font-semibold">{col.label}</span>
                  {col.meaningVn && (
                    <span className="text-ocean-600/80">
                      ({col.meaningVn})
                    </span>
                  )}
                </span>
              ))}
            </div>
          )}

          {synonyms.length > 0 && (
            <div className="flex flex-wrap items-baseline gap-1.5">
              <span className="mr-1 text-[11px] font-bold uppercase tracking-wide text-ink-500">
                Đồng nghĩa:
              </span>
              {synonyms.map((syn, idx) => (
                <span
                  key={`${syn.label}-${idx}`}
                  className="inline-flex items-center gap-1 rounded-lg bg-emerald-50 px-2 py-0.5 text-[11px] font-medium text-emerald-700"
                >
                  <span>≈ {syn.label}</span>
                  {syn.meaningVn && (
                    <span className="text-emerald-600/80">
                      ({syn.meaningVn})
                    </span>
                  )}
                </span>
              ))}
            </div>
          )}

          {antonyms.length > 0 && (
            <div className="flex flex-wrap items-baseline gap-1.5">
              <span className="mr-1 text-[11px] font-bold uppercase tracking-wide text-ink-500">
                Trái nghĩa:
              </span>
              {antonyms.map((ant, idx) => (
                <span
                  key={`${ant.label}-${idx}`}
                  className="inline-flex items-center gap-1 rounded-lg bg-coral-50 px-2 py-0.5 text-[11px] font-medium text-coral-700"
                >
                  <span>≠ {ant.label}</span>
                  {ant.meaningVn && (
                    <span className="text-coral-600/80">
                      ({ant.meaningVn})
                    </span>
                  )}
                </span>
              ))}
            </div>
          )}

          {relatedWords.length > 0 && (
            <div className="flex flex-wrap items-baseline gap-1.5">
              <span className="mr-1 text-[11px] font-bold uppercase tracking-wide text-ink-500">
                Từ liên quan:
              </span>
              {relatedWords.map((rel, idx) => (
                <span
                  key={`${rel.label}-${idx}`}
                  className="inline-flex items-center gap-1 rounded-lg bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-700"
                >
                  <span>• {rel.label}</span>
                  {rel.meaningVn && (
                    <span className="text-slate-600/80">
                      ({rel.meaningVn})
                    </span>
                  )}
                </span>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
