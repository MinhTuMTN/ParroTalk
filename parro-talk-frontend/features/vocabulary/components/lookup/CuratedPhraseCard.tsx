"use client";

import { Check, Lightbulb, Sparkles } from "lucide-react";
import type { LookupPhraseItem } from "../../types/lookup";

interface CuratedPhraseCardProps {
  item: LookupPhraseItem;
  kind: "idiom" | "phrasal_verb";
  checked: boolean;
  onToggle: (id: string) => void;
}

export function CuratedPhraseCard({
  item,
  kind,
  checked,
  onToggle,
}: CuratedPhraseCardProps) {
  const exampleEn = item.exampleEn ?? item.examples?.[0]?.en;
  const exampleVn = item.exampleVn ?? item.examples?.[0]?.vn;

  return (
    <div
      role="checkbox"
      aria-checked={checked}
      tabIndex={0}
      onClick={() => onToggle(item.id)}
      onKeyDown={(e) => {
        if (e.key === " " || e.key === "Enter") {
          e.preventDefault();
          onToggle(item.id);
        }
      }}
      className={`cursor-pointer rounded-2xl border p-4 transition-all ${
        checked
          ? "border-brand-500 bg-brand-50/35 shadow-card"
          : "border-ink-200/80 bg-white hover:border-ink-300"
      }`}
    >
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

        <span className="text-sm font-extrabold text-ink-900">
          {item.phrase}
        </span>

        <span className="rounded-md bg-plum-50 px-2 py-0.5 text-[10px] font-bold uppercase tracking-wide text-plum-600">
          {kind === "idiom" ? "Idiom" : "Phrasal Verb"}
        </span>

        {item.recommended && (
          <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2.5 py-0.5 text-[11px] font-bold text-emerald-800">
            <Sparkles className="h-3 w-3" /> Thông dụng
          </span>
        )}
      </div>

      <div className="mt-2.5 space-y-1">
        {item.definitionVn && (
          <p className="text-sm font-bold text-brand-800">{item.definitionVn}</p>
        )}
        {item.definitionEn && (
          <p className="text-xs leading-relaxed text-ink-700">
            {item.definitionEn}
          </p>
        )}
      </div>

      {item.usageContextVn && (
        <div className="mt-2.5 flex items-start gap-2 rounded-xl border border-honey-100 bg-honey-50/75 px-3 py-2 text-xs text-ink-800">
          <Lightbulb className="mt-0.5 h-3.5 w-3.5 shrink-0 text-honey-600" />
          <div>
            <span className="font-bold text-honey-600">
              Hoàn cảnh sử dụng:{" "}
            </span>
            <span>{item.usageContextVn}</span>
          </div>
        </div>
      )}

      {exampleEn && (
        <div className="mt-2.5 border-l-2 border-brand-200 pl-3 text-xs">
          <p className="font-medium italic text-ink-800">
            &ldquo;{exampleEn}&rdquo;
          </p>
          {exampleVn && <p className="mt-0.5 text-ink-500">{exampleVn}</p>}
        </div>
      )}
    </div>
  );
}
