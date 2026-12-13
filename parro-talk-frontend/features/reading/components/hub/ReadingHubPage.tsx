"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import {
  BookOpen,
  BookOpenCheck,
  Clock,
  FileText,
  FolderOpen,
  Gauge,
  GraduationCap,
  History,
  Layers,
  Loader2,
  Menu,
  Play,
  PlusCircle,
  RotateCcw,
  Search,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import ConfirmationModal from "@/components/ui/ConfirmationModal";
import { readingService } from "../../services/readingService";
import type {
  ReadingCategoryCountDto,
  ReadingSessionSummaryDto,
  ReadingStructureVerificationDto,
  ReadingTestSummaryDto,
  ReadingTestType,
} from "../../types/reading";
import {
  QUESTION_TYPE_LABELS,
  formatAnswerSourceLabel,
  formatClockSeconds,
  formatQuestionTypeLabel,
  formatTestTypeLabel,
} from "../../utils/questionLabels";
import { StartReadingModal, type StartReadingTarget } from "./StartReadingModal";
import { ResumeOrRestartSessionModal } from "./ResumeOrRestartSessionModal";
import { ReadingStructureConfirmCard } from "../upload/ReadingStructureConfirmCard";
import { ReadingCategoryBar } from "./ReadingCategoryBar";
import { ReadingPaginationBar } from "./ReadingPaginationBar";

type HubTab = "CATALOG" | "MY_TESTS" | "HISTORY";

const CATALOG_PAGE_SIZE = 12;
const MY_TESTS_PAGE_SIZE = 12;
const HISTORY_PAGE_SIZE = 10;
const CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"] as const;

function parseTabParam(raw: string | null): HubTab {
  if (raw === "MY_TESTS" || raw === "HISTORY") return raw;
  return "CATALOG";
}

function parseTestTypeParam(raw: string | null): "" | ReadingTestType {
  if (raw === "ACADEMIC" || raw === "GENERAL_TRAINING") return raw;
  return "";
}

function parsePassageCountParam(raw: string | null): "" | "1" | "2" | "3" {
  if (raw === "1" || raw === "2" || raw === "3") return raw;
  return "";
}

function parseCefrParam(raw: string | null): string {
  if (!raw) return "";
  const normalized = raw.trim().toUpperCase();
  return (CEFR_LEVELS as readonly string[]).includes(normalized) ? normalized : "";
}

function parsePageParam(raw: string | null): number {
  const num = Number(raw);
  if (Number.isInteger(num) && num >= 1) return num - 1;
  return 0;
}

function getCefrBadgeClasses(level: string, active = false): string {
  const upper = level.toUpperCase();
  if (active) {
    if (upper === "A1" || upper === "A2") {
      return "bg-emerald-600 text-white border-emerald-600 shadow-sm";
    }
    if (upper === "B1" || upper === "B2") {
      return "bg-sky-600 text-white border-sky-600 shadow-sm";
    }
    return "bg-violet-600 text-white border-violet-600 shadow-sm";
  }

  if (upper === "A1" || upper === "A2") {
    return "bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border-emerald-200 dark:border-emerald-800/80";
  }
  if (upper === "B1" || upper === "B2") {
    return "bg-sky-50 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border-sky-200 dark:border-sky-800/80";
  }
  return "bg-violet-50 dark:bg-violet-950/60 text-violet-700 dark:text-violet-300 border-violet-200 dark:border-violet-800/80";
}

export function ReadingHubPage() {
  const { isAuthenticated } = useAuth();
  const { openMobileMenu } = useUI();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const initialTab = parseTabParam(searchParams.get("tab"));
  const initialPage = parsePageParam(searchParams.get("page"));
  const initialSearch = searchParams.get("search") ?? "";

  const [activeTab, setActiveTab] = useState<HubTab>(initialTab);
  const [search, setSearch] = useState(initialSearch);
  const [debouncedSearch, setDebouncedSearch] = useState(initialSearch);
  const [testTypeFilter, setTestTypeFilter] = useState<"" | ReadingTestType>(() =>
    parseTestTypeParam(searchParams.get("testType"))
  );
  const [categoryFilter, setCategoryFilter] = useState<string>(
    () => searchParams.get("category") ?? ""
  );
  const [cefrFilter, setCefrFilter] = useState<string>(() =>
    parseCefrParam(searchParams.get("cefrLevel"))
  );
  const [passageCountFilter, setPassageCountFilter] = useState<"" | "1" | "2" | "3">(() =>
    parsePassageCountParam(searchParams.get("passageCount"))
  );
  const [questionTypeFilter, setQuestionTypeFilter] = useState<string>(
    () => searchParams.get("questionType") ?? ""
  );

  const [catalogPage, setCatalogPage] = useState<number>(initialTab === "CATALOG" ? initialPage : 0);
  const [myTestsPage, setMyTestsPage] = useState<number>(initialTab === "MY_TESTS" ? initialPage : 0);
  const [historyPage, setHistoryPage] = useState<number>(initialTab === "HISTORY" ? initialPage : 0);

  const [categories, setCategories] = useState<ReadingCategoryCountDto[]>([]);
  const [loadingCategories, setLoadingCategories] = useState(true);

  const [publicTests, setPublicTests] = useState<ReadingTestSummaryDto[]>([]);
  const [catalogTotal, setCatalogTotal] = useState(0);
  const [catalogTotalPages, setCatalogTotalPages] = useState(0);

  const [myTests, setMyTests] = useState<ReadingTestSummaryDto[]>([]);
  const [myTestsTotal, setMyTestsTotal] = useState(0);
  const [myTestsTotalPages, setMyTestsTotalPages] = useState(0);

  const [sessions, setSessions] = useState<ReadingSessionSummaryDto[]>([]);
  const [historyTotal, setHistoryTotal] = useState(0);
  const [historyTotalPages, setHistoryTotalPages] = useState(0);
  const [activeSessions, setActiveSessions] = useState<ReadingSessionSummaryDto[]>([]);

  const [loadingPublic, setLoadingPublic] = useState(true);
  const [loadingMy, setLoadingMy] = useState(false);
  const [loadingHistory, setLoadingHistory] = useState(false);

  const [startTarget, setStartTarget] = useState<StartReadingTarget | null>(null);
  const [resumeChoiceSession, setResumeChoiceSession] =
    useState<ReadingSessionSummaryDto | null>(null);
  const [resumeChoiceTest, setResumeChoiceTest] =
    useState<StartReadingTarget | null>(null);
  const [replaceExistingSession, setReplaceExistingSession] =
    useState<ReadingSessionSummaryDto | null>(null);
  const [checkingActiveTestId, setCheckingActiveTestId] = useState<string | null>(null);
  const [inspectVerification, setInspectVerification] =
    useState<ReadingStructureVerificationDto | null>(null);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [deleting, setDeleting] = useState(false);

  const resultsTopRef = useRef<HTMLDivElement>(null);
  const prevDebouncedSearchRef = useRef(initialSearch);
  const checkActiveRequestRef = useRef(0);

  // Debounce search input before updating debouncedSearch
  useEffect(() => {
    const timer = setTimeout(() => {
      const trimmed = search;
      setDebouncedSearch(trimmed);
      if (prevDebouncedSearchRef.current !== trimmed) {
        prevDebouncedSearchRef.current = trimmed;
        setCatalogPage(0);
      }
    }, 300);
    return () => clearTimeout(timer);
  }, [search]);

  // Sync active state to URL query params
  useEffect(() => {
    const params = new URLSearchParams();
    if (activeTab !== "CATALOG") {
      params.set("tab", activeTab);
    }

    if (activeTab === "CATALOG") {
      if (testTypeFilter) params.set("testType", testTypeFilter);
      if (categoryFilter) params.set("category", categoryFilter);
      if (cefrFilter) params.set("cefrLevel", cefrFilter);
      if (passageCountFilter) params.set("passageCount", passageCountFilter);
      if (questionTypeFilter) params.set("questionType", questionTypeFilter);
      if (debouncedSearch.trim()) params.set("search", debouncedSearch.trim());
      if (catalogPage > 0) params.set("page", String(catalogPage + 1));
    } else if (activeTab === "MY_TESTS") {
      if (myTestsPage > 0) params.set("page", String(myTestsPage + 1));
    } else if (activeTab === "HISTORY") {
      if (historyPage > 0) params.set("page", String(historyPage + 1));
    }

    const nextQuery = params.toString();
    const currentQuery =
      typeof window !== "undefined" ? window.location.search.replace(/^\?/, "") : "";
    if (nextQuery !== currentQuery) {
      router.replace(nextQuery ? `${pathname}?${nextQuery}` : pathname, { scroll: false });
    }
  }, [
    activeTab,
    testTypeFilter,
    categoryFilter,
    cefrFilter,
    passageCountFilter,
    questionTypeFilter,
    debouncedSearch,
    catalogPage,
    myTestsPage,
    historyPage,
    pathname,
    router,
  ]);

  // Fetch categories dynamically only when testTypeFilter changes
  useEffect(() => {
    let cancelled = false;
    setLoadingCategories(true);
    readingService
      .listPublicCategories(testTypeFilter || undefined)
      .then((list) => {
        if (cancelled) return;
        setCategories(list);
        setCategoryFilter((prev) => {
          if (prev && !list.some((c) => c.category === prev)) {
            setCatalogPage(0);
            return "";
          }
          return prev;
        });
      })
      .catch(() => {
        if (!cancelled) setCategories([]);
      })
      .finally(() => {
        if (!cancelled) setLoadingCategories(false);
      });
    return () => {
      cancelled = true;
    };
  }, [testTypeFilter]);

  const fetchPublicTests = useCallback(async () => {
    setLoadingPublic(true);
    try {
      const res = await readingService.listPublicTests({
        testType: testTypeFilter || undefined,
        category: categoryFilter || undefined,
        cefrLevel: cefrFilter || undefined,
        passageCount: passageCountFilter ? Number(passageCountFilter) : undefined,
        questionType: questionTypeFilter || undefined,
        search: debouncedSearch.trim() || undefined,
        page: catalogPage,
        size: CATALOG_PAGE_SIZE,
      });
      const totalPages = res.totalPages ?? 0;
      if (totalPages > 0 && catalogPage >= totalPages) {
        setCatalogPage(totalPages - 1);
        return;
      }
      setPublicTests(res.content ?? []);
      setCatalogTotal(res.totalElements ?? 0);
      setCatalogTotalPages(totalPages);
    } catch {
      setPublicTests([]);
      setCatalogTotal(0);
      setCatalogTotalPages(0);
    } finally {
      setLoadingPublic(false);
    }
  }, [
    testTypeFilter,
    categoryFilter,
    cefrFilter,
    passageCountFilter,
    questionTypeFilter,
    debouncedSearch,
    catalogPage,
  ]);

  const fetchMyTests = useCallback(async () => {
    if (!isAuthenticated) {
      setMyTests([]);
      setMyTestsTotal(0);
      setMyTestsTotalPages(0);
      return;
    }
    setLoadingMy(true);
    try {
      const res = await readingService.listMyTests(myTestsPage, MY_TESTS_PAGE_SIZE);
      const totalPages = res.totalPages ?? 0;
      if (totalPages > 0 && myTestsPage >= totalPages) {
        setMyTestsPage(totalPages - 1);
        return;
      }
      setMyTests(res.content ?? []);
      setMyTestsTotal(res.totalElements ?? 0);
      setMyTestsTotalPages(totalPages);
    } catch {
      setMyTests([]);
      setMyTestsTotal(0);
      setMyTestsTotalPages(0);
    } finally {
      setLoadingMy(false);
    }
  }, [isAuthenticated, myTestsPage]);

  const fetchSessions = useCallback(async () => {
    if (!isAuthenticated) {
      setSessions([]);
      setHistoryTotal(0);
      setHistoryTotalPages(0);
      setActiveSessions([]);
      return;
    }
    setLoadingHistory(true);
    try {
      const [historyRes, activeRes] = await Promise.all([
        readingService.listMySessions(historyPage, HISTORY_PAGE_SIZE),
        readingService.listActiveSessions(),
      ]);
      const totalPages = historyRes.totalPages ?? 0;
      if (totalPages > 0 && historyPage >= totalPages) {
        setHistoryPage(totalPages - 1);
        return;
      }
      setSessions(historyRes.content ?? []);
      setHistoryTotal(historyRes.totalElements ?? 0);
      setHistoryTotalPages(totalPages);
      setActiveSessions(activeRes ?? []);
    } catch {
      setSessions([]);
      setHistoryTotal(0);
      setHistoryTotalPages(0);
    } finally {
      setLoadingHistory(false);
    }
  }, [isAuthenticated, historyPage]);

  useEffect(() => {
    fetchPublicTests();
  }, [fetchPublicTests]);

  useEffect(() => {
    if (isAuthenticated) {
      fetchMyTests();
    }
  }, [isAuthenticated, fetchMyTests]);

  useEffect(() => {
    if (isAuthenticated) {
      fetchSessions();
    }
  }, [isAuthenticated, fetchSessions]);

  useEffect(() => {
    if (!isAuthenticated) return;
    const handleVisibilityChange = () => {
      if (document.visibilityState === "visible") {
        readingService
          .listActiveSessions()
          .then((activeRes) => {
            setActiveSessions(activeRes ?? []);
          })
          .catch(() => {
            // Ignore transient refresh failures
          });
      }
    };
    document.addEventListener("visibilitychange", handleVisibilityChange);
    return () => document.removeEventListener("visibilitychange", handleVisibilityChange);
  }, [isAuthenticated]);

  const totalCategoryTestCount = useMemo(
    () => categories.reduce((sum, item) => sum + item.testCount, 0),
    [categories]
  );

  const activeFilterCount = [
    testTypeFilter,
    categoryFilter,
    cefrFilter,
    passageCountFilter,
    questionTypeFilter,
    search.trim(),
  ].filter(Boolean).length;

  const hasActiveCatalogFilters = activeFilterCount > 0;

  const handleResetCatalogFilters = () => {
    setTestTypeFilter("");
    setCategoryFilter("");
    setCefrFilter("");
    setPassageCountFilter("");
    setQuestionTypeFilter("");
    setSearch("");
    setDebouncedSearch("");
    prevDebouncedSearchRef.current = "";
    setCatalogPage(0);
  };

  const scrollToResultsTop = () => {
    resultsTopRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
  };

  const activeSessionByTestId = useMemo(() => {
    const map = new Map<string, ReadingSessionSummaryDto>();
    for (const session of activeSessions) {
      if (session.status === "IN_PROGRESS" && !map.has(session.testId)) {
        map.set(session.testId, session);
      }
    }
    return map;
  }, [activeSessions]);

  const toStartTarget = (t: ReadingTestSummaryDto): StartReadingTarget => ({
    testId: t.id,
    title: t.title,
    testType: t.testType,
    passageCount: t.passageCount,
    totalQuestions: t.totalQuestions,
    recommendedTimeMinutes: t.recommendedTimeMinutes,
    answerSource: t.answerSource,
  });

  const openStartForTest = async (t: ReadingTestSummaryDto) => {
    const requestId = ++checkActiveRequestRef.current;
    const target = toStartTarget(t);
    const localActive = activeSessionByTestId.get(t.id);
    if (localActive) {
      setCheckingActiveTestId(null);
      setResumeChoiceTest(target);
      setResumeChoiceSession(localActive);
      return;
    }

    if (isAuthenticated) {
      setCheckingActiveTestId(t.id);
      try {
        const remoteActive = await readingService.getActiveSessionForTest(t.id);
        if (checkActiveRequestRef.current !== requestId) return;
        if (remoteActive && remoteActive.status === "IN_PROGRESS") {
          setActiveSessions((prev) =>
            prev.some((s) => s.sessionId === remoteActive.sessionId)
              ? prev
              : [remoteActive, ...prev]
          );
          setResumeChoiceTest(target);
          setResumeChoiceSession(remoteActive);
          return;
        }
      } catch {
        if (checkActiveRequestRef.current !== requestId) return;
        // Fallback to StartReadingModal; 409 handling protects against race conditions
      } finally {
        if (checkActiveRequestRef.current === requestId) {
          setCheckingActiveTestId(null);
        }
      }
    }

    if (checkActiveRequestRef.current !== requestId) return;
    setReplaceExistingSession(null);
    setStartTarget(target);
  };

  const openStructureInspector = async (testId: string) => {
    try {
      const ver = await readingService.getVerificationSummary(testId);
      setInspectVerification(ver);
    } catch {
      // Ignore error
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTargetId) return;
    const deletedId = deleteTargetId;
    setDeleting(true);
    try {
      await readingService.deleteTest(deletedId);
      setDeleteTargetId(null);
      setActiveSessions((prev) => prev.filter((s) => s.testId !== deletedId));
      if (myTests.length === 1 && myTestsPage > 0) {
        setMyTestsPage((prev) => Math.max(0, prev - 1));
      } else {
        await fetchMyTests();
      }
      readingService
        .listActiveSessions()
        .then((activeRes) => setActiveSessions(activeRes ?? []))
        .catch(() => {});
    } finally {
      setDeleting(false);
    }
  };

  const renderTestCard = (test: ReadingTestSummaryDto, isMyLibrary: boolean) => {
    const ansBadge = formatAnswerSourceLabel(test.answerSource);
    const activeSession = activeSessionByTestId.get(test.id);
    const isCheckingActive = checkingActiveTestId === test.id;

    return (
      <article
        key={test.id}
        className={`group bg-white dark:bg-slate-900 rounded-2xl border p-5 shadow-sm hover:shadow-md transition-all flex flex-col justify-between gap-4 ${
          activeSession
            ? "border-amber-300/90 dark:border-amber-800/80 hover:border-amber-400 dark:hover:border-amber-700"
            : "border-slate-200/80 dark:border-slate-800 hover:border-brand-300 dark:hover:border-emerald-700"
        }`}
      >
        <div className="space-y-3">
          {/* Header Metadata Row */}
          <div className="flex items-start justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1.5 min-w-0">
              {activeSession && (
                <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-extrabold whitespace-nowrap bg-amber-100 dark:bg-amber-950/75 text-amber-800 dark:text-amber-300 border border-amber-300/80 dark:border-amber-700/80">
                  <span
                    className="w-1.5 h-1.5 rounded-full bg-amber-600 dark:bg-amber-400 animate-pulse motion-reduce:animate-none shrink-0"
                    aria-hidden="true"
                  />
                  Đang làm dở
                </span>
              )}

              {test.cefrLevel &&
                (!isMyLibrary ? (
                  <button
                    type="button"
                    onClick={() => {
                      const nextLevel = test.cefrLevel ?? "";
                      setCefrFilter((prev) => (prev === nextLevel ? "" : nextLevel));
                      setCatalogPage(0);
                      scrollToResultsTop();
                    }}
                    title={`Lọc theo trình độ ${test.cefrLevel}`}
                    className={`px-2 py-0.5 rounded-full text-[11px] font-extrabold border whitespace-nowrap transition-transform hover:scale-105 ${getCefrBadgeClasses(
                      test.cefrLevel,
                      cefrFilter === test.cefrLevel
                    )}`}
                  >
                    {test.cefrLevel}
                  </button>
                ) : (
                  <span
                    className={`px-2 py-0.5 rounded-full text-[11px] font-extrabold border whitespace-nowrap ${getCefrBadgeClasses(
                      test.cefrLevel
                    )}`}
                  >
                    {test.cefrLevel}
                  </span>
                ))}

              <span className="px-2.5 py-0.5 rounded-full text-[11px] font-bold whitespace-nowrap bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                {formatTestTypeLabel(test.testType)}
              </span>

              <span className="px-2.5 py-0.5 rounded-full text-[11px] font-bold whitespace-nowrap bg-slate-100 dark:bg-slate-800 text-ink-700 dark:text-slate-300">
                {test.passageCount >= 3
                  ? `Full Test (${test.passageCount}P)`
                  : `${test.passageCount} Passage`}
              </span>
            </div>

            <span
              className={`shrink-0 whitespace-nowrap px-2 py-0.5 rounded-full text-[11px] font-bold ${
                ansBadge.tone === "emerald"
                  ? "bg-emerald-50 text-emerald-700 dark:bg-emerald-950/50 dark:text-emerald-300"
                  : ansBadge.tone === "amber"
                  ? "bg-amber-50 text-amber-700 dark:bg-amber-950/50 dark:text-amber-300"
                  : ansBadge.tone === "sky"
                  ? "bg-sky-50 text-sky-700 dark:bg-sky-950/50 dark:text-sky-300"
                  : "bg-rose-50 text-rose-700 dark:bg-rose-950/50 dark:text-rose-300"
              }`}
            >
              {ansBadge.label}
            </span>
          </div>

          {/* Category Eyebrow + Title */}
          <div className="space-y-2">
            {!isMyLibrary && test.category && (
              <div>
                <button
                  type="button"
                  onClick={() => {
                    setCategoryFilter(test.category ?? "");
                    setCatalogPage(0);
                    scrollToResultsTop();
                  }}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-[11px] font-semibold bg-slate-100/90 dark:bg-slate-800/90 text-ink-600 dark:text-slate-300 hover:bg-brand-50 hover:text-brand-700 dark:hover:bg-emerald-950/60 dark:hover:text-emerald-300 transition-colors max-w-full"
                >
                  <FolderOpen className="w-3 h-3 shrink-0 text-brand-600 dark:text-emerald-400" />
                  <span className="truncate whitespace-nowrap">{test.category}</span>
                </button>
              </div>
            )}

            <h3 className="text-[15px] sm:text-base font-extrabold text-ink-900 dark:text-slate-100 group-hover:text-brand-700 dark:group-hover:text-emerald-300 transition-colors line-clamp-2 leading-snug">
              {test.title}
            </h3>
          </div>

          {/* Question Type Tags */}
          {test.questionTypeTags.length > 0 && (
            <div className="flex flex-wrap gap-1.5">
              {test.questionTypeTags.slice(0, 3).map((tag) => (
                <span
                  key={tag}
                  className="px-2 py-0.5 rounded-lg text-[10px] font-semibold whitespace-nowrap bg-ink-50 dark:bg-slate-800 text-ink-600 dark:text-slate-300"
                >
                  {formatQuestionTypeLabel(tag)}
                </span>
              ))}
              {test.questionTypeTags.length > 3 && (
                <span className="px-2 py-0.5 rounded-lg text-[10px] font-semibold whitespace-nowrap bg-ink-50 dark:bg-slate-800 text-ink-500 dark:text-slate-400">
                  +{test.questionTypeTags.length - 3} dạng
                </span>
              )}
            </div>
          )}
        </div>

        {/* Footer Metrics & CTA */}
        <div className="pt-3.5 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-3 text-xs font-semibold text-ink-500 dark:text-slate-400">
            <span className="inline-flex items-center gap-1 whitespace-nowrap">
              <Layers className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
              {test.totalQuestions} câu
            </span>
            <span className="inline-flex items-center gap-1 whitespace-nowrap">
              <Clock className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
              {test.recommendedTimeMinutes}p
            </span>
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
            {isMyLibrary && (
              <>
                <button
                  type="button"
                  onClick={() => openStructureInspector(test.id)}
                  className="px-2.5 py-1.5 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 text-ink-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800"
                >
                  Cấu trúc &amp; Key
                </button>
                <button
                  type="button"
                  onClick={() => setDeleteTargetId(test.id)}
                  aria-label="Xóa đề"
                  className="p-1.5 rounded-xl text-rose-500 hover:bg-rose-50 dark:hover:bg-rose-950/40"
                >
                  <Trash2 className="w-4 h-4" aria-hidden="true" />
                </button>
              </>
            )}
            <button
              type="button"
              disabled={checkingActiveTestId !== null}
              onClick={() => openStartForTest(test)}
              className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-extrabold shadow-sm transition-colors whitespace-nowrap disabled:opacity-70 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 ${
                activeSession
                  ? "bg-amber-700 hover:bg-amber-800 dark:bg-amber-400 dark:hover:bg-amber-300 text-white dark:text-slate-950 focus-visible:ring-amber-500"
                  : "bg-brand-600 hover:bg-brand-700 text-white focus-visible:ring-brand-500"
              }`}
            >
              {isCheckingActive ? (
                <>
                  <Loader2 className="w-3.5 h-3.5 animate-spin shrink-0" aria-hidden="true" />
                  Đang kiểm tra...
                </>
              ) : activeSession ? (
                <>
                  <Play className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                  Tiếp tục / Làm mới
                </>
              ) : (
                <>
                  <Play className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                  Làm bài
                </>
              )}
            </button>
          </div>
        </div>
      </article>
    );
  };

  return (
    <div className="min-h-full shrink-0 bg-[#F8FAF9] dark:bg-slate-950">
      {/* Top Bar */}
      <header className="sticky top-0 z-30 bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border-b border-slate-200/80 dark:border-slate-800">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-3.5 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={openMobileMenu}
              className="lg:hidden p-2 rounded-xl text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
              aria-label="Mở menu"
            >
              <Menu className="w-5 h-5" />
            </button>
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-2xl bg-brand-100 dark:bg-emerald-950 text-brand-700 dark:text-emerald-300 flex items-center justify-center shrink-0">
                <BookOpen className="w-5 h-5" />
              </div>
              <div>
                <h1 className="text-lg font-extrabold text-ink-900 dark:text-slate-100 leading-tight">
                  Luyện IELTS Reading
                </h1>
                <p className="text-[11px] text-ink-500 dark:text-slate-400">
                  Thi thử chuẩn CD-IELTS &amp; Tự động tách đề từ file PDF / DOCX
                </p>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <Link
              href="/reading/upload"
              className="inline-flex items-center gap-2 px-4 py-2 rounded-2xl text-xs sm:text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white shadow-sm transition-all whitespace-nowrap"
            >
              <PlusCircle className="w-4 h-4 shrink-0" />
              Upload đề muốn luyện
            </Link>
            {isAuthenticated ? (
              <UserMenu />
            ) : (
              <Link
                href="/login"
                className="px-4 py-2 rounded-2xl text-xs sm:text-sm font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-800 dark:text-slate-100 hover:border-brand-400 transition-colors whitespace-nowrap"
              >
                Đăng nhập
              </Link>
            )}
          </div>
        </div>
      </header>

      <main className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 pt-6 pb-24 sm:pb-28 space-y-6">
        {/* Hero Quick Mode Callout */}
        <section className="rounded-3xl bg-gradient-to-br from-brand-50 via-white to-emerald-50 dark:from-slate-900 dark:via-slate-900 dark:to-emerald-950/30 border border-brand-200/70 dark:border-slate-800 p-6 flex flex-col lg:flex-row lg:items-center justify-between gap-6">
          <div className="space-y-2 max-w-2xl">
            <h2 className="text-xl sm:text-2xl font-extrabold text-ink-900 dark:text-slate-100">
              Hai chế độ phòng thi CD-IELTS &amp; Tự tách đề thông minh
            </h2>
            <p className="text-sm text-ink-600 dark:text-slate-300 leading-relaxed">
              Chọn <strong>Chế độ 1 (Thi thật)</strong> để rèn áp lực phòng máy Inspera với Highlight, Note và đồng hồ đếm ngược, hoặc <strong>Chế độ 2 (Có từ điển)</strong> để tra nghĩa theo ngữ cảnh ngay trên bài đọc và lưu Sổ từ vựng.
            </p>
          </div>
          <div className="flex flex-wrap gap-3 shrink-0">
            <div className="px-4 py-2.5 rounded-2xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 flex items-center gap-2 text-xs font-bold text-ink-800 dark:text-slate-200">
              <GraduationCap className="w-4 h-4 text-brand-600 shrink-0" />
              Chế độ 1: Thi thật 100%
            </div>
            <div className="px-4 py-2.5 rounded-2xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 flex items-center gap-2 text-xs font-bold text-ink-800 dark:text-slate-200">
              <BookOpenCheck className="w-4 h-4 text-brand-600 shrink-0" />
              Chế độ 2: Thi + Tra từ điển
            </div>
          </div>
        </section>

        {/* Active In-Progress Sessions Resume Strip */}
        {activeSessions.length > 0 && (
          <section className="rounded-3xl bg-amber-50/90 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/70 p-4 sm:p-5 space-y-3">
            <div className="flex items-center gap-2 text-sm font-extrabold text-amber-900 dark:text-amber-200">
              <Sparkles className="w-4 h-4 text-amber-600 shrink-0" />
              Bạn có {activeSessions.length} bài đang làm dở (đã tự động lưu nháp)
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
              {activeSessions.map((s) => (
                <div
                  key={s.sessionId}
                  className="bg-white dark:bg-slate-900 rounded-2xl border border-amber-200/80 dark:border-amber-800/50 p-3.5 flex items-center justify-between gap-3"
                >
                  <div className="min-w-0">
                    <p className="text-xs font-bold text-amber-800 dark:text-amber-300 truncate">
                      {s.mode === "EXAM" ? "Chế độ 1 · Thi thật" : "Chế độ 2 · Từ điển"} · Passage{" "}
                      {s.selectedPassages.join(", ")}
                    </p>
                    <p className="text-sm font-bold text-ink-900 dark:text-slate-100 truncate">
                      {s.testTitle}
                    </p>
                    {s.totalQuestions != null && (
                      <p className="text-[11px] font-medium text-ink-500 dark:text-slate-400 tabular-nums">
                        Đã trả lời {s.answeredCount ?? 0} / {s.totalQuestions} câu ·{" "}
                        {formatClockSeconds(s.elapsedSeconds)}
                      </p>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => router.push(`/reading/session/${s.sessionId}`)}
                    className="shrink-0 px-3.5 py-2 rounded-xl text-xs font-extrabold bg-amber-700 hover:bg-amber-800 dark:bg-amber-400 dark:hover:bg-amber-300 text-white dark:text-slate-950 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
                  >
                    Làm tiếp
                  </button>
                </div>
              ))}
            </div>
          </section>
        )}

        {/* Navigation Tabs */}
        <div
          ref={resultsTopRef}
          className="scroll-mt-20 flex flex-wrap items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-3"
        >
          <div className="flex flex-wrap gap-2">
            {(
              [
                { id: "CATALOG", label: "Kho đề mẫu IELTS", icon: BookOpen },
                { id: "MY_TESTS", label: `Đề tải lên của tôi (${myTestsTotal})`, icon: FileText },
                { id: "HISTORY", label: "Lịch sử & Kết quả", icon: History },
              ] as const
            ).map((tab) => (
              <button
                key={tab.id}
                type="button"
                onClick={() => setActiveTab(tab.id)}
                className={`inline-flex items-center gap-2 px-4 py-2.5 rounded-2xl text-sm font-bold transition-all whitespace-nowrap ${
                  activeTab === tab.id
                    ? "bg-brand-600 text-white shadow-sm"
                    : "bg-white dark:bg-slate-900 text-ink-600 dark:text-slate-300 border border-slate-200 dark:border-slate-800 hover:border-brand-300"
                }`}
              >
                <tab.icon className="w-4 h-4 shrink-0" />
                {tab.label}
              </button>
            ))}
          </div>
        </div>

        {/* Tab Content */}
        {activeTab === "CATALOG" && (
          <div className="space-y-5">
            {/* Unified 3-Tier Filter & Discovery Panel */}
            <section className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-4 sm:p-5 shadow-sm space-y-4">
              {/* Tier 1: Search + Module Segmented Control */}
              <div className="flex flex-col lg:flex-row lg:items-center gap-3">
                <div className="relative flex-1 min-w-0">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                  <input
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    placeholder="Tìm kiếm tên đề, chủ đề bài đọc..."
                    className="w-full pl-10 pr-9 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-800/60 text-sm text-ink-900 dark:text-slate-100 focus:outline-none focus:ring-2 focus:ring-brand-500/25 focus:border-brand-500"
                  />
                  {search && (
                    <button
                      type="button"
                      onClick={() => {
                        setSearch("");
                        setDebouncedSearch("");
                        prevDebouncedSearchRef.current = "";
                        setCatalogPage(0);
                      }}
                      aria-label="Xóa tìm kiếm"
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
                    >
                      <X className="w-4 h-4" />
                    </button>
                  )}
                </div>

                <div
                  role="group"
                  aria-label="Chọn loại đề"
                  className="inline-flex p-1 rounded-2xl bg-slate-100 dark:bg-slate-800/90 shrink-0 self-start lg:self-auto"
                >
                  {(
                    [
                      { value: "", label: "Tất cả" },
                      { value: "ACADEMIC", label: "Academic" },
                      { value: "GENERAL_TRAINING", label: "General Training" },
                    ] as const
                  ).map((opt) => {
                    const active = testTypeFilter === opt.value;
                    return (
                      <button
                        key={opt.label}
                        type="button"
                        aria-pressed={active}
                        onClick={() => {
                          setTestTypeFilter(opt.value);
                          setCatalogPage(0);
                        }}
                        className={`px-3.5 py-1.5 rounded-xl text-xs font-bold whitespace-nowrap transition-all ${
                          active
                            ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                            : "text-ink-600 dark:text-slate-400 hover:text-ink-900 dark:hover:text-slate-200"
                        }`}
                      >
                        {opt.label}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Tier 2: CEFR Level Pills + Secondary Selects + Reset */}
              <div className="flex flex-col xl:flex-row xl:items-center justify-between gap-3 pt-1">
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="inline-flex items-center gap-1.5 text-xs font-bold text-ink-500 dark:text-slate-400 mr-1">
                    <Gauge className="w-3.5 h-3.5 text-brand-600 dark:text-emerald-400 shrink-0" />
                    Trình độ:
                  </span>
                  <button
                    type="button"
                    aria-pressed={cefrFilter === ""}
                    onClick={() => {
                      setCefrFilter("");
                      setCatalogPage(0);
                    }}
                    className={`px-2.5 py-1 rounded-lg text-xs font-bold border whitespace-nowrap transition-all ${
                      cefrFilter === ""
                        ? "bg-brand-600 text-white border-brand-600 shadow-sm"
                        : "bg-slate-50 dark:bg-slate-800 text-ink-600 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-brand-400"
                    }`}
                  >
                    Tất cả
                  </button>
                  {CEFR_LEVELS.map((level) => {
                    const active = cefrFilter === level;
                    return (
                      <button
                        key={level}
                        type="button"
                        aria-pressed={active}
                        onClick={() => {
                          setCefrFilter(active ? "" : level);
                          setCatalogPage(0);
                        }}
                        className={`px-2.5 py-1 rounded-lg text-xs font-extrabold border whitespace-nowrap transition-all ${
                          active
                            ? getCefrBadgeClasses(level, true)
                            : "bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-brand-400 dark:hover:border-emerald-600"
                        }`}
                      >
                        {level}
                      </button>
                    );
                  })}
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <select
                    value={passageCountFilter}
                    onChange={(e) => {
                      setPassageCountFilter(e.target.value as "" | "1" | "2" | "3");
                      setCatalogPage(0);
                    }}
                    aria-label="Lọc theo độ dài"
                    className="px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-800/60 text-xs font-semibold text-ink-800 dark:text-slate-200"
                  >
                    <option value="">Tất cả độ dài</option>
                    <option value="3">Full Test (3+ Passages)</option>
                    <option value="2">2 Passages</option>
                    <option value="1">Bài đọc lẻ (1 Passage)</option>
                  </select>

                  <select
                    value={questionTypeFilter}
                    onChange={(e) => {
                      setQuestionTypeFilter(e.target.value);
                      setCatalogPage(0);
                    }}
                    aria-label="Lọc theo dạng câu hỏi"
                    className="px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-800/60 text-xs font-semibold text-ink-800 dark:text-slate-200 max-w-[220px]"
                  >
                    <option value="">Tất cả dạng câu hỏi</option>
                    {Object.entries(QUESTION_TYPE_LABELS).map(([k, label]) => (
                      <option key={k} value={k}>
                        {label}
                      </option>
                    ))}
                  </select>

                  {hasActiveCatalogFilters && (
                    <button
                      type="button"
                      onClick={handleResetCatalogFilters}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold text-rose-600 dark:text-rose-400 bg-rose-50/70 dark:bg-rose-950/30 hover:bg-rose-100 dark:hover:bg-rose-950/60 transition-colors whitespace-nowrap"
                    >
                      <RotateCcw className="w-3.5 h-3.5 shrink-0" />
                      Xóa lọc ({activeFilterCount})
                    </button>
                  )}
                </div>
              </div>

              {/* Tier 3: Category Chips + All Collections Popover */}
              <ReadingCategoryBar
                categories={categories}
                selectedCategory={categoryFilter}
                totalCount={totalCategoryTestCount}
                loading={loadingCategories}
                onSelectCategory={(cat) => {
                  setCategoryFilter(cat);
                  setCatalogPage(0);
                }}
              />
            </section>

            {loadingPublic && publicTests.length === 0 ? (
              <div className="py-16 flex items-center justify-center gap-2 text-brand-600 font-semibold">
                <Loader2 className="w-5 h-5 animate-spin" />
                Đang tải kho đề mẫu...
              </div>
            ) : publicTests.length === 0 ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center space-y-3">
                <p className="text-ink-500 dark:text-slate-400">
                  Không tìm thấy đề phù hợp bộ lọc hiện tại.
                </p>
                {hasActiveCatalogFilters && (
                  <button
                    type="button"
                    onClick={handleResetCatalogFilters}
                    className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-bold bg-brand-600 text-white hover:bg-brand-700"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                    Đặt lại bộ lọc
                  </button>
                )}
              </div>
            ) : (
              <div className="space-y-6">
                <div
                  className={`grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5 transition-opacity duration-150 ${
                    loadingPublic ? "opacity-60 pointer-events-none" : "opacity-100"
                  }`}
                >
                  {publicTests.map((t) => renderTestCard(t, false))}
                </div>
                <ReadingPaginationBar
                  page={catalogPage}
                  totalPages={catalogTotalPages}
                  totalElements={catalogTotal}
                  pageSize={CATALOG_PAGE_SIZE}
                  itemLabel="đề"
                  loading={loadingPublic}
                  onPageChange={(next) => {
                    setCatalogPage(next);
                    scrollToResultsTop();
                  }}
                />
              </div>
            )}
          </div>
        )}

        {activeTab === "MY_TESTS" && (
          <div>
            {!isAuthenticated ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center space-y-3">
                <p className="font-bold text-ink-900 dark:text-slate-100">
                  Đăng nhập để xem kho đề Reading bạn đã tải lên
                </p>
                <Link
                  href="/login"
                  className="inline-flex items-center px-5 py-2.5 rounded-xl bg-brand-600 text-white font-bold text-sm"
                >
                  Đăng nhập
                </Link>
              </div>
            ) : loadingMy && myTests.length === 0 ? (
              <div className="py-16 flex items-center justify-center gap-2 text-brand-600 font-semibold">
                <Loader2 className="w-5 h-5 animate-spin" />
                Đang tải đề của bạn...
              </div>
            ) : myTests.length === 0 ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center space-y-4">
                <p className="font-bold text-ink-800 dark:text-slate-200">
                  Bạn chưa tải lên đề Reading nào.
                </p>
                <Link
                  href="/reading/upload"
                  className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-brand-600 text-white font-bold text-sm"
                >
                  <PlusCircle className="w-4 h-4" />
                  Upload file đề đầu tiên
                </Link>
              </div>
            ) : (
              <div className="space-y-6">
                <div
                  className={`grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5 transition-opacity duration-150 ${
                    loadingMy ? "opacity-60 pointer-events-none" : "opacity-100"
                  }`}
                >
                  {myTests.map((t) => renderTestCard(t, true))}
                </div>
                <ReadingPaginationBar
                  page={myTestsPage}
                  totalPages={myTestsTotalPages}
                  totalElements={myTestsTotal}
                  pageSize={MY_TESTS_PAGE_SIZE}
                  itemLabel="đề"
                  loading={loadingMy}
                  onPageChange={(next) => {
                    setMyTestsPage(next);
                    scrollToResultsTop();
                  }}
                />
              </div>
            )}
          </div>
        )}

        {activeTab === "HISTORY" && (
          <div>
            {!isAuthenticated ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center space-y-3">
                <p className="font-bold text-ink-900 dark:text-slate-100">
                  Đăng nhập để lưu và theo dõi lịch sử Band điểm Reading của bạn
                </p>
                <Link
                  href="/login"
                  className="inline-flex items-center px-5 py-2.5 rounded-xl bg-brand-600 text-white font-bold text-sm"
                >
                  Đăng nhập
                </Link>
              </div>
            ) : loadingHistory && sessions.length === 0 ? (
              <div className="py-16 flex items-center justify-center gap-2 text-brand-600 font-semibold">
                <Loader2 className="w-5 h-5 animate-spin" />
                Đang tải lịch sử...
              </div>
            ) : sessions.length === 0 ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center text-ink-500 dark:text-slate-400">
                Bạn chưa hoàn thành bài luyện Reading nào.
              </div>
            ) : (
              <div className="space-y-6">
                <div
                  className={`bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 overflow-hidden transition-opacity duration-150 ${
                    loadingHistory ? "opacity-60 pointer-events-none" : "opacity-100"
                  }`}
                >
                  <div className="divide-y divide-slate-100 dark:divide-slate-800">
                    {sessions.map((s) => (
                      <div
                        key={s.sessionId}
                        className="p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 hover:bg-slate-50/70 dark:hover:bg-slate-800/40"
                      >
                        <div className="space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span
                              className={`px-2.5 py-0.5 rounded-full text-[11px] font-bold ${
                                s.mode === "EXAM"
                                  ? "bg-slate-100 text-slate-800 dark:bg-slate-800 dark:text-slate-200"
                                  : "bg-brand-50 text-brand-700 dark:bg-emerald-950 dark:text-emerald-300"
                              }`}
                            >
                              {s.mode === "EXAM" ? "Chế độ 1 · Thi thật" : "Chế độ 2 · Từ điển"}
                            </span>
                            <span className="text-xs text-ink-500 dark:text-slate-400">
                              Passage {s.selectedPassages.join(", ")} · {formatClockSeconds(s.elapsedSeconds)}
                            </span>
                          </div>
                          <p className="font-bold text-ink-900 dark:text-slate-100">
                            {s.testTitle}
                          </p>
                        </div>

                        <div className="flex items-center gap-4">
                          {s.status === "SUBMITTED" ? (
                            <div className="text-right">
                              <p className="text-lg font-extrabold text-brand-600 dark:text-emerald-400">
                                Band {s.estimatedBand?.toFixed(1) ?? "0.0"}
                              </p>
                              <p className="text-xs text-ink-500 dark:text-slate-400">
                                {s.correctCount}/{s.totalQuestions} câu ({s.accuracyPercent}%)
                              </p>
                            </div>
                          ) : (
                            <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300">
                              Đang làm dở
                            </span>
                          )}
                          <button
                            type="button"
                            onClick={() => router.push(`/reading/session/${s.sessionId}`)}
                            className="px-4 py-2 rounded-xl text-xs font-extrabold border border-slate-200 dark:border-slate-700 hover:border-brand-500"
                          >
                            {s.status === "SUBMITTED" ? "Xem chữa bài" : "Làm tiếp"}
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>

                <ReadingPaginationBar
                  page={historyPage}
                  totalPages={historyTotalPages}
                  totalElements={historyTotal}
                  pageSize={HISTORY_PAGE_SIZE}
                  itemLabel="lần làm bài"
                  loading={loadingHistory}
                  onPageChange={(next) => {
                    setHistoryPage(next);
                    scrollToResultsTop();
                  }}
                />
              </div>
            )}
          </div>
        )}
      </main>

      <ResumeOrRestartSessionModal
        session={resumeChoiceSession}
        onClose={() => {
          setResumeChoiceSession(null);
          setResumeChoiceTest(null);
        }}
        onResume={(session) => {
          setResumeChoiceSession(null);
          setResumeChoiceTest(null);
          router.push(`/reading/session/${session.sessionId}`);
        }}
        onStartNew={(session) => {
          const target = resumeChoiceTest;
          setResumeChoiceSession(null);
          setResumeChoiceTest(null);
          if (target) {
            setReplaceExistingSession(session);
            setStartTarget(target);
          }
        }}
      />

      <StartReadingModal
        target={startTarget}
        replaceExistingSession={replaceExistingSession}
        onClose={() => {
          setStartTarget(null);
          setReplaceExistingSession(null);
        }}
        onResumeExisting={(session) => {
          setStartTarget(null);
          setReplaceExistingSession(null);
          router.push(`/reading/session/${session.sessionId}`);
        }}
        onConflictDetected={(existingSession) => {
          const currentTarget = startTarget;
          setStartTarget(null);
          setReplaceExistingSession(null);
          setActiveSessions((prev) => {
            const filtered = prev.filter((s) => s.testId !== existingSession.testId);
            return [existingSession, ...filtered];
          });
          if (currentTarget) {
            setResumeChoiceTest(currentTarget);
          }
          setResumeChoiceSession(existingSession);
        }}
      />

      {/* Structure & Answer Key Inspector Modal for My Tests */}
      {inspectVerification && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="w-full max-w-4xl max-h-[92vh] overflow-y-auto rounded-3xl">
            <ReadingStructureConfirmCard
              verification={inspectVerification}
              onUpdated={(next) => {
                setInspectVerification(next);
                fetchMyTests();
              }}
              onResetUpload={() => setInspectVerification(null)}
            />
          </div>
        </div>
      )}

      <ConfirmationModal
        isOpen={Boolean(deleteTargetId)}
        onClose={() => setDeleteTargetId(null)}
        onConfirm={handleConfirmDelete}
        title="Xóa đề Reading này?"
        message="Đề và các câu hỏi liên quan sẽ bị xóa khỏi danh sách của bạn."
        confirmText="Xóa đề"
        cancelText="Hủy"
        confirmVariant="danger"
        isLoading={deleting}
      />
    </div>
  );
}
