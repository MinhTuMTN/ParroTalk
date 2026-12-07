"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  BookOpen,
  CheckCircle2,
  Clock,
  FileText,
  Lightbulb,
  Loader2,
  Pause,
  Play,
  Send,
  ShieldCheck,
  Sparkles,
} from "lucide-react";
import { useDebouncedCallback } from "use-debounce";
import { ieltsWritingService } from "../services/ieltsWritingService";
import type { IeltsPromptCoaching, IeltsTestResponse } from "../types";
import {
  countEssayParagraphs,
  countEssayWords,
  formatCountdown,
  getModuleLabel,
  getQuestionTypeLabel,
} from "../utils/ieltsFormatting";
import { Task1VisualRenderer } from "./Task1VisualRenderer";

export interface IeltsWritingWorkspaceProps {
  initialTest: IeltsTestResponse;
  isEn: boolean;
}

export function IeltsWritingWorkspace({
  initialTest,
  isEn,
}: IeltsWritingWorkspaceProps) {
  const router = useRouter();
  const [test, setTest] = useState<IeltsTestResponse>(initialTest);
  const [activeTaskIdx, setActiveTaskIdx] = useState(0);

  const [drafts, setDrafts] = useState<Record<string, string>>(() => {
    const map: Record<string, string> = {};
    for (const sub of initialTest.submissions) {
      map[sub.id] = sub.essayText || "";
    }
    return map;
  });

  const [taskSeconds, setTaskSeconds] = useState<Record<string, number>>(() => {
    const map: Record<string, number> = {};
    for (const sub of initialTest.submissions) {
      map[sub.id] = sub.timeSpentSeconds || 0;
    }
    return map;
  });

  const [elapsedSeconds, setElapsedSeconds] = useState<number>(
    initialTest.elapsedSeconds || 0
  );
  const [timerPaused, setTimerPaused] = useState(false);
  const [saveState, setSaveState] = useState<"idle" | "saving" | "saved" | "error">("idle");
  const [submitting, setSubmitting] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  // Practice-mode collapsible on-demand coaching helper
  const [coachingOpen, setCoachingOpen] = useState(false);
  const [coachingByPrompt, setCoachingByPrompt] = useState<Record<string, IeltsPromptCoaching>>({});
  const [loadingCoaching, setLoadingCoaching] = useState(false);

  const activeSubmission = test.submissions[activeTaskIdx] ?? test.submissions[0];
  const isStrict = test.practiceMode === "STRICT_EXAM";
  const isFullTest = test.testMode === "FULL_TEST";

  const activeSubIdRef = useRef(activeSubmission?.id);
  activeSubIdRef.current = activeSubmission?.id;
  const elapsedRef = useRef(elapsedSeconds);
  elapsedRef.current = elapsedSeconds;
  const taskSecondsRef = useRef(taskSeconds);
  taskSecondsRef.current = taskSeconds;
  const autoExpireTriggeredRef = useRef(false);

  // Live timer tick
  useEffect(() => {
    if (test.status === "GRADED" || timerPaused) return;
    const id = window.setInterval(() => {
      setElapsedSeconds((prev) => prev + 1);
      const curSubId = activeSubIdRef.current;
      if (curSubId) {
        setTaskSeconds((prev) => ({
          ...prev,
          [curSubId]: (prev[curSubId] ?? 0) + 1,
        }));
      }
    }, 1000);
    return () => window.clearInterval(id);
  }, [test.status, timerPaused]);

  const debouncedSave = useDebouncedCallback(
    async (submissionId: string, text: string) => {
      setSaveState("saving");
      try {
        await ieltsWritingService.saveDraft(submissionId, {
          essayText: text,
          timeSpentSeconds: taskSecondsRef.current[submissionId] ?? 0,
          testElapsedSeconds: elapsedRef.current,
        });
        setSaveState("saved");
      } catch {
        setSaveState("error");
      }
    },
    1800
  );

  useEffect(() => {
    return () => {
      debouncedSave.flush();
    };
  }, [debouncedSave]);

  const handleSwitchTask = (idx: number) => {
    debouncedSave.flush();
    setActiveTaskIdx(idx);
  };

  const handleEssayChange = (submissionId: string, value: string) => {
    setDrafts((prev) => ({ ...prev, [submissionId]: value }));
    setSaveState("idle");
    debouncedSave(submissionId, value);
  };

  const handleLoadCoaching = useCallback(async () => {
    if (!activeSubmission?.prompt?.id) return;
    const promptId = activeSubmission.prompt.id;
    setCoachingOpen((v) => !v);
    if (coachingByPrompt[promptId] || loadingCoaching) return;
    setLoadingCoaching(true);
    try {
      const data = await ieltsWritingService.getCoaching(promptId, isEn ? "en" : "vi");
      setCoachingByPrompt((prev) => ({ ...prev, [promptId]: data }));
    } catch {
      setErrorMsg(isEn ? "Could not load outline helper." : "Chưa tải được dàn ý gợi ý.");
    } finally {
      setLoadingCoaching(false);
    }
  }, [activeSubmission?.prompt?.id, coachingByPrompt, isEn, loadingCoaching]);

  const handleConfirmSubmit = async () => {
    setConfirmOpen(false);
    setSubmitting(true);
    setErrorMsg(null);
    debouncedSave.cancel();

    try {
      if (isFullTest) {
        const task1Sub = test.submissions.find((s) => s.prompt.taskType === "TASK_1") ?? test.submissions[0];
        const task2Sub = test.submissions.find((s) => s.prompt.taskType === "TASK_2") ?? test.submissions[1];
        const completed = await ieltsWritingService.completeFullTest(test.id, {
          task1EssayText: drafts[task1Sub.id] ?? "",
          task1TimeSpentSeconds: taskSeconds[task1Sub.id] ?? 0,
          task2EssayText: drafts[task2Sub.id] ?? "",
          task2TimeSpentSeconds: taskSeconds[task2Sub.id] ?? 0,
          testElapsedSeconds: elapsedSeconds,
          feedbackLanguage: isEn ? "en" : "vi",
        });
        setTest(completed);
        router.push(`/ielts-writing/tests/${completed.id}`);
      } else {
        const sub = activeSubmission;
        const graded = await ieltsWritingService.gradeSubmission(sub.id, {
          essayText: drafts[sub.id] ?? "",
          timeSpentSeconds: taskSeconds[sub.id] ?? 0,
          feedbackLanguage: isEn ? "en" : "vi",
        });
        router.push(`/ielts-writing/result/${graded.id}`);
      }
    } catch (err: unknown) {
      const apiMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        (isEn ? "Grading failed. Please try again." : "Không thể chấm bài lúc này. Vui lòng thử lại.");
      setErrorMsg(apiMsg);
    } finally {
      setSubmitting(false);
    }
  };

  const activeEssay = drafts[activeSubmission?.id] ?? "";
  const wordCount = useMemo(() => countEssayWords(activeEssay), [activeEssay]);
  const paragraphCount = useMemo(() => countEssayParagraphs(activeEssay), [activeEssay]);
  const minWords = activeSubmission?.prompt?.minWords ?? 150;
  const meetsMinWords = wordCount >= minWords;

  const remainingSeconds =
    test.timeLimitSeconds != null ? Math.max(0, test.timeLimitSeconds - elapsedSeconds) : null;
  const timerExpired = isStrict && remainingSeconds === 0 && test.status !== "GRADED";
  const timerUrgent = remainingSeconds !== null && remainingSeconds <= 60;
  const timerWarn = remainingSeconds !== null && remainingSeconds <= 300 && !timerUrgent;

  useEffect(() => {
    if (timerExpired && !autoExpireTriggeredRef.current) {
      autoExpireTriggeredRef.current = true;
      debouncedSave.flush();
      setConfirmOpen(true);
    }
  }, [timerExpired, debouncedSave]);

  const activeCoaching = activeSubmission?.prompt?.id
    ? coachingByPrompt[activeSubmission.prompt.id]
    : undefined;

  if (!activeSubmission) return null;

  return (
    <div className="min-h-screen flex flex-col bg-ink-50 dark:bg-slate-950 text-ink-900 dark:text-slate-100">
      {/* Top Exam Control Bar */}
      <header className="sticky top-0 z-30 border-b border-ink-200 dark:border-slate-800 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md px-4 sm:px-6 py-3">
        <div className="max-w-[1440px] mx-auto flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            <span className="rounded-lg bg-brand-100 dark:bg-emerald-950/70 px-2.5 py-1 text-xs font-extrabold text-brand-800 dark:text-emerald-200">
              {getModuleLabel(test.module, isEn)}
            </span>
            <span className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-xs font-bold ${
              isStrict
                ? "bg-coral-50 dark:bg-rose-950/60 text-coral-700 dark:text-rose-200 border border-coral-200 dark:border-rose-800"
                : "bg-ocean-50 dark:bg-sky-950/60 text-ocean-600 dark:text-sky-200 border border-ocean-100 dark:border-sky-800"
            }`}>
              <ShieldCheck className="h-3.5 w-3.5" />
              <span>{isStrict ? (isEn ? "Strict Exam" : "Phòng thi thật") : (isEn ? "Practice Mode" : "Chế độ Luyện tập")}</span>
            </span>

            {isFullTest && (
              <div className="inline-flex rounded-xl bg-ink-100 dark:bg-slate-800 p-0.5 ml-1">
                {test.submissions.map((sub, idx) => {
                  const wc = countEssayWords(drafts[sub.id] ?? "");
                  const isT1 = sub.prompt.taskType === "TASK_1";
                  return (
                    <button
                      key={sub.id}
                      type="button"
                      onClick={() => handleSwitchTask(idx)}
                      className={`rounded-lg px-3 py-1 text-xs font-bold transition-all cursor-pointer ${
                        activeTaskIdx === idx
                          ? "bg-white dark:bg-slate-700 text-brand-700 dark:text-emerald-300 shadow-2xs"
                          : "text-ink-600 dark:text-slate-300"
                      }`}
                    >
                      {isT1 ? "Task 1 (1/3)" : "Task 2 (2/3)"} · {wc}w
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            {/* Auto-save status */}
            <span className="text-[11px] font-semibold text-ink-500 dark:text-slate-400">
              {saveState === "saving"
                ? isEn ? "Saving..." : "Đang lưu..."
                : saveState === "saved"
                  ? isEn ? "Draft saved" : "Đã lưu tự động"
                  : saveState === "error"
                    ? isEn ? "Save failed" : "Lỗi lưu nháp"
                    : ""}
            </span>

            {/* Timer */}
            <div
              className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-extrabold tabular-nums ${
                timerUrgent
                  ? "border-rose-300 bg-rose-50 text-rose-700 animate-pulse"
                  : timerWarn
                    ? "border-amber-300 bg-amber-50 text-amber-800"
                    : "border-ink-200 dark:border-slate-700 bg-ink-50 dark:bg-slate-800 text-ink-800 dark:text-slate-100"
              }`}
            >
              <Clock className="h-3.5 w-3.5" />
              <span>
                {remainingSeconds !== null
                  ? formatCountdown(remainingSeconds)
                  : formatCountdown(elapsedSeconds)}
              </span>
              {!isStrict && (
                <button
                  type="button"
                  onClick={() => setTimerPaused((p) => !p)}
                  aria-label={timerPaused ? "Resume timer" : "Pause timer"}
                  className="ml-1 text-ink-500 hover:text-ink-900 dark:hover:text-white cursor-pointer"
                >
                  {timerPaused ? <Play className="h-3 w-3" /> : <Pause className="h-3 w-3" />}
                </button>
              )}
            </div>

            {!isStrict && (
              <button
                type="button"
                onClick={handleLoadCoaching}
                className="inline-flex items-center gap-1.5 rounded-xl border border-brand-200 dark:border-emerald-700 bg-brand-50 dark:bg-emerald-950/60 px-3 py-1.5 text-xs font-bold text-brand-700 dark:text-emerald-300 hover:bg-brand-100 cursor-pointer"
              >
                <Lightbulb className="h-3.5 w-3.5" />
                <span>{isEn ? "Outline & Vocab" : "Dàn ý & Từ vựng"}</span>
              </button>
            )}

            <button
              type="button"
              onClick={() => setConfirmOpen(true)}
              disabled={submitting}
              className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-60 px-4 py-2 text-xs font-extrabold text-white shadow-brand cursor-pointer"
            >
              {submitting ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Send className="h-3.5 w-3.5" />}
              <span>
                {submitting
                  ? isEn ? "Grading with Claude..." : "Đang chấm bài..."
                  : isFullTest
                    ? isEn ? "Submit Full Test" : "Nộp bài Full Test"
                    : isEn ? "Submit & Grade" : "Nộp bài & Chấm điểm"}
              </span>
            </button>
          </div>
        </div>
      </header>

      {errorMsg && (
        <div className="max-w-[1440px] mx-auto w-full px-4 sm:px-6 pt-3">
          <div className="flex items-center gap-2 rounded-xl border border-rose-200 bg-rose-50 dark:bg-rose-950/50 dark:border-rose-800 px-4 py-2.5 text-xs font-semibold text-rose-700 dark:text-rose-200">
            <AlertCircle className="h-4 w-4 shrink-0" />
            <span>{errorMsg}</span>
          </div>
        </div>
      )}

      {/* Split-Screen IELTS Writing Area */}
      <main className="max-w-[1440px] mx-auto w-full flex-1 px-4 sm:px-6 py-4 grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
        {/* Left Pane: Prompt + Visual / Bullet Points */}
        <section className="lg:col-span-6 space-y-3.5 lg:sticky lg:top-20 lg:max-h-[calc(100vh-6.5rem)] lg:overflow-y-auto pr-0.5">
          <div className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 sm:p-5 space-y-3 shadow-card">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <span className="rounded-md bg-ink-100 dark:bg-slate-800 px-2 py-0.5 text-[11px] font-extrabold text-ink-700 dark:text-slate-200">
                  {activeSubmission.prompt.taskType === "TASK_1" ? "Writing Task 1" : "Writing Task 2"}
                </span>
                <span className="text-[11px] font-bold text-brand-700 dark:text-emerald-300">
                  {getQuestionTypeLabel(activeSubmission.prompt.questionType, isEn)}
                </span>
              </div>
              <span className="text-[11px] font-bold text-ink-500 dark:text-slate-400">
                {isEn
                  ? `Recommended: ${activeSubmission.prompt.recommendedMinutes} mins · Min ${minWords} words`
                  : `Khuyến nghị: ${activeSubmission.prompt.recommendedMinutes} phút · Tối thiểu ${minWords} từ`}
              </span>
            </div>

            <h1 className="text-base font-extrabold text-ink-900 dark:text-white">
              {activeSubmission.prompt.title}
            </h1>

            <p className="text-sm leading-relaxed text-ink-800 dark:text-slate-200 whitespace-pre-wrap">
              {activeSubmission.prompt.promptText}
            </p>

            {activeSubmission.prompt.bulletPoints && activeSubmission.prompt.bulletPoints.length > 0 && (
              <div className="rounded-xl bg-ink-50 dark:bg-slate-800/70 border border-ink-200/70 dark:border-slate-700 p-3 space-y-1.5">
                <div className="flex items-center justify-between text-[11px] font-extrabold text-ink-600 dark:text-slate-300">
                  <span>{isEn ? "In your letter:" : "Thư cần đề cập đủ 3 ý:"}</span>
                  {activeSubmission.prompt.expectedTone && (
                    <span className="rounded bg-brand-100 dark:bg-emerald-950/70 px-1.5 py-0.5 text-brand-800 dark:text-emerald-200">
                      Tone: {activeSubmission.prompt.expectedTone}
                    </span>
                  )}
                </div>
                <ul className="list-disc pl-5 space-y-1 text-xs text-ink-800 dark:text-slate-200">
                  {activeSubmission.prompt.bulletPoints.map((b, i) => (
                    <li key={i}>{b}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>

          {(activeSubmission.prompt.imageUrl || activeSubmission.prompt.chartConfig) && (
            <Task1VisualRenderer
              imageUrl={activeSubmission.prompt.imageUrl}
              chartConfig={activeSubmission.prompt.chartConfig}
              title={activeSubmission.prompt.title}
            />
          )}

          {/* Collapsible Practice-mode Coaching Drawer */}
          {!isStrict && coachingOpen && (
            <div className="rounded-2xl border border-brand-200 dark:border-emerald-800/70 bg-brand-50/50 dark:bg-emerald-950/25 p-4 space-y-3">
              <div className="flex items-center gap-2 text-xs font-extrabold text-brand-800 dark:text-emerald-200">
                <Sparkles className="h-4 w-4" />
                <span>{isEn ? "Practice Helper (Outline & Key Vocabulary)" : "Gợi ý dàn ý & Từ vựng Band 8+"}</span>
              </div>
              {loadingCoaching && (
                <div className="flex items-center gap-2 text-xs text-ink-500">
                  <Loader2 className="h-4 w-4 animate-spin" />
                  <span>{isEn ? "Generating outline..." : "Đang tạo dàn ý & từ vựng..."}</span>
                </div>
              )}
              {activeCoaching && (
                <div className="space-y-3 text-xs">
                  <div className="space-y-1.5">
                    {activeCoaching.outlineSteps.map((step, i) => (
                      <div key={i} className="rounded-xl bg-white dark:bg-slate-900 p-2.5 border border-ink-200/70 dark:border-slate-700">
                        <div className="font-extrabold text-brand-700 dark:text-emerald-300">
                          {step.paragraph} — {step.purpose}
                        </div>
                        <ul className="list-disc pl-4 mt-1 text-ink-700 dark:text-slate-300 space-y-0.5">
                          {step.keyPoints.map((kp, k) => (
                            <li key={k}>{kp}</li>
                          ))}
                        </ul>
                      </div>
                    ))}
                  </div>
                  {activeCoaching.keyVocabulary.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      {activeCoaching.keyVocabulary.map((v) => (
                        <span
                          key={v.term}
                          title={`${v.meaning} — ${v.example}`}
                          className="rounded-lg bg-white dark:bg-slate-900 border border-brand-200 dark:border-emerald-800 px-2 py-1 text-[11px]"
                        >
                          <strong className="text-brand-800 dark:text-emerald-200">{v.term}</strong>{" "}
                          <span className="text-ink-500">({v.cefr}): {v.meaning}</span>
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
          )}
        </section>

        {/* Right Pane: Essay Editor */}
        <section className="lg:col-span-6 flex flex-col rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 shadow-card overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-ink-100 dark:border-slate-800 px-4 py-3 bg-ink-50/60 dark:bg-slate-800/40">
            <div className="flex items-center gap-2 text-xs font-extrabold text-ink-700 dark:text-slate-200">
              <FileText className="h-4 w-4 text-brand-600" />
              <span>
                {activeSubmission.prompt.taskType === "TASK_1"
                  ? isEn ? "Your Task 1 Answer" : "Bài làm Task 1 của bạn"
                  : isEn ? "Your Task 2 Essay" : "Bài làm Task 2 của bạn"}
              </span>
            </div>

            <div className="flex items-center gap-3 text-xs font-bold tabular-nums">
              <span className="text-ink-500 dark:text-slate-400">
                {paragraphCount} {isEn ? "paragraphs" : "đoạn"}
              </span>
              <span
                className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 ${
                  meetsMinWords
                    ? "bg-emerald-100 dark:bg-emerald-950/70 text-emerald-800 dark:text-emerald-200"
                    : "bg-amber-100 dark:bg-amber-950/70 text-amber-800 dark:text-amber-200"
                }`}
              >
                {meetsMinWords && <CheckCircle2 className="h-3 w-3" />}
                <span>
                  {wordCount} / {minWords} {isEn ? "words" : "từ"}
                </span>
              </span>
            </div>
          </div>

          <textarea
            value={activeEssay}
            readOnly={test.status === "GRADED" || (timerExpired && activeEssay.trim().length > 0)}
            onChange={(e) => handleEssayChange(activeSubmission.id, e.target.value)}
            spellCheck={!isStrict}
            autoCorrect={isStrict ? "off" : "on"}
            autoCapitalize="sentences"
            placeholder={
              isEn
                ? `Write your IELTS ${activeSubmission.prompt.taskType === "TASK_1" ? "Task 1" : "Task 2"} response here...`
                : `Nhập bài viết IELTS ${activeSubmission.prompt.taskType === "TASK_1" ? "Task 1" : "Task 2"} của bạn tại đây...`
            }
            className="w-full min-h-[520px] lg:min-h-[620px] resize-y bg-transparent p-4 sm:p-5 text-sm leading-7 text-ink-900 dark:text-slate-100 focus:outline-none font-normal"
          />

          <div className="border-t border-ink-100 dark:border-slate-800 px-4 py-2.5 text-[11px] text-ink-500 dark:text-slate-400 flex items-center justify-between">
            <span>
              {isStrict
                ? isEn
                  ? "Strict Exam: spellcheck disabled to simulate official IELTS computer test."
                  : "Phòng thi thật: tắt kiểm tra chính tả trình duyệt giống bài thi IELTS trên máy."
                : isEn
                  ? "Practice Mode: auto-saved continuously."
                  : "Chế độ Luyện tập: tự động lưu bài nháp liên tục."}
            </span>
            <span className="inline-flex items-center gap-1 font-semibold">
              <BookOpen className="h-3 w-3" />
              US &amp; UK English accepted
            </span>
          </div>
        </section>
      </main>

      {/* Submit Confirmation Modal */}
      {confirmOpen && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center p-4"
          onClick={() => setConfirmOpen(false)}
        >
          <div
            className="w-full max-w-md rounded-2xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-900 p-5 space-y-4 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-base font-extrabold text-ink-900 dark:text-white">
              {isEn ? "Submit for Official IELTS Grading?" : "Xác nhận nộp bài chấm điểm IELTS?"}
            </h2>
            <div className="space-y-2 text-xs text-ink-600 dark:text-slate-300">
              {test.submissions.map((sub) => {
                const wc = countEssayWords(drafts[sub.id] ?? "");
                const under = wc < sub.prompt.minWords;
                return (
                  <div
                    key={sub.id}
                    className="flex items-center justify-between rounded-xl bg-ink-50 dark:bg-slate-800 px-3 py-2"
                  >
                    <span className="font-bold">
                      {sub.prompt.taskType === "TASK_1" ? "Task 1" : "Task 2"}
                    </span>
                    <span className={under ? "font-bold text-amber-600" : "font-bold text-emerald-600"}>
                      {wc} / {sub.prompt.minWords} {isEn ? "words" : "từ"}
                      {under ? (isEn ? " (under minimum)" : " (chưa đủ số từ tối thiểu)") : ""}
                    </span>
                  </div>
                );
              })}
              {test.submissions.some((s) => !(drafts[s.id] ?? "").trim()) && (
                <div className="rounded-xl border border-rose-200 dark:border-rose-800/70 bg-rose-50 dark:bg-rose-950/40 px-3 py-2 text-[11px] font-semibold text-rose-700 dark:text-rose-200 flex items-center gap-1.5">
                  <AlertCircle className="h-3.5 w-3.5 shrink-0" />
                  <span>
                    {isEn
                      ? "Please write a response for every task before submitting."
                      : "Vui lòng nhập nội dung cho tất cả các Task trước khi nộp bài."}
                  </span>
                </div>
              )}
              <p className="text-[11px] text-ink-500 dark:text-slate-400 pt-1">
                {isEn
                  ? "Your essay will be pre-analyzed by LanguageTool and graded once by Claude against the May 2023 IELTS Band Descriptors."
                  : "Hệ thống sẽ phân tích ngữ pháp/từ vựng bằng LanguageTool và chấm 1 lần duy nhất bằng Claude theo tiêu chuẩn IELTS 2023."}
              </p>
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmOpen(false)}
                className="rounded-xl border border-ink-200 dark:border-slate-700 px-3.5 py-2 text-xs font-bold cursor-pointer"
              >
                {isEn ? "Keep Writing" : "Viết tiếp"}
              </button>
              <button
                type="button"
                disabled={submitting || test.submissions.some((s) => !(drafts[s.id] ?? "").trim())}
                onClick={handleConfirmSubmit}
                className="rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-50 disabled:cursor-not-allowed px-4 py-2 text-xs font-extrabold text-white cursor-pointer"
              >
                {isEn ? "Confirm & Grade" : "Nộp bài ngay"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
