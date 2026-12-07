"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertTriangle,
  ArrowRight,
  BookOpenCheck,
  CheckCircle2,
  FileEdit,
  Loader2,
  ShieldAlert,
  Sparkles,
  TrendingUp,
  XCircle,
} from "lucide-react";
import { ieltsWritingService } from "../services/ieltsWritingService";
import type {
  IeltsPromptCoaching,
  IeltsSubmissionDetail,
} from "../types";
import {
  formatBand,
  formatBandDelta,
  getBandBadgeTone,
  getCriterionDisplayName,
  getModuleLabel,
  getQuestionTypeLabel,
} from "../utils/ieltsFormatting";
import { InlineAnnotatedEssay } from "./InlineAnnotatedEssay";
import { Task1VisualRenderer } from "./Task1VisualRenderer";

export interface IeltsBandResultViewProps {
  submission: IeltsSubmissionDetail;
  isEn: boolean;
  onSelectRevision?: (submissionId: string) => void;
}

export function IeltsBandResultView({
  submission,
  isEn,
  onSelectRevision,
}: IeltsBandResultViewProps) {
  const router = useRouter();
  const [activeTab, setActiveTab] = useState<
    "annotated" | "criteria" | "nlp" | "upgrades" | "coaching"
  >("annotated");
  const [coaching, setCoaching] = useState<IeltsPromptCoaching | null>(null);
  const [loadingCoaching, setLoadingCoaching] = useState(false);
  const [revising, setRevising] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    setCoaching(null);
    setLoadingCoaching(false);
    setActionError(null);
  }, [submission.id]);

  const result = submission.gradingResult;
  const dossier = result?.nlpDossier ?? submission.nlpDossier;
  const taskType = submission.prompt?.taskType;
  const overallTone = getBandBadgeTone(submission.overallBand);

  const handleFetchCoaching = async () => {
    setActiveTab("coaching");
    if (coaching || loadingCoaching) return;
    setLoadingCoaching(true);
    setActionError(null);
    try {
      const data = await ieltsWritingService.getCoaching(
        submission.prompt.id,
        submission.feedbackLanguage || (isEn ? "en" : "vi")
      );
      setCoaching(data);
    } catch (err: unknown) {
      const apiMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        (isEn
          ? "Failed to load coaching guide. Please try again."
          : "Không thể tải dàn ý gợi ý lúc này. Vui lòng thử lại.");
      setActionError(apiMsg);
    } finally {
      setLoadingCoaching(false);
    }
  };

  const handleRevise = async () => {
    setRevising(true);
    setActionError(null);
    try {
      const rev = await ieltsWritingService.reviseSubmission(submission.id);
      if (rev.testId) {
        router.push(`/ielts-writing/workspace/${rev.testId}`);
      } else {
        router.push(`/ielts-writing/workspace/submission-${rev.id}`);
      }
    } catch (err: unknown) {
      const apiMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        (isEn
          ? "Could not start revision. Please try again."
          : "Không thể tạo bản viết lại lúc này. Vui lòng thử lại.");
      setActionError(apiMsg);
    } finally {
      setRevising(false);
    }
  };

  if (!result) {
    return (
      <div className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 text-center text-sm text-ink-600 dark:text-slate-300">
        {isEn ? "Grading result is not available for this draft yet." : "Bài viết này chưa có kết quả chấm."}
      </div>
    );
  }

  return (
    <div className="space-y-5">
      {/* Hero Band Summary Card */}
      <div className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-5 sm:p-6 shadow-card space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1.5 flex-1 min-w-[240px]">
            <div className="flex flex-wrap items-center gap-2 text-xs font-bold">
              <span className="rounded-md bg-brand-100 dark:bg-emerald-950/70 px-2 py-0.5 text-brand-800 dark:text-emerald-200">
                {getModuleLabel(submission.prompt.module, isEn)} ·{" "}
                {taskType === "TASK_1" ? "Task 1" : "Task 2"}
              </span>
              <span className="text-ink-500 dark:text-slate-400">
                {getQuestionTypeLabel(submission.prompt.questionType, isEn)}
              </span>
              <span className="rounded-md bg-ink-100 dark:bg-slate-800 px-2 py-0.5 text-ink-700 dark:text-slate-300">
                v{submission.revisionNumber}
              </span>
              {submission.bandDeltaVsParent?.overallDelta !== undefined &&
                submission.bandDeltaVsParent?.overallDelta !== null &&
                submission.bandDeltaVsParent.overallDelta !== 0 && (
                  <span
                    className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-extrabold ${
                      submission.bandDeltaVsParent.overallDelta > 0
                        ? "bg-emerald-100 text-emerald-800"
                        : "bg-rose-100 text-rose-800"
                    }`}
                  >
                    <TrendingUp className="h-3 w-3" />
                    {formatBandDelta(submission.bandDeltaVsParent.overallDelta)} vs v{submission.revisionNumber - 1}
                  </span>
                )}
            </div>

            <h1 className="text-lg sm:text-xl font-black text-ink-900 dark:text-white">
              {submission.prompt.title}
            </h1>
            <p className="text-xs sm:text-sm text-ink-600 dark:text-slate-300 leading-relaxed">
              {result.overallSummary}
            </p>
          </div>

          <div className="flex items-center gap-3 shrink-0">
            <div className={`rounded-2xl border px-5 py-3 text-center ${overallTone.badge}`}>
              <div className="text-[10px] font-extrabold uppercase tracking-wider opacity-80">
                Overall Band
              </div>
              <div data-testid="ielts-overall-band" className="text-3xl font-black tabular-nums leading-tight">
                {formatBand(result.overallBand)}
              </div>
              {result.rawMeanBand != null && Math.abs(result.rawMeanBand - result.overallBand) > 0.01 && (
                <div className="mt-1 text-[10px] font-semibold opacity-75 tabular-nums">
                  {isEn
                    ? `Avg ${result.rawMeanBand.toFixed(2)} → ${formatBand(result.overallBand)} (rounded down)`
                    : `TB ${result.rawMeanBand.toFixed(2)} → ${formatBand(result.overallBand)} (làm tròn xuống)`}
                </div>
              )}
            </div>
          </div>
        </div>

        {/* 4 Integer Criteria Cards */}
        <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
          {result.criteria.map((c) => {
            const tone = getBandBadgeTone(c.band);
            const wasCapped = c.rawBand > c.band;
            return (
              <div
                key={c.criterion}
                className="rounded-xl border border-ink-200/80 dark:border-slate-700/80 bg-ink-50/50 dark:bg-slate-800/50 p-3 space-y-1.5"
              >
                <div className="flex items-start justify-between gap-2">
                  <span className="text-xs font-extrabold text-ink-800 dark:text-slate-100 leading-snug">
                    {getCriterionDisplayName(c.criterion, taskType, isEn)}
                  </span>
                  <span className={`rounded-full border px-2 py-0.5 text-sm font-black tabular-nums ${tone.badge}`}>
                    {c.band}
                  </span>
                </div>
                {wasCapped && (
                  <div className="text-[10px] font-bold text-rose-600 dark:text-rose-300">
                    {isEn ? `Capped from ${c.rawBand} → ${c.band}` : `Bị giới hạn: ${c.rawBand} → ${c.band}`}
                  </div>
                )}
                <div className="h-1.5 rounded-full bg-ink-200 dark:bg-slate-700 overflow-hidden">
                  <div
                    className={`h-full rounded-full ${tone.bar}`}
                    style={{ width: `${(c.band / 9) * 100}%` }}
                  />
                </div>
              </div>
            );
          })}
        </div>

        {/* Revision Switcher + Action Buttons */}
        <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-ink-100 dark:border-slate-800">
          <div className="flex flex-wrap items-center gap-1.5">
            {submission.revisions.length > 1 && (
              <>
                <span className="text-[11px] font-bold text-ink-500 mr-1">
                  {isEn ? "Revisions:" : "Phiên bản:"}
                </span>
                {submission.revisions.map((rev) => (
                  <button
                    key={rev.id}
                    type="button"
                    onClick={() =>
                      onSelectRevision
                        ? onSelectRevision(rev.id)
                        : router.push(`/ielts-writing/result/${rev.id}`)
                    }
                    className={`rounded-lg border px-2.5 py-1 text-xs font-bold cursor-pointer ${
                      rev.id === submission.id
                        ? "border-brand-500 bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-200"
                        : "border-ink-200 dark:border-slate-700 text-ink-600 dark:text-slate-300 hover:bg-ink-50"
                    }`}
                  >
                    v{rev.revisionNumber} {rev.overallBand !== null && rev.overallBand !== undefined ? `(${formatBand(rev.overallBand)})` : ""}
                  </button>
                ))}
              </>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={handleFetchCoaching}
              className="inline-flex items-center gap-1.5 rounded-xl border border-brand-200 dark:border-emerald-700 bg-brand-50 dark:bg-emerald-950/50 px-3.5 py-2 text-xs font-bold text-brand-800 dark:text-emerald-200 hover:bg-brand-100 cursor-pointer"
            >
              <BookOpenCheck className="h-3.5 w-3.5" />
              <span>{isEn ? "Band 8+ Model & Outline" : "Bài mẫu Band 8+ & Dàn ý"}</span>
            </button>
            <button
              type="button"
              onClick={handleRevise}
              disabled={revising}
              className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-60 px-3.5 py-2 text-xs font-extrabold text-white shadow-brand cursor-pointer"
            >
              {revising ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <FileEdit className="h-3.5 w-3.5" />}
              <span>
                {isEn
                  ? `Revise & Re-grade (v${submission.revisionNumber + 1})`
                  : `Sửa bài & Chấm lại (v${submission.revisionNumber + 1})`}
              </span>
            </button>
          </div>
        </div>
      </div>

      {/* Applied Band-Cap Notices Banner */}
      {result.appliedBandCaps && result.appliedBandCaps.length > 0 && (
        <div
          data-testid="applied-band-caps"
          className="rounded-2xl border border-rose-200 dark:border-rose-800/70 bg-rose-50/80 dark:bg-rose-950/35 p-4 space-y-2"
        >
          <div className="flex items-center gap-2 text-xs font-extrabold text-rose-800 dark:text-rose-200">
            <ShieldAlert className="h-4 w-4 shrink-0" />
            <span>
              {isEn
                ? "Official IELTS May 2023 Band Caps Applied"
                : "Các giới hạn Band theo quy chuẩn IELTS 2023 đã được áp dụng"}
            </span>
          </div>
          <div className="space-y-1.5">
            {result.appliedBandCaps.map((cap, idx) => (
              <div key={`${cap.capCode}-${idx}`} className="text-xs text-rose-800 dark:text-rose-200 flex flex-wrap items-center gap-1.5">
                <span className="rounded bg-rose-200/80 dark:bg-rose-900 px-1.5 py-0.5 text-[10px] font-black">
                  {cap.beforeBand > cap.afterBand
                    ? `${cap.criterion}: ${cap.beforeBand} → ${cap.afterBand}`
                    : `${cap.criterion}: Max Band ${cap.afterBand}`}
                </span>
                <span>{isEn ? cap.reasonEn : cap.reasonVn}</span>
              </div>
            ))}
          </div>
        </div>
      )}

      {actionError && (
        <div
          role="alert"
          className="rounded-xl border border-rose-200 dark:border-rose-800/70 bg-rose-50 dark:bg-rose-950/40 px-4 py-3 text-xs font-medium text-rose-700 dark:text-rose-200 flex items-center gap-2"
        >
          <AlertTriangle className="h-4 w-4 shrink-0" />
          <span>{actionError}</span>
        </div>
      )}

      {/* Section Tabs */}
      <div className="flex flex-wrap gap-1.5 rounded-xl bg-ink-100/90 dark:bg-slate-800/80 p-1">
        {(
          [
            ["annotated", isEn ? "Annotated Essay & Errors" : "Bài viết & Sửa lỗi inline"],
            ["criteria", isEn ? "4 Criteria Deep-Dive" : "Chi tiết 4 tiêu chí"],
            ["nlp", isEn ? "NLP Diagnostics" : "Chỉ số NLP định lượng"],
            ["upgrades", isEn ? "Sentence Upgrades" : "Nâng cấp câu"],
            ["coaching", isEn ? "Band 8+ Model Essay" : "Bài mẫu Band 8+"],
          ] as const
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            onClick={() => (key === "coaching" ? handleFetchCoaching() : setActiveTab(key))}
            className={`rounded-lg px-3 py-1.5 text-xs font-bold transition-all cursor-pointer ${
              activeTab === key
                ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-2xs"
                : "text-ink-600 dark:text-slate-300 hover:text-ink-900 dark:hover:text-white"
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {/* Tab Content */}
      {activeTab === "annotated" && (
        <div className="space-y-4">
          <InlineAnnotatedEssay
            essayText={submission.essayText}
            issues={result.inlineIssues}
            isEn={isEn}
          />
          {(submission.prompt.imageUrl || submission.prompt.chartConfig) && (
            <details className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4">
              <summary className="text-xs font-extrabold text-brand-700 dark:text-emerald-300 cursor-pointer">
                {isEn ? "View Task 1 Prompt & Visual" : "Xem lại đề bài & Biểu đồ Task 1"}
              </summary>
              <div className="mt-3 space-y-3">
                <p className="text-xs text-ink-700 dark:text-slate-300">{submission.prompt.promptText}</p>
                <Task1VisualRenderer
                  imageUrl={submission.prompt.imageUrl}
                  chartConfig={submission.prompt.chartConfig}
                  title={submission.prompt.title}
                />
              </div>
            </details>
          )}
        </div>
      )}

      {activeTab === "criteria" && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {result.criteria.map((c) => (
            <div
              key={c.criterion}
              className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 sm:p-5 space-y-3 shadow-2xs"
            >
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-sm font-extrabold text-ink-900 dark:text-white">
                  {getCriterionDisplayName(c.criterion, taskType, isEn)}
                </h3>
                <span className={`rounded-full border px-2.5 py-0.5 text-sm font-black ${getBandBadgeTone(c.band).badge}`}>
                  Band {c.band}
                </span>
              </div>

              {c.evidenceQuotes.length > 0 && (
                <div className="space-y-1">
                  <div className="text-[11px] font-extrabold uppercase text-ink-500">
                    {isEn ? "Evidence Quotes" : "Trích dẫn minh chứng"}
                  </div>
                  {c.evidenceQuotes.map((q, i) => (
                    <blockquote
                      key={i}
                      className="border-l-2 border-brand-400 pl-2.5 text-xs italic text-ink-700 dark:text-slate-300"
                    >
                      &ldquo;{q}&rdquo;
                    </blockquote>
                  ))}
                </div>
              )}

              {Object.keys(c.checklist).length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  {Object.entries(c.checklist).map(([k, val]) => (
                    <span
                      key={k}
                      className={`inline-flex items-center gap-1 rounded-md px-2 py-0.5 text-[10px] font-bold ${
                        val
                          ? "bg-emerald-50 dark:bg-emerald-950/60 text-emerald-800 dark:text-emerald-200"
                          : "bg-rose-50 dark:bg-rose-950/60 text-rose-800 dark:text-rose-200"
                      }`}
                    >
                      {val ? <CheckCircle2 className="h-3 w-3" /> : <XCircle className="h-3 w-3" />}
                      {k}
                    </span>
                  ))}
                </div>
              )}

              {c.strengths.length > 0 && (
                <div className="space-y-1 text-xs">
                  <div className="font-extrabold text-emerald-700 dark:text-emerald-300">
                    {isEn ? "Strengths" : "Điểm mạnh"}
                  </div>
                  <ul className="list-disc pl-4 space-y-0.5 text-ink-700 dark:text-slate-300">
                    {c.strengths.map((s, i) => (
                      <li key={i}>{s}</li>
                    ))}
                  </ul>
                </div>
              )}

              {c.weaknesses.length > 0 && (
                <div className="space-y-1 text-xs">
                  <div className="font-extrabold text-amber-700 dark:text-amber-300">
                    {isEn ? "Weaknesses" : "Điểm yếu"}
                  </div>
                  <ul className="list-disc pl-4 space-y-0.5 text-ink-700 dark:text-slate-300">
                    {c.weaknesses.map((w, i) => (
                      <li key={i}>{w}</li>
                    ))}
                  </ul>
                </div>
              )}

              {c.nextBandAdvice && (
                <div className="rounded-xl bg-brand-50/70 dark:bg-emerald-950/30 border border-brand-200/70 dark:border-emerald-800/50 p-2.5 text-xs text-brand-900 dark:text-emerald-200">
                  <strong>{isEn ? `How to reach Band ${Math.min(9, c.band + 1)}: ` : `Cách lên Band ${Math.min(9, c.band + 1)}: `}</strong>
                  {c.nextBandAdvice}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {activeTab === "nlp" && dossier && (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          <div className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-2 text-xs">
            <h3 className="text-sm font-extrabold">{isEn ? "Length & Prompt Copying" : "Độ dài & Sao chép đề"}</h3>
            <div className="flex justify-between"><span>Raw words:</span><strong>{dossier.rawWordCount}</strong></div>
            <div className="flex justify-between"><span>Net original words:</span><strong>{dossier.netWordCount}</strong></div>
            <div className="flex justify-between"><span>Copied from prompt:</span><strong>{dossier.promptCopiedWords} ({(dossier.promptCopiedRatio * 100).toFixed(1)}%)</strong></div>
            <div className="flex justify-between"><span>Paragraphs / Sentences:</span><strong>{dossier.paragraphCount} / {dossier.sentenceCount}</strong></div>
            <div className="flex justify-between"><span>Avg sentence length:</span><strong>{dossier.avgSentenceLength} words</strong></div>
          </div>

          <div className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-2 text-xs">
            <h3 className="text-sm font-extrabold">{isEn ? "Grammar & Accuracy (LanguageTool)" : "Ngữ pháp & Chính tả"}</h3>
            <div className="flex justify-between"><span>Error-free sentences:</span><strong>{(dossier.estimatedErrorFreeSentenceRatio * 100).toFixed(0)}%</strong></div>
            <div className="flex justify-between"><span>Errors / 100 words:</span><strong>{dossier.errorsPer100Words}</strong></div>
            <div className="flex justify-between"><span>Simple / Compound / Complex:</span><strong>{dossier.simpleSentenceCount} / {dossier.compoundSentenceCount} / {dossier.complexSentenceCount}</strong></div>
            <div className="flex justify-between"><span>Subordinate / Relative clauses:</span><strong>{dossier.subordinateClauseCount} / {dossier.relativeClauseCount}</strong></div>
            <div className="flex justify-between"><span>Spelling variant:</span><strong>{dossier.spellingVariantProfile}</strong></div>
          </div>

          <div className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-2 text-xs">
            <h3 className="text-sm font-extrabold">{isEn ? "Lexical & Cohesion Metrics" : "Từ vựng & Liên kết"}</h3>
            <div className="flex justify-between"><span>MTLD Diversity:</span><strong>{dossier.mtldScore}</strong></div>
            <div className="flex justify-between"><span>C1 + C2 ratio:</span><strong>{dossier.advancedVocabPct}%</strong></div>
            <div className="flex justify-between"><span>Academic Word List (AWL):</span><strong>{dossier.awlWordCount} words ({dossier.awlCoveragePct}%)</strong></div>
            <div className="flex justify-between"><span>Front-loaded linkers:</span><strong>{dossier.frontLoadedLinkerCount}/{dossier.sentenceCount} ({(dossier.frontLoadedLinkerRatio * 100).toFixed(0)}%)</strong></div>
            {dossier.mechanicalCohesionFlag && (
              <div className="flex items-center gap-1 text-amber-700 font-bold">
                <AlertTriangle className="h-3.5 w-3.5" />
                <span>{isEn ? "Mechanical linker overuse detected" : "Dấu hiệu lạm dụng từ nối đầu câu"}</span>
              </div>
            )}
            {dossier.awlWordsUsed.length > 0 && (
              <div className="pt-1 flex flex-wrap gap-1">
                {dossier.awlWordsUsed.map((w) => (
                  <span key={w} className="rounded bg-brand-50 dark:bg-emerald-950/60 px-1.5 py-0.5 text-[10px] font-bold text-brand-700 dark:text-emerald-300">
                    {w}
                  </span>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {activeTab === "upgrades" && (
        <div className="space-y-3">
          {result.upgradedSentences.map((up, idx) => (
            <div
              key={idx}
              className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-2 text-xs shadow-2xs"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1 text-[11px] font-extrabold text-brand-700 dark:text-emerald-300">
                  <Sparkles className="h-3.5 w-3.5" />
                  {up.targetBand} · {up.criterionFocus}
                </span>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3 items-start">
                <div className="rounded-xl bg-rose-50/70 dark:bg-rose-950/30 border border-rose-200/60 dark:border-rose-800/50 p-3">
                  <div className="text-[10px] font-extrabold uppercase text-rose-700 dark:text-rose-300 mb-1">
                    {isEn ? "Original" : "Câu gốc"}
                  </div>
                  <p className="text-ink-800 dark:text-slate-200 leading-relaxed">{up.original}</p>
                </div>
                <div className="rounded-xl bg-emerald-50/70 dark:bg-emerald-950/30 border border-emerald-200/60 dark:border-emerald-800/50 p-3">
                  <div className="text-[10px] font-extrabold uppercase text-emerald-700 dark:text-emerald-300 mb-1 flex items-center gap-1">
                    <ArrowRight className="h-3 w-3" />
                    {isEn ? "Upgraded" : "Câu nâng cấp"}
                  </div>
                  <p className="font-semibold text-ink-900 dark:text-white leading-relaxed">{up.upgraded}</p>
                </div>
              </div>
              {up.explanation && (
                <p className="text-ink-600 dark:text-slate-300">{up.explanation}</p>
              )}
            </div>
          ))}
        </div>
      )}

      {activeTab === "coaching" && (
        <div className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-5 space-y-4">
          {loadingCoaching && (
            <div className="flex items-center gap-2 text-xs font-semibold text-ink-500">
              <Loader2 className="h-4 w-4 animate-spin" />
              <span>{isEn ? "Generating Band 8+ model essay & outline..." : "Đang tải bài mẫu Band 8+ & dàn ý..."}</span>
            </div>
          )}
          {coaching && (
            <div className="space-y-4">
              <div>
                <h3 className="text-sm font-extrabold text-ink-900 dark:text-white mb-2">
                  {isEn ? "Band 8.0–8.5 Model Essay" : "Bài mẫu tham khảo Band 8.0–8.5"}
                </h3>
                <div className="rounded-xl bg-ink-50 dark:bg-slate-800/60 p-4 text-sm leading-7 whitespace-pre-wrap text-ink-900 dark:text-slate-100">
                  {coaching.band8ModelEssay}
                </div>
              </div>
              {coaching.modelEssayHighlights.length > 0 && (
                <div className="space-y-1 text-xs">
                  <div className="font-extrabold text-brand-700 dark:text-emerald-300">
                    {isEn ? "Why this scores Band 8+" : "Điểm ăn tiền của bài mẫu"}
                  </div>
                  <ul className="list-disc pl-5 space-y-1 text-ink-700 dark:text-slate-300">
                    {coaching.modelEssayHighlights.map((h, i) => (
                      <li key={i}>{h}</li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
