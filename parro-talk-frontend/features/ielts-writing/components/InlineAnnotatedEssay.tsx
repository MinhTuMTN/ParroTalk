"use client";

import React, { useEffect, useMemo, useState } from "react";
import { ArrowRight, CheckCircle2, Sparkles } from "lucide-react";
import type { InlineIssue } from "../types";

export interface InlineAnnotatedEssayProps {
  essayText: string;
  issues: InlineIssue[];
  isEn: boolean;
}

const TYPE_STYLE: Record<
  string,
  { highlight: string; badge: string; labelEn: string; labelVi: string }
> = {
  GRAMMAR: {
    highlight: "bg-violet-100/90 dark:bg-violet-950/70 decoration-violet-500 underline decoration-wavy underline-offset-4",
    badge: "bg-violet-100 dark:bg-violet-950/70 text-violet-800 dark:text-violet-200 border-violet-200 dark:border-violet-700/60",
    labelEn: "Grammar",
    labelVi: "Ngữ pháp",
  },
  SPELLING: {
    highlight: "bg-rose-100/90 dark:bg-rose-950/70 decoration-rose-500 underline decoration-wavy underline-offset-4",
    badge: "bg-rose-100 dark:bg-rose-950/70 text-rose-800 dark:text-rose-200 border-rose-200 dark:border-rose-700/60",
    labelEn: "Spelling",
    labelVi: "Chính tả",
  },
  WORD_CHOICE: {
    highlight: "bg-sky-100/90 dark:bg-sky-950/70 decoration-sky-500 underline decoration-wavy underline-offset-4",
    badge: "bg-sky-100 dark:bg-sky-950/70 text-sky-800 dark:text-sky-200 border-sky-200 dark:border-sky-700/60",
    labelEn: "Word Choice",
    labelVi: "Từ vựng",
  },
  COHESION: {
    highlight: "bg-indigo-100/90 dark:bg-indigo-950/70 decoration-indigo-500 underline decoration-wavy underline-offset-4",
    badge: "bg-indigo-100 dark:bg-indigo-950/70 text-indigo-800 dark:text-indigo-200 border-indigo-200 dark:border-indigo-700/60",
    labelEn: "Cohesion",
    labelVi: "Liên kết",
  },
  TASK_DATA: {
    highlight: "bg-orange-100/90 dark:bg-orange-950/70 decoration-orange-500 underline decoration-wavy underline-offset-4",
    badge: "bg-orange-100 dark:bg-orange-950/70 text-orange-800 dark:text-orange-200 border-orange-200 dark:border-orange-700/60",
    labelEn: "Task / Data",
    labelVi: "Số liệu / Ý",
  },
  TONE: {
    highlight: "bg-teal-100/90 dark:bg-teal-950/70 decoration-teal-500 underline decoration-wavy underline-offset-4",
    badge: "bg-teal-100 dark:bg-teal-950/70 text-teal-800 dark:text-teal-200 border-teal-200 dark:border-teal-700/60",
    labelEn: "Tone",
    labelVi: "Văn phong",
  },
  PUNCTUATION: {
    highlight: "bg-amber-100/90 dark:bg-amber-950/70 decoration-amber-500 underline decoration-wavy underline-offset-4",
    badge: "bg-amber-100 dark:bg-amber-950/70 text-amber-800 dark:text-amber-200 border-amber-200 dark:border-amber-700/60",
    labelEn: "Punctuation",
    labelVi: "Dấu câu",
  },
};

function getStyle(type: string) {
  return TYPE_STYLE[type?.toUpperCase()] ?? TYPE_STYLE.GRAMMAR;
}

export function InlineAnnotatedEssay({
  essayText,
  issues,
  isEn,
}: InlineAnnotatedEssayProps) {
  const [selectedId, setSelectedId] = useState<string | null>(
    issues.length > 0 ? issues[0].id : null
  );

  useEffect(() => {
    setSelectedId(issues.length > 0 ? issues[0].id : null);
  }, [essayText, issues]);

  const { segments, unlocated } = useMemo(() => {
    const valid: InlineIssue[] = [];
    const fallbackUnlocated: InlineIssue[] = [];
    const sorted = [...(issues ?? [])].sort((a, b) => a.offset - b.offset);

    let lastEnd = 0;
    for (const issue of sorted) {
      if (
        typeof issue.offset === "number" &&
        typeof issue.length === "number" &&
        issue.length > 0 &&
        issue.offset >= lastEnd &&
        issue.offset + issue.length <= essayText.length
      ) {
        valid.push(issue);
        lastEnd = issue.offset + issue.length;
      } else {
        fallbackUnlocated.push(issue);
      }
    }

    const parts: { text: string; issue?: InlineIssue }[] = [];
    let cursor = 0;
    for (const issue of valid) {
      if (issue.offset > cursor) {
        parts.push({ text: essayText.slice(cursor, issue.offset) });
      }
      parts.push({
        text: essayText.slice(issue.offset, issue.offset + issue.length),
        issue,
      });
      cursor = issue.offset + issue.length;
    }
    if (cursor < essayText.length) {
      parts.push({ text: essayText.slice(cursor) });
    }
    return { segments: parts, unlocated: fallbackUnlocated };
  }, [essayText, issues]);

  const orderedIssues = useMemo(() => {
    return [...(issues ?? [])].sort((a, b) => a.offset - b.offset);
  }, [issues]);

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
      {/* Annotated Essay Column */}
      <div className="lg:col-span-7 rounded-2xl border border-ink-200/80 dark:border-slate-700/80 bg-white dark:bg-slate-900 p-4 sm:p-5 space-y-3 shadow-2xs">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-ink-100 dark:border-slate-800 pb-2.5">
          <h3 className="text-sm font-extrabold text-ink-900 dark:text-slate-100">
            {isEn ? "Annotated Essay" : "Bài viết được đánh dấu lỗi"}
          </h3>
          <div className="flex flex-wrap gap-1.5 text-[10px] font-bold">
            {(["GRAMMAR", "SPELLING", "WORD_CHOICE", "COHESION", "TASK_DATA"] as const).map(
              (k) => {
                const st = TYPE_STYLE[k];
                return (
                  <span key={k} className={`rounded border px-1.5 py-0.5 ${st.badge}`}>
                    {isEn ? st.labelEn : st.labelVi}
                  </span>
                );
              }
            )}
          </div>
        </div>

        <div className="text-sm leading-7 text-ink-900 dark:text-slate-100 whitespace-pre-wrap font-normal">
          {segments.map((seg, i) => {
            if (!seg.issue) {
              return <React.Fragment key={i}>{seg.text}</React.Fragment>;
            }
            const style = getStyle(seg.issue.type);
            const active = selectedId === seg.issue.id;
            return (
              <button
                key={seg.issue.id}
                type="button"
                onClick={() => setSelectedId(seg.issue!.id)}
                className={`inline rounded px-0.5 transition-all cursor-pointer ${style.highlight} ${
                  active ? "ring-2 ring-brand-500 dark:ring-emerald-400" : ""
                }`}
                title={seg.issue.explanation}
              >
                {seg.text}
              </button>
            );
          })}
        </div>

        {unlocated.length > 0 && (
          <div className="pt-2 border-t border-ink-100 dark:border-slate-800 text-[11px] text-ink-500 dark:text-slate-400">
            {isEn
              ? `${unlocated.length} general/span-unmatched note(s) shown in the list on the right.`
              : `${unlocated.length} nhận xét tổng quan được liệt kê ở danh sách bên phải.`}
          </div>
        )}
      </div>

      {/* Issue Cards Column */}
      <div className="lg:col-span-5 rounded-2xl border border-ink-200/80 dark:border-slate-700/80 bg-white dark:bg-slate-900 p-4 space-y-2.5 max-h-[540px] overflow-y-auto shadow-2xs">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-extrabold text-ink-900 dark:text-slate-100">
            {isEn ? `Detected Issues (${orderedIssues.length})` : `Chi tiết lỗi (${orderedIssues.length})`}
          </h3>
        </div>

        {orderedIssues.length === 0 ? (
          <div className="rounded-xl border border-emerald-200 dark:border-emerald-800/60 bg-emerald-50/70 dark:bg-emerald-950/40 p-4 text-xs font-semibold text-emerald-800 dark:text-emerald-200 flex items-center gap-2">
            <CheckCircle2 className="h-4 w-4 shrink-0" />
            <span>
              {isEn
                ? "No major surface errors detected across grammar, spelling, or punctuation."
                : "Không phát hiện lỗi ngữ pháp hoặc chính tả nổi bật nào."}
            </span>
          </div>
        ) : (
          orderedIssues.map((issue) => {
            const st = getStyle(issue.type);
            const isSelected = selectedId === issue.id;
            return (
              <div
                key={issue.id}
                onClick={() => setSelectedId(issue.id)}
                role="button"
                tabIndex={0}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") setSelectedId(issue.id);
                }}
                className={`rounded-xl border p-3 space-y-1.5 text-xs transition-all cursor-pointer ${
                  isSelected
                    ? "border-brand-400 dark:border-emerald-500 bg-brand-50/40 dark:bg-emerald-950/30 shadow-2xs"
                    : "border-ink-200/80 dark:border-slate-700/80 hover:border-brand-200 dark:hover:border-slate-600"
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-1.5">
                  <div className="flex items-center gap-1.5">
                    <span className={`rounded border px-1.5 py-0.5 text-[10px] font-extrabold ${st.badge}`}>
                      {isEn ? st.labelEn : st.labelVi}
                    </span>
                    <span className="rounded bg-ink-100 dark:bg-slate-800 px-1.5 py-0.5 text-[10px] font-bold text-ink-600 dark:text-slate-300">
                      {issue.criterion}
                    </span>
                  </div>
                  <span className="text-[10px] font-bold text-ink-400 dark:text-slate-500 inline-flex items-center gap-1">
                    {issue.source === "AI" && <Sparkles className="h-2.5 w-2.5 text-brand-500" />}
                    {issue.source === "LANGUAGETOOL" ? "LanguageTool" : "Claude AI"}
                  </span>
                </div>

                {(issue.original || issue.suggestion) && (
                  <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
                    {issue.original && (
                      <span className="rounded bg-rose-100/90 dark:bg-rose-950/60 px-1.5 py-0.5 text-rose-800 dark:text-rose-200 line-through">
                        {issue.original}
                      </span>
                    )}
                    {issue.original && issue.suggestion && (
                      <ArrowRight className="h-3 w-3 text-ink-400 shrink-0" />
                    )}
                    {issue.suggestion && (
                      <span className="rounded bg-emerald-100/90 dark:bg-emerald-950/60 px-1.5 py-0.5 font-bold text-emerald-800 dark:text-emerald-200">
                        {issue.suggestion}
                      </span>
                    )}
                  </div>
                )}

                {issue.explanation && (
                  <p className="text-ink-700 dark:text-slate-300 leading-relaxed">
                    {issue.explanation}
                  </p>
                )}
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
