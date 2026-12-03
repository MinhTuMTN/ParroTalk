"use client";

import { CheckCircle2, Loader2 } from "lucide-react";
import type { LookupProgressStep } from "../../types/lookup";

type StepKey = "LOOKUP_DB" | "CRAWLING" | "CURATING_AI";

const STEPS: { key: StepKey; label: string; hint: string }[] = [
  {
    key: "LOOKUP_DB",
    label: "Kiểm tra kho DB",
    hint: "Tìm dữ liệu có sẵn",
  },
  {
    key: "CRAWLING",
    label: "Lấy từ điển Oxford/MW",
    hint: "Thu thập phát âm & nghĩa gốc",
  },
  {
    key: "CURATING_AI",
    label: "AI lọc nghĩa & ví dụ",
    hint: "Biên tập ngữ cảnh & collocations",
  },
];

function normalizeStep(raw?: LookupProgressStep): StepKey | "DONE" {
  switch (raw) {
    case "CHECKING_DB":
    case "LOOKUP_DB":
      return "LOOKUP_DB";
    case "CRAWLING":
      return "CRAWLING";
    case "AI_CURATING":
    case "CURATING_AI":
      return "CURATING_AI";
    case "DONE":
      return "DONE";
    default:
      return "LOOKUP_DB";
  }
}

interface LookupStepProgressProps {
  step?: LookupProgressStep;
  stage?: LookupProgressStep;
  message?: string;
}

export function LookupStepProgress({
  step,
  stage,
  message,
}: LookupStepProgressProps) {
  const normalized = normalizeStep(step ?? stage);
  const activeIndex =
    normalized === "DONE"
      ? STEPS.length
      : Math.max(
          0,
          STEPS.findIndex((s) => s.key === normalized)
        );

  return (
    <div className="rounded-2xl border border-brand-200/80 bg-white p-5 shadow-card">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        {STEPS.map((step, index) => {
          const isCompleted = index < activeIndex;
          const isActive = index === activeIndex;

          return (
            <div key={step.key} className="flex flex-1 items-center gap-3">
              <div
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border text-xs font-bold transition-colors ${
                  isCompleted
                    ? "border-brand-500 bg-brand-600 text-white"
                    : isActive
                      ? "border-brand-400 bg-brand-50 text-brand-700"
                      : "border-ink-200 bg-ink-50 text-ink-400"
                }`}
              >
                {isCompleted ? (
                  <CheckCircle2 className="h-4.5 w-4.5" />
                ) : isActive ? (
                  <Loader2 className="h-4.5 w-4.5 animate-spin" />
                ) : (
                  <span>{index + 1}</span>
                )}
              </div>

              <div className="min-w-0">
                <div
                  className={`text-xs font-bold sm:text-sm ${
                    isCompleted || isActive ? "text-ink-900" : "text-ink-400"
                  }`}
                >
                  {step.label}
                </div>
                <div className="truncate text-[11px] text-ink-500">
                  {step.hint}
                </div>
              </div>
            </div>
          );
        })}
      </div>

      {message && (
        <div className="mt-4 flex items-center gap-2 rounded-xl bg-brand-50/70 px-3.5 py-2 text-xs font-medium text-brand-800">
          <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-brand-600" />
          <span>{message}</span>
        </div>
      )}
    </div>
  );
}
