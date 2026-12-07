"use client";

import React, { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AlertCircle,
  BarChart3,
  Clock,
  GraduationCap,
  History,
  Layers,
  Loader2,
  Menu,
  Play,
  Plus,
  Search,
  ShieldCheck,
  Sparkles,
  X,
} from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUserSettings } from "@/features/settings/hooks/useUserSettings";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import { ieltsWritingService } from "@/features/ielts-writing/services/ieltsWritingService";
import { CustomPromptModal } from "@/features/ielts-writing/components/CustomPromptModal";
import { IeltsAnalyticsPanel } from "@/features/ielts-writing/components/IeltsAnalyticsPanel";
import type {
  IeltsAnalytics,
  IeltsModule,
  IeltsPracticeMode,
  IeltsPrompt,
  IeltsQuestionType,
  IeltsSubmissionSummary,
  IeltsTaskType,
} from "@/features/ielts-writing/types";
import {
  formatBand,
  getBandBadgeTone,
  getModuleLabel,
  getQuestionTypeLabel,
  getQuestionTypesFor,
} from "@/features/ielts-writing/utils/ieltsFormatting";

export default function IeltsWritingHubPage() {
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { settings } = useUserSettings();
  const { openMobileMenu } = useUI();
  const router = useRouter();

  const isEn = settings.uiLanguage === "en";

  const [activeTab, setActiveTab] = useState<"prompts" | "history" | "analytics">("prompts");
  const [moduleFilter, setModuleFilter] = useState<IeltsModule>("ACADEMIC");
  const [taskFilter, setTaskFilter] = useState<IeltsTaskType | "ALL">("ALL");
  const [questionFilter, setQuestionFilter] = useState<IeltsQuestionType | "ALL">("ALL");
  const [search, setSearch] = useState("");
  const [practiceMode, setPracticeMode] = useState<IeltsPracticeMode>("PRACTICE");

  const [prompts, setPrompts] = useState<IeltsPrompt[]>([]);
  const [loadingPrompts, setLoadingPrompts] = useState(true);
  const [history, setHistory] = useState<IeltsSubmissionSummary[]>([]);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [analytics, setAnalytics] = useState<IeltsAnalytics | null>(null);

  const [startingPromptId, setStartingPromptId] = useState<string | null>(null);
  const [customModalOpen, setCustomModalOpen] = useState(false);
  const [fullTestModalOpen, setFullTestModalOpen] = useState(false);
  const [fullTestModule, setFullTestModule] = useState<IeltsModule>("ACADEMIC");
  const [fullTestMode, setFullTestMode] = useState<IeltsPracticeMode>("STRICT_EXAM");
  const [fullTestT1Prompts, setFullTestT1Prompts] = useState<IeltsPrompt[]>([]);
  const [fullTestT2Prompts, setFullTestT2Prompts] = useState<IeltsPrompt[]>([]);
  const [selectedT1Id, setSelectedT1Id] = useState<string>("");
  const [selectedT2Id, setSelectedT2Id] = useState<string>("");
  const [startingFullTest, setStartingFullTest] = useState(false);

  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!isAuthLoading && !isAuthenticated) {
      router.push("/login");
    }
  }, [isAuthenticated, isAuthLoading, router]);

  const loadPrompts = useCallback(async () => {
    if (!isAuthenticated) return;
    setLoadingPrompts(true);
    try {
      const res = await ieltsWritingService.listPrompts({
        module: moduleFilter,
        taskType: taskFilter === "ALL" ? undefined : taskFilter,
        questionType: questionFilter === "ALL" ? undefined : questionFilter,
        search: search.trim() || undefined,
        page: 0,
        size: 30,
      });
      setPrompts(res.content ?? []);
    } catch {
      setError(isEn ? "Failed to load IELTS prompts." : "Không thể tải danh sách đề IELTS.");
    } finally {
      setLoadingPrompts(false);
    }
  }, [isAuthenticated, isEn, moduleFilter, questionFilter, search, taskFilter]);

  const loadAnalytics = useCallback(async () => {
    if (!isAuthenticated) return;
    try {
      const data = await ieltsWritingService.getAnalytics();
      setAnalytics(data);
    } catch {
      // non-blocking
    }
  }, [isAuthenticated]);

  const loadHistory = useCallback(async () => {
    if (!isAuthenticated) return;
    setLoadingHistory(true);
    try {
      const res = await ieltsWritingService.listSubmissions({ page: 0, size: 20 });
      setHistory(res.content ?? []);
    } finally {
      setLoadingHistory(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    loadPrompts();
  }, [loadPrompts]);

  useEffect(() => {
    loadAnalytics();
  }, [loadAnalytics]);

  useEffect(() => {
    if (activeTab === "history") {
      loadHistory();
    }
  }, [activeTab, loadHistory]);

  // Populate Full Test modal prompt selectors when opened or module changes
  useEffect(() => {
    if (!fullTestModalOpen || !isAuthenticated) return;
    let cancelled = false;
    Promise.all([
      ieltsWritingService.listPrompts({ module: fullTestModule, taskType: "TASK_1", page: 0, size: 20 }),
      ieltsWritingService.listPrompts({ taskType: "TASK_2", page: 0, size: 20 }),
    ]).then(([t1, t2]) => {
      if (cancelled) return;
      const list1 = t1.content ?? [];
      const list2 = t2.content ?? [];
      setFullTestT1Prompts(list1);
      setFullTestT2Prompts(list2);
      setSelectedT1Id(list1[0]?.id ?? "");
      setSelectedT2Id(list2[0]?.id ?? "");
    }).catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [fullTestModalOpen, fullTestModule, isAuthenticated]);

  const handleStartSingleTask = async (prompt: IeltsPrompt, modeOverride?: IeltsPracticeMode) => {
    setStartingPromptId(prompt.id);
    setError(null);
    try {
      const test = await ieltsWritingService.startTest({
        module: prompt.module,
        testMode: "SINGLE_TASK",
        practiceMode: modeOverride ?? practiceMode,
        promptId: prompt.id,
        feedbackLanguage: settings.uiLanguage,
      });
      router.push(`/ielts-writing/workspace/${test.id}`);
    } catch {
      setError(isEn ? "Failed to start writing session." : "Không thể bắt đầu phiên luyện viết.");
    } finally {
      setStartingPromptId(null);
    }
  };

  const handleStartFullTest = async () => {
    setStartingFullTest(true);
    setError(null);
    try {
      const test = await ieltsWritingService.startTest({
        module: fullTestModule,
        testMode: "FULL_TEST",
        practiceMode: fullTestMode,
        task1PromptId: selectedT1Id || undefined,
        task2PromptId: selectedT2Id || undefined,
        feedbackLanguage: settings.uiLanguage,
      });
      setFullTestModalOpen(false);
      router.push(`/ielts-writing/workspace/${test.id}`);
    } catch {
      setError(isEn ? "Failed to start Full Test." : "Không thể khởi tạo Full Test 60 phút.");
    } finally {
      setStartingFullTest(false);
    }
  };

  const filterQuestionOptions: IeltsQuestionType[] =
    taskFilter === "ALL"
      ? [
          ...getQuestionTypesFor(moduleFilter, "TASK_1"),
          ...getQuestionTypesFor(moduleFilter, "TASK_2"),
        ]
      : getQuestionTypesFor(moduleFilter, taskFilter);

  const quota = analytics?.quota;

  return (
    <div className="min-h-screen bg-ink-50 dark:bg-slate-950 text-ink-900 dark:text-slate-100 flex flex-col">
      {/* Top Sticky Header */}
      <header className="sticky top-0 z-40 border-b border-brand-100/80 dark:border-slate-800 bg-white/90 dark:bg-slate-900/95 backdrop-blur-md px-4 md:px-8 py-3 flex items-center justify-between shadow-2xs">
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={openMobileMenu}
            aria-label="Open menu"
            className="lg:hidden p-2 hover:bg-brand-50 dark:hover:bg-slate-800 rounded-xl text-ink-600 dark:text-slate-300 cursor-pointer"
          >
            <Menu size={22} />
          </button>

          <div className="flex items-center gap-2.5">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-brand-100 dark:bg-emerald-950/70 text-brand-700 dark:text-emerald-300">
              <GraduationCap className="h-5 w-5" />
            </span>
            <div>
              <h1 className="text-base font-black text-ink-900 dark:text-white leading-tight">
                IELTS Writing Studio
              </h1>
              <p className="text-[11px] text-ink-500 dark:text-slate-400 hidden sm:block">
                {isEn
                  ? "Official May 2023 Rubric · LanguageTool NLP + Claude Calibration"
                  : "Chấm chuẩn IELTS 2023 · LanguageTool NLP + Claude Band Calibration"}
              </p>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-3">
          {quota && (
            <span className="hidden sm:inline-flex items-center gap-1.5 rounded-full border border-brand-200 dark:border-emerald-800 bg-brand-50 dark:bg-emerald-950/60 px-3 py-1 text-[11px] font-extrabold text-brand-800 dark:text-emerald-200 tabular-nums">
              <Sparkles className="h-3 w-3" />
              {quota.unlimited
                ? isEn ? `Today: ${quota.usedToday} / ∞` : `Hôm nay: ${quota.usedToday} / ∞`
                : isEn
                  ? `Quota: ${quota.remainingToday}/${quota.dailyLimit} left`
                  : `Còn ${quota.remainingToday}/${quota.dailyLimit} lượt chấm hôm nay`}
            </span>
          )}
          <UserMenu />
        </div>
      </header>

      <main className="mx-auto w-full max-w-[1280px] flex-1 px-4 py-5 sm:px-6 space-y-5">
        {/* Action Hero Strip */}
        <div className="rounded-2xl border border-brand-200/80 dark:border-emerald-800/60 bg-gradient-to-r from-brand-50 via-white to-ocean-50 dark:from-emerald-950/40 dark:via-slate-900 dark:to-sky-950/30 p-5 flex flex-wrap items-center justify-between gap-4 shadow-card">
          <div className="space-y-1 max-w-2xl">
            <div className="text-xs font-extrabold uppercase tracking-wider text-brand-700 dark:text-emerald-300">
              Academic &amp; General Training · Task 1 &amp; Task 2
            </div>
            <h2 className="text-lg sm:text-xl font-black text-ink-900 dark:text-white">
              {isEn
                ? "Practice individual tasks or take a timed 60-minute Full Mock Test"
                : "Luyện từng Task lẻ hoặc thi thử Full Test 60 phút tính điểm 1/3 + 2/3"}
            </h2>
            <p className="text-xs text-ink-600 dark:text-slate-300">
              {isEn
                ? "Strict Band-Cap validation checks overview, data accuracy, bullet points, mechanical linkers, and error-free sentence ratio."
                : "Áp dụng chuẩn Band-Cap IELTS May 2023 (Overview, số liệu, 3 bullet points, từ nối máy móc, tỷ lệ câu sạch lỗi)."}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={() => setCustomModalOpen(true)}
              className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3.5 py-2.5 text-xs font-extrabold text-ink-800 dark:text-slate-100 hover:bg-ink-50 cursor-pointer"
            >
              <Plus className="h-4 w-4 text-brand-600" />
              <span>{isEn ? "Custom Prompt + Chart" : "Tự nhập đề / Tải biểu đồ"}</span>
            </button>
            <button
              type="button"
              onClick={() => setFullTestModalOpen(true)}
              className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 hover:bg-brand-700 px-4 py-2.5 text-xs font-extrabold text-white shadow-brand cursor-pointer"
            >
              <Clock className="h-4 w-4" />
              <span>{isEn ? "Start Full Test (60m)" : "Thi Full Test (60 phút)"}</span>
            </button>
          </div>
        </div>

        {/* Main Navigation Tabs */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="inline-flex rounded-xl bg-ink-100 dark:bg-slate-800 p-1">
            {(
              [
                ["prompts", Layers, isEn ? "Prompt Bank" : "Ngân hàng đề"],
                ["history", History, isEn ? "Submissions & Revisions" : "Lịch sử & Sửa bài"],
                ["analytics", BarChart3, isEn ? "Band Progress" : "Biểu đồ tiến bộ"],
              ] as const
            ).map(([key, Icon, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => setActiveTab(key)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-bold transition-all cursor-pointer ${
                  activeTab === key
                    ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-2xs"
                    : "text-ink-600 dark:text-slate-300"
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                <span>{label}</span>
              </button>
            ))}
          </div>

          {activeTab === "prompts" && (
            <div className="inline-flex items-center gap-1 rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-900 p-1">
              <button
                type="button"
                onClick={() => setPracticeMode("PRACTICE")}
                className={`rounded-lg px-3 py-1 text-xs font-bold cursor-pointer ${
                  practiceMode === "PRACTICE"
                    ? "bg-brand-100 dark:bg-emerald-950/70 text-brand-800 dark:text-emerald-200"
                    : "text-ink-500"
                }`}
              >
                {isEn ? "Practice Mode" : "Luyện tập (có gợi ý)"}
              </button>
              <button
                type="button"
                onClick={() => setPracticeMode("STRICT_EXAM")}
                className={`inline-flex items-center gap-1 rounded-lg px-3 py-1 text-xs font-bold cursor-pointer ${
                  practiceMode === "STRICT_EXAM"
                    ? "bg-coral-100 dark:bg-rose-950/70 text-coral-700 dark:text-rose-200"
                    : "text-ink-500"
                }`}
              >
                <ShieldCheck className="h-3 w-3" />
                <span>{isEn ? "Strict Exam" : "Phòng thi thật"}</span>
              </button>
            </div>
          )}
        </div>

        {error && (
          <div className="flex items-center gap-2 rounded-xl border border-rose-200 bg-rose-50 dark:bg-rose-950/40 px-4 py-2.5 text-xs font-semibold text-rose-700">
            <AlertCircle className="h-4 w-4 shrink-0" />
            <span>{error}</span>
          </div>
        )}

        {/* TAB 1: PROMPT BANK */}
        {activeTab === "prompts" && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-2.5 rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-3.5">
              <div className="inline-flex rounded-xl bg-ink-100 dark:bg-slate-800 p-0.5">
                {(["ACADEMIC", "GENERAL_TRAINING"] as const).map((m) => (
                  <button
                    key={m}
                    type="button"
                    onClick={() => {
                      setModuleFilter(m);
                      setQuestionFilter("ALL");
                    }}
                    className={`rounded-lg px-3 py-1.5 text-xs font-bold cursor-pointer ${
                      moduleFilter === m
                        ? "bg-white dark:bg-slate-700 text-brand-700 dark:text-emerald-300 shadow-2xs"
                        : "text-ink-600 dark:text-slate-300"
                    }`}
                  >
                    {getModuleLabel(m, isEn)}
                  </button>
                ))}
              </div>

              <div className="inline-flex rounded-xl bg-ink-100 dark:bg-slate-800 p-0.5">
                {(["ALL", "TASK_1", "TASK_2"] as const).map((t) => (
                  <button
                    key={t}
                    type="button"
                    onClick={() => {
                      setTaskFilter(t);
                      setQuestionFilter("ALL");
                    }}
                    className={`rounded-lg px-3 py-1.5 text-xs font-bold cursor-pointer ${
                      taskFilter === t
                        ? "bg-white dark:bg-slate-700 text-brand-700 dark:text-emerald-300 shadow-2xs"
                        : "text-ink-600 dark:text-slate-300"
                    }`}
                  >
                    {t === "ALL" ? (isEn ? "All Tasks" : "Tất cả") : t === "TASK_1" ? "Task 1" : "Task 2"}
                  </button>
                ))}
              </div>

              <select
                value={questionFilter}
                onChange={(e) => setQuestionFilter(e.target.value as IeltsQuestionType | "ALL")}
                className="rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-1.5 text-xs font-bold"
              >
                <option value="ALL">{isEn ? "All Question Types" : "Tất cả dạng bài"}</option>
                {filterQuestionOptions.map((qt) => (
                  <option key={qt} value={qt}>
                    {getQuestionTypeLabel(qt, isEn)}
                  </option>
                ))}
              </select>

              <div className="relative flex-1 min-w-[200px]">
                <Search className="h-3.5 w-3.5 text-ink-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder={isEn ? "Search topic or prompt..." : "Tìm theo chủ đề hoặc từ khóa..."}
                  className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-ink-50/60 dark:bg-slate-800 pl-8 pr-3 py-1.5 text-xs"
                />
              </div>
            </div>

            {loadingPrompts ? (
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 animate-pulse">
                {[1, 2, 3, 4, 5, 6].map((n) => (
                  <div key={n} className="h-44 rounded-2xl bg-ink-100 dark:bg-slate-800" />
                ))}
              </div>
            ) : prompts.length === 0 ? (
              <div className="rounded-2xl border border-dashed border-ink-300 dark:border-slate-700 p-8 text-center text-sm text-ink-500">
                {isEn ? "No matching prompts found." : "Không tìm thấy đề bài phù hợp."}
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
                {prompts.map((p) => (
                  <div
                    key={p.id}
                    className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 flex flex-col justify-between gap-3 shadow-2xs hover:shadow-card-hover transition-all"
                  >
                    <div className="space-y-2">
                      <div className="flex flex-wrap items-center justify-between gap-1.5">
                        <span className="rounded-md bg-brand-50 dark:bg-emerald-950/60 px-2 py-0.5 text-[10px] font-extrabold text-brand-700 dark:text-emerald-300">
                          {p.taskType === "TASK_1" ? "Task 1" : "Task 2"} · {getQuestionTypeLabel(p.questionType, isEn)}
                        </span>
                        {p.source === "USER_CUSTOM" && (
                          <span className="rounded-md bg-plum-100 dark:bg-purple-950/60 px-2 py-0.5 text-[10px] font-bold text-plum-600 dark:text-purple-200">
                            Custom
                          </span>
                        )}
                      </div>

                      <h3 className="text-sm font-extrabold text-ink-900 dark:text-white line-clamp-2">
                        {p.title}
                      </h3>

                      <p className="text-xs text-ink-600 dark:text-slate-300 line-clamp-3 leading-relaxed">
                        {p.promptText}
                      </p>
                    </div>

                    <div className="flex items-center justify-between gap-2 pt-2 border-t border-ink-100 dark:border-slate-800">
                      <span className="text-[11px] font-semibold text-ink-500 dark:text-slate-400">
                        {p.minWords}+ {isEn ? "words" : "từ"} · {p.recommendedMinutes}m
                      </span>
                      <button
                        type="button"
                        onClick={() => handleStartSingleTask(p)}
                        disabled={startingPromptId === p.id}
                        className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-60 px-3 py-1.5 text-xs font-extrabold text-white cursor-pointer"
                      >
                        {startingPromptId === p.id ? (
                          <Loader2 className="h-3.5 w-3.5 animate-spin" />
                        ) : (
                          <Play className="h-3.5 w-3.5" />
                        )}
                        <span>{isEn ? "Write Now" : "Làm bài"}</span>
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* TAB 2: SUBMISSIONS & REVISIONS HISTORY */}
        {activeTab === "history" && (
          <div className="space-y-3">
            {loadingHistory ? (
              <div className="p-8 text-center text-sm text-ink-500">
                {isEn ? "Loading history..." : "Đang tải lịch sử..."}
              </div>
            ) : history.length === 0 ? (
              <div className="rounded-2xl border border-dashed border-ink-300 dark:border-slate-700 p-8 text-center text-sm text-ink-500">
                {isEn ? "No IELTS Writing submissions yet." : "Bạn chưa nộp bài IELTS Writing nào."}
              </div>
            ) : (
              history.map((s) => {
                const tone = getBandBadgeTone(s.overallBand);
                return (
                  <div
                    key={s.id}
                    onClick={() => {
                      if (s.status === "GRADED") {
                        router.push(`/ielts-writing/result/${s.id}`);
                      } else if (s.testId) {
                        router.push(`/ielts-writing/workspace/${s.testId}`);
                      } else {
                        router.push(`/ielts-writing/workspace/submission-${s.id}`);
                      }
                    }}
                    className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 flex flex-wrap items-center justify-between gap-3 hover:border-brand-300 dark:hover:border-emerald-700 cursor-pointer transition-all"
                  >
                    <div className="space-y-1 min-w-[220px] flex-1">
                      <div className="flex flex-wrap items-center gap-1.5 text-[11px] font-bold">
                        <span className="rounded bg-ink-100 dark:bg-slate-800 px-2 py-0.5">
                          {getModuleLabel(s.module, isEn)} · {s.taskType === "TASK_1" ? "Task 1" : "Task 2"}
                        </span>
                        <span className="rounded bg-brand-50 dark:bg-emerald-950/60 px-2 py-0.5 text-brand-700 dark:text-emerald-300">
                          v{s.revisionNumber}
                        </span>
                        <span className="text-ink-500">{s.wordCount} {isEn ? "words" : "từ"}</span>
                      </div>
                      <div className="text-sm font-extrabold text-ink-900 dark:text-white">
                        {s.promptTitle}
                      </div>
                    </div>

                    <div className="flex items-center gap-2">
                      {s.status === "GRADED" ? (
                        <>
                          <div className="hidden sm:flex items-center gap-1.5 text-[11px] font-bold text-ink-500">
                            <span>TA/TR {s.taTrBand}</span> ·
                            <span>CC {s.ccBand}</span> ·
                            <span>LR {s.lrBand}</span> ·
                            <span>GRA {s.graBand}</span>
                          </div>
                          <span className={`rounded-full border px-3 py-1 text-sm font-black tabular-nums ${tone.badge}`}>
                            {formatBand(s.overallBand)}
                          </span>
                        </>
                      ) : (
                        <span className="rounded-full bg-amber-100 dark:bg-amber-950/60 px-3 py-1 text-xs font-bold text-amber-800 dark:text-amber-200">
                          {s.status === "DRAFT" ? (isEn ? "Resume Draft" : "Tiếp tục viết") : s.status}
                        </span>
                      )}
                    </div>
                  </div>
                );
              })
            )}
          </div>
        )}

        {/* TAB 3: ANALYTICS */}
        {activeTab === "analytics" && (
          <IeltsAnalyticsPanel analytics={analytics} isEn={isEn} />
        )}
      </main>

      {/* Custom Prompt Modal */}
      <CustomPromptModal
        open={customModalOpen}
        isEn={isEn}
        onClose={() => setCustomModalOpen(false)}
        onCreatedAndStart={(prompt, mode) => {
          setCustomModalOpen(false);
          void handleStartSingleTask(prompt, mode);
        }}
      />

      {/* Full Test 60m Modal */}
      {fullTestModalOpen && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center p-4"
          onClick={() => setFullTestModalOpen(false)}
        >
          <div
            className="w-full max-w-lg rounded-2xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-900 p-5 sm:p-6 space-y-4 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-ink-100 dark:border-slate-800 pb-3">
              <h2 className="text-base font-extrabold text-ink-900 dark:text-white">
                {isEn ? "Start 60-Minute Full Writing Test" : "Bắt đầu bài thi Full Test (60 phút)"}
              </h2>
              <button
                type="button"
                onClick={() => setFullTestModalOpen(false)}
                className="p-1.5 rounded-lg hover:bg-ink-100 dark:hover:bg-slate-800 cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-bold text-ink-600 dark:text-slate-300 mb-1">Module</label>
                  <select
                    value={fullTestModule}
                    onChange={(e) => setFullTestModule(e.target.value as IeltsModule)}
                    className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 font-bold"
                  >
                    <option value="ACADEMIC">Academic</option>
                    <option value="GENERAL_TRAINING">General Training</option>
                  </select>
                </div>
                <div>
                  <label className="block font-bold text-ink-600 dark:text-slate-300 mb-1">
                    {isEn ? "Mode" : "Chế độ"}
                  </label>
                  <select
                    value={fullTestMode}
                    onChange={(e) => setFullTestMode(e.target.value as IeltsPracticeMode)}
                    className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 font-bold"
                  >
                    <option value="STRICT_EXAM">{isEn ? "Strict Exam (60:00 countdown)" : "Phòng thi thật (đếm ngược 60p)"}</option>
                    <option value="PRACTICE">{isEn ? "Practice Mode" : "Luyện tập (có dàn ý gợi ý)"}</option>
                  </select>
                </div>
              </div>

              <div>
                <label className="block font-bold text-ink-600 dark:text-slate-300 mb-1">
                  Task 1 Prompt (Weight 1/3)
                </label>
                <select
                  value={selectedT1Id}
                  onChange={(e) => setSelectedT1Id(e.target.value)}
                  className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2"
                >
                  {fullTestT1Prompts.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.title}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block font-bold text-ink-600 dark:text-slate-300 mb-1">
                  Task 2 Prompt (Weight 2/3)
                </label>
                <select
                  value={selectedT2Id}
                  onChange={(e) => setSelectedT2Id(e.target.value)}
                  className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2"
                >
                  {fullTestT2Prompts.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.title}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setFullTestModalOpen(false)}
                className="rounded-xl border border-ink-200 dark:border-slate-700 px-4 py-2 text-xs font-bold cursor-pointer"
              >
                {isEn ? "Cancel" : "Hủy"}
              </button>
              <button
                type="button"
                onClick={handleStartFullTest}
                disabled={startingFullTest}
                className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-60 px-4 py-2 text-xs font-extrabold text-white cursor-pointer"
              >
                {startingFullTest ? <Loader2 className="h-4 w-4 animate-spin" /> : <Play className="h-4 w-4" />}
                <span>{isEn ? "Enter Exam Room" : "Vào phòng thi"}</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
