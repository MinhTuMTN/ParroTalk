"use client";

import React, { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import {
  ChevronLeft,
  ChevronRight,
  Clock,
  FileAudio,
  FolderOpen,
  Headphones,
  History,
  Layers,
  Loader2,
  Menu,
  Play,
  PlusCircle,
  RotateCcw,
  Search,
  Trash2,
  X,
} from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import ConfirmationModal from "@/components/ui/ConfirmationModal";
import { listeningService } from "../../services/listeningService";
import type {
  ListeningCategoryCountDto,
  ListeningSessionSummaryDto,
  ListeningStructureVerificationDto,
  ListeningTestSummaryDto,
} from "../../types/listening";
import {
  LISTENING_QUESTION_TYPE_LABELS,
  formatClockSeconds,
  formatListeningAnswerSourceLabel,
  formatListeningQuestionTypeLabel,
  formatTranscriptStatusLabel,
} from "../../utils/listeningLabels";
import { StartListeningModal, type StartListeningTarget } from "./StartListeningModal";
import { ListeningStructureConfirmCard } from "../upload/ListeningStructureConfirmCard";

type HubTab = "CATALOG" | "MY_TESTS" | "HISTORY";

const CATALOG_PAGE_SIZE = 12;
const MY_TESTS_PAGE_SIZE = 12;
const HISTORY_PAGE_SIZE = 10;
const CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"] as const;

function parseTabParam(raw: string | null): HubTab {
  if (raw === "MY_TESTS" || raw === "HISTORY") return raw;
  return "CATALOG";
}

function parsePageParam(raw: string | null): number {
  const num = Number(raw);
  if (Number.isInteger(num) && num >= 1) return num - 1;
  return 0;
}

export function ListeningHubPage() {
  const { isAuthenticated } = useAuth();
  const { openMobileMenu } = useUI();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const initialTab = parseTabParam(searchParams.get("tab"));
  const initialPage = parsePageParam(searchParams.get("page"));

  const [activeTab, setActiveTab] = useState<HubTab>(initialTab);
  const [search, setSearch] = useState(searchParams.get("search") ?? "");
  const [debouncedSearch, setDebouncedSearch] = useState(searchParams.get("search") ?? "");
  const [categoryFilter, setCategoryFilter] = useState(searchParams.get("category") ?? "");
  const [cefrFilter, setCefrFilter] = useState(searchParams.get("cefrLevel") ?? "");
  const [partCountFilter, setPartCountFilter] = useState(searchParams.get("partCount") ?? "");
  const [questionTypeFilter, setQuestionTypeFilter] = useState(searchParams.get("questionType") ?? "");

  const [catalogPage, setCatalogPage] = useState(initialTab === "CATALOG" ? initialPage : 0);
  const [myTestsPage, setMyTestsPage] = useState(initialTab === "MY_TESTS" ? initialPage : 0);
  const [historyPage, setHistoryPage] = useState(initialTab === "HISTORY" ? initialPage : 0);

  const [categories, setCategories] = useState<ListeningCategoryCountDto[]>([]);
  const [publicTests, setPublicTests] = useState<ListeningTestSummaryDto[]>([]);
  const [catalogTotal, setCatalogTotal] = useState(0);
  const [catalogTotalPages, setCatalogTotalPages] = useState(0);

  const [myTests, setMyTests] = useState<ListeningTestSummaryDto[]>([]);
  const [myTestsTotal, setMyTestsTotal] = useState(0);
  const [myTestsTotalPages, setMyTestsTotalPages] = useState(0);
  const [myTestsLoaded, setMyTestsLoaded] = useState(false);

  const [sessions, setSessions] = useState<ListeningSessionSummaryDto[]>([]);
  const [historyTotalPages, setHistoryTotalPages] = useState(0);
  const [activeSessions, setActiveSessions] = useState<ListeningSessionSummaryDto[]>([]);

  const [loadingPublic, setLoadingPublic] = useState(true);
  const [loadingMy, setLoadingMy] = useState(false);
  const [loadingHistory, setLoadingHistory] = useState(false);

  const [startTarget, setStartTarget] = useState<StartListeningTarget | null>(null);
  const [inspectVerification, setInspectVerification] =
    useState<ListeningStructureVerificationDto | null>(null);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [deleting, setDeleting] = useState(false);

  const prevSearchRef = useRef(debouncedSearch);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedSearch(search);
      if (prevSearchRef.current !== search) {
        prevSearchRef.current = search;
        setCatalogPage(0);
      }
    }, 300);
    return () => window.clearTimeout(t);
  }, [search]);

  useEffect(() => {
    const params = new URLSearchParams();
    if (activeTab !== "CATALOG") params.set("tab", activeTab);
    if (activeTab === "CATALOG") {
      if (categoryFilter) params.set("category", categoryFilter);
      if (cefrFilter) params.set("cefrLevel", cefrFilter);
      if (partCountFilter) params.set("partCount", partCountFilter);
      if (questionTypeFilter) params.set("questionType", questionTypeFilter);
      if (debouncedSearch.trim()) params.set("search", debouncedSearch.trim());
      if (catalogPage > 0) params.set("page", String(catalogPage + 1));
    } else if (activeTab === "MY_TESTS" && myTestsPage > 0) {
      params.set("page", String(myTestsPage + 1));
    } else if (activeTab === "HISTORY" && historyPage > 0) {
      params.set("page", String(historyPage + 1));
    }
    const qs = params.toString();
    const cur = typeof window !== "undefined" ? window.location.search.replace(/^\?/, "") : "";
    if (qs !== cur) {
      router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
    }
  }, [
    activeTab,
    categoryFilter,
    cefrFilter,
    partCountFilter,
    questionTypeFilter,
    debouncedSearch,
    catalogPage,
    myTestsPage,
    historyPage,
    pathname,
    router,
  ]);

  useEffect(() => {
    if (!isAuthenticated) return;
    listeningService
      .listPublicCategories()
      .then((list) => setCategories(list))
      .catch(() => setCategories([]));
    listeningService
      .listActiveSessions()
      .then((list) => setActiveSessions(list))
      .catch(() => setActiveSessions([]));
  }, [isAuthenticated]);

  const fetchPublicTests = useCallback(async () => {
    if (!isAuthenticated) {
      setLoadingPublic(false);
      return;
    }
    setLoadingPublic(true);
    try {
      const res = await listeningService.listPublicTests({
        search: debouncedSearch.trim() || undefined,
        category: categoryFilter || undefined,
        cefrLevel: cefrFilter || undefined,
        partCount: partCountFilter ? Number(partCountFilter) : undefined,
        questionType: questionTypeFilter || undefined,
        page: catalogPage,
        size: CATALOG_PAGE_SIZE,
      });
      setPublicTests(res.content ?? []);
      setCatalogTotal(res.totalElements ?? 0);
      setCatalogTotalPages(res.totalPages ?? 0);
    } catch {
      setPublicTests([]);
    } finally {
      setLoadingPublic(false);
    }
  }, [
    isAuthenticated,
    debouncedSearch,
    categoryFilter,
    cefrFilter,
    partCountFilter,
    questionTypeFilter,
    catalogPage,
  ]);

  const fetchMyTests = useCallback(async () => {
    if (!isAuthenticated) return;
    setLoadingMy(true);
    try {
      const res = await listeningService.listMyTests(myTestsPage, MY_TESTS_PAGE_SIZE);
      setMyTests(res.content ?? []);
      setMyTestsTotal(res.totalElements ?? 0);
      setMyTestsTotalPages(res.totalPages ?? 0);
    } catch {
      setMyTests([]);
    } finally {
      setLoadingMy(false);
      setMyTestsLoaded(true);
    }
  }, [isAuthenticated, myTestsPage]);

  const fetchHistory = useCallback(async () => {
    if (!isAuthenticated) return;
    setLoadingHistory(true);
    try {
      const res = await listeningService.listMySessions(historyPage, HISTORY_PAGE_SIZE);
      setSessions(res.content ?? []);
      setHistoryTotalPages(res.totalPages ?? 0);
    } catch {
      setSessions([]);
    } finally {
      setLoadingHistory(false);
    }
  }, [isAuthenticated, historyPage]);

  useEffect(() => {
    if (activeTab === "CATALOG") fetchPublicTests();
    else if (activeTab === "MY_TESTS") fetchMyTests();
    else fetchHistory();
  }, [activeTab, fetchPublicTests, fetchMyTests, fetchHistory]);

  const openStartModal = (test: ListeningTestSummaryDto) => {
    setStartTarget({
      testId: test.id,
      title: test.title,
      partCount: test.partCount,
      totalQuestions: test.totalQuestions,
      audioDurationSeconds: test.audioDurationSeconds,
      answerSource: test.answerSource,
    });
  };

  const handleConfirmDelete = async () => {
    if (!deleteTargetId) return;
    setDeleting(true);
    try {
      await listeningService.deleteTest(deleteTargetId);
      setDeleteTargetId(null);
      fetchMyTests();
      fetchPublicTests();
    } finally {
      setDeleting(false);
    }
  };

  const renderBadgeTone = (tone: "emerald" | "amber" | "sky" | "rose" | "slate") => {
    switch (tone) {
      case "emerald":
        return "bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border-emerald-200 dark:border-emerald-800";
      case "amber":
        return "bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border-amber-200 dark:border-amber-800";
      case "sky":
        return "bg-sky-50 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border-sky-200 dark:border-sky-800";
      case "rose":
        return "bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border-rose-200 dark:border-rose-800";
      default:
        return "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border-slate-200 dark:border-slate-700";
    }
  };

  const renderTestCard = (test: ListeningTestSummaryDto, owned = false) => {
    const ansBadge = formatListeningAnswerSourceLabel(test.answerSource);
    const trBadge = formatTranscriptStatusLabel(test.transcriptStatus);
    return (
      <div
        key={test.id}
        className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-5 flex flex-col justify-between gap-4 hover:border-brand-400 hover:shadow-md transition-all"
      >
        <div className="space-y-3">
          <div className="flex flex-wrap items-center gap-1.5">
            {test.category && (
              <span className="px-2.5 py-0.5 rounded-full text-[11px] font-bold bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                {test.category}
              </span>
            )}
            {test.cefrLevel && (
              <span className="px-2 py-0.5 rounded-full text-[11px] font-bold bg-sky-50 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border border-sky-200 dark:border-sky-800">
                {test.cefrLevel}
              </span>
            )}
            <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold border ${renderBadgeTone(ansBadge.tone)}`}>
              {ansBadge.label}
            </span>
            <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold border ${renderBadgeTone(trBadge.tone)}`}>
              {trBadge.label}
            </span>
          </div>

          <h3 className="text-base font-extrabold text-ink-900 dark:text-slate-100 line-clamp-2">
            {test.title}
          </h3>

          <div className="flex flex-wrap items-center gap-3 text-xs font-semibold text-ink-500 dark:text-slate-400">
            <span className="inline-flex items-center gap-1">
              <Layers className="w-3.5 h-3.5" /> {test.partCount} Parts
            </span>
            <span className="inline-flex items-center gap-1">
              <Headphones className="w-3.5 h-3.5" /> {test.totalQuestions} câu
            </span>
            <span className="inline-flex items-center gap-1">
              <Clock className="w-3.5 h-3.5" /> {formatClockSeconds(test.audioDurationSeconds)}
            </span>
          </div>

          {test.questionTypeTags.length > 0 && (
            <div className="flex flex-wrap gap-1">
              {test.questionTypeTags.slice(0, 3).map((tag) => (
                <span
                  key={tag}
                  className="px-2 py-0.5 rounded-lg bg-slate-100 dark:bg-slate-800 text-[10px] font-semibold text-slate-600 dark:text-slate-300"
                >
                  {formatListeningQuestionTypeLabel(tag)}
                </span>
              ))}
              {test.questionTypeTags.length > 3 && (
                <span className="px-2 py-0.5 rounded-lg bg-slate-100 dark:bg-slate-800 text-[10px] font-bold text-slate-500">
                  +{test.questionTypeTags.length - 3}
                </span>
              )}
            </div>
          )}
        </div>

        <div className="flex items-center justify-between gap-2 pt-3 border-t border-slate-100 dark:border-slate-800">
          <button
            type="button"
            onClick={() => openStartModal(test)}
            className="flex-1 inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold transition-colors"
          >
            <Play className="w-3.5 h-3.5 fill-current" /> Bắt đầu làm bài
          </button>

          {owned && (
            <div className="flex items-center gap-1">
              <button
                type="button"
                onClick={async () => {
                  const summary = await listeningService.getVerificationSummary(test.id);
                  setInspectVerification(summary);
                }}
                className="px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-bold hover:border-brand-400"
              >
                Chi tiết
              </button>
              <button
                type="button"
                onClick={() => setDeleteTargetId(test.id)}
                aria-label="Xóa đề Listening"
                className="p-2.5 rounded-xl text-rose-500 hover:bg-rose-50 dark:hover:bg-rose-950/40"
              >
                <Trash2 className="w-4 h-4" />
              </button>
            </div>
          )}
        </div>
      </div>
    );
  };

  return (
    <div className="min-h-screen bg-[#F8FAF9] dark:bg-slate-950 pb-16">
      {/* Top Bar */}
      <div className="sticky top-0 z-30 bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border-b border-slate-200/80 dark:border-slate-800">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 py-3.5 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={openMobileMenu}
              className="lg:hidden p-2 rounded-xl text-slate-600 dark:text-slate-300"
              aria-label="Mở menu"
            >
              <Menu className="w-5 h-5" />
            </button>
            <div className="flex items-center gap-2.5 min-w-0">
              <div className="w-9 h-9 rounded-2xl bg-brand-600 text-white flex items-center justify-center shrink-0">
                <Headphones className="w-5 h-5" />
              </div>
              <div className="min-w-0">
                <h1 className="text-base sm:text-lg font-extrabold text-ink-900 dark:text-slate-100 truncate">
                  IELTS Listening Studio
                </h1>
                <p className="hidden sm:block text-xs text-ink-500 dark:text-slate-400">
                  Mô phỏng phòng thi máy IDP / Inspera &amp; chế độ luyện nghe đồng bộ Transcript
                </p>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2.5 shrink-0">
            <Link
              href="/listening/upload"
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs sm:text-sm font-bold shadow-sm"
            >
              <PlusCircle className="w-4 h-4" />
              <span className="hidden sm:inline">Upload đề Listening</span>
            </Link>
            {isAuthenticated ? (
              <UserMenu />
            ) : (
              <Link
                href="/login"
                className="px-4 py-2 rounded-xl text-xs sm:text-sm font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                Đăng nhập
              </Link>
            )}
          </div>
        </div>
      </div>

      <div className="max-w-7xl mx-auto px-4 sm:px-6 pt-6 space-y-6">
        {!isAuthenticated && (
          <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-8 text-center space-y-3">
            <p className="text-lg font-extrabold">Đăng nhập để truy cập Kho đề IELTS Listening</p>
            <p className="text-sm text-ink-500">
              Trải nghiệm phòng thi chuẩn IDP/Inspera (Test Sound, khóa tua, 2 phút kiểm tra) hoặc chế độ luyện tập kèm Transcript đồng bộ.
            </p>
            <Link
              href="/login"
              className="inline-flex items-center gap-2 px-6 py-2.5 rounded-xl bg-brand-600 text-white text-sm font-bold"
            >
              Đăng nhập ngay
            </Link>
          </div>
        )}

        {isAuthenticated && activeSessions.length > 0 && (
          <div className="bg-gradient-to-r from-emerald-50 to-sky-50 dark:from-emerald-950/40 dark:to-slate-900 rounded-3xl border border-emerald-200 dark:border-emerald-800/60 p-4 flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <RotateCcw className="w-5 h-5 text-emerald-600 shrink-0" />
              <div>
                <p className="text-xs font-extrabold uppercase tracking-wider text-emerald-700 dark:text-emerald-300">
                  Phiên đang làm dở
                </p>
                <p className="text-sm font-bold text-slate-900 dark:text-slate-100">
                  {activeSessions[0].testTitle} ({activeSessions[0].mode === "EXAM" ? "Thi thật IDP" : "Luyện tập"})
                </p>
              </div>
            </div>
            <Link
              href={`/listening/session/${activeSessions[0].sessionId}`}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-extrabold"
            >
              <Play className="w-3.5 h-3.5 fill-current" /> Tiếp tục làm bài
            </Link>
          </div>
        )}

        {isAuthenticated && inspectVerification ? (
          <ListeningStructureConfirmCard
            verification={inspectVerification}
            onUpdated={setInspectVerification}
            onResetUpload={() => setInspectVerification(null)}
          />
        ) : isAuthenticated ? (
          <>
            {/* Tabs */}
            <div className="inline-flex p-1 rounded-2xl bg-slate-200/70 dark:bg-slate-800">
              {(
                [
                  { id: "CATALOG", label: `Kho đề chuẩn (${catalogTotal})`, icon: FileAudio },
                  { id: "MY_TESTS", label: myTestsLoaded ? `Đề của tôi (${myTestsTotal})` : "Đề của tôi", icon: FolderOpen },
                  { id: "HISTORY", label: "Lịch sử làm bài", icon: History },
                ] as const
              ).map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs sm:text-sm font-bold transition-all ${
                    activeTab === tab.id
                      ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                      : "text-ink-600 dark:text-slate-400"
                  }`}
                >
                  <tab.icon className="w-4 h-4" />
                  {tab.label}
                </button>
              ))}
            </div>

            {activeTab === "CATALOG" && (
              <div className="space-y-5">
                {/* Filters */}
                <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-4 space-y-3">
                  <div className="flex flex-wrap items-center gap-3">
                    <div className="relative flex-1 min-w-[220px]">
                      <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
                      <input
                        value={search}
                        onChange={(e) => setSearch(e.target.value)}
                        placeholder="Tìm kiếm đề IELTS Listening..."
                        className="w-full pl-10 pr-8 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 text-xs sm:text-sm"
                      />
                      {search && (
                        <button
                          type="button"
                          onClick={() => setSearch("")}
                          aria-label="Xóa tìm kiếm"
                          className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600"
                        >
                          <X className="w-4 h-4" />
                        </button>
                      )}
                    </div>

                    <select
                      aria-label="Lọc số Part"
                      value={partCountFilter}
                      onChange={(e) => {
                        setPartCountFilter(e.target.value);
                        setCatalogPage(0);
                      }}
                      className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs font-bold"
                    >
                      <option value="">Tất cả số Part</option>
                      <option value="4">Full 4 Parts</option>
                      <option value="2">2 Parts</option>
                      <option value="1">1 Part</option>
                    </select>

                    <select
                      aria-label="Lọc CEFR"
                      value={cefrFilter}
                      onChange={(e) => {
                        setCefrFilter(e.target.value);
                        setCatalogPage(0);
                      }}
                      className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs font-bold"
                    >
                      <option value="">Tất cả CEFR</option>
                      {CEFR_LEVELS.map((lvl) => (
                        <option key={lvl} value={lvl}>
                          {lvl}
                        </option>
                      ))}
                    </select>

                    <select
                      aria-label="Lọc dạng câu hỏi"
                      value={questionTypeFilter}
                      onChange={(e) => {
                        setQuestionTypeFilter(e.target.value);
                        setCatalogPage(0);
                      }}
                      className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs font-bold"
                    >
                      <option value="">Mọi dạng câu hỏi</option>
                      {Object.entries(LISTENING_QUESTION_TYPE_LABELS).map(([k, v]) => (
                        <option key={k} value={k}>
                          {v}
                        </option>
                      ))}
                    </select>
                  </div>

                  {categories.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      <button
                        type="button"
                        onClick={() => {
                          setCategoryFilter("");
                          setCatalogPage(0);
                        }}
                        className={`px-3 py-1 rounded-full text-xs font-bold border ${
                          !categoryFilter
                            ? "bg-brand-600 text-white border-brand-600"
                            : "bg-slate-50 dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                        }`}
                      >
                        Tất cả chủ đề
                      </button>
                      {categories.map((cat) => (
                        <button
                          key={cat.category}
                          type="button"
                          onClick={() => {
                            setCategoryFilter(cat.category);
                            setCatalogPage(0);
                          }}
                          className={`px-3 py-1 rounded-full text-xs font-bold border ${
                            categoryFilter === cat.category
                              ? "bg-brand-600 text-white border-brand-600"
                              : "bg-slate-50 dark:bg-slate-800 border-slate-200 dark:border-slate-700"
                          }`}
                        >
                          {cat.category} ({cat.testCount})
                        </button>
                      ))}
                    </div>
                  )}
                </div>

                {loadingPublic ? (
                  <div className="flex items-center justify-center py-16 gap-2 text-brand-600 font-bold">
                    <Loader2 className="w-5 h-5 animate-spin" /> Đang tải kho đề...
                  </div>
                ) : publicTests.length === 0 ? (
                  <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-12 text-center space-y-2">
                    <p className="text-base font-bold">Chưa có đề Listening phù hợp bộ lọc</p>
                    <p className="text-xs text-ink-500">Thử đổi từ khóa lọc hoặc tự upload đề Listening mới.</p>
                  </div>
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                    {publicTests.map((t) => renderTestCard(t))}
                  </div>
                )}

                {catalogTotalPages > 1 && (
                  <div className="flex items-center justify-center gap-2 pt-2">
                    <button
                      type="button"
                      disabled={catalogPage === 0}
                      onClick={() => setCatalogPage((p) => Math.max(0, p - 1))}
                      className="p-2 rounded-xl border bg-white dark:bg-slate-900 disabled:opacity-40"
                    >
                      <ChevronLeft className="w-4 h-4" />
                    </button>
                    <span className="text-xs font-bold px-2">
                      Trang {catalogPage + 1} / {catalogTotalPages}
                    </span>
                    <button
                      type="button"
                      disabled={catalogPage >= catalogTotalPages - 1}
                      onClick={() => setCatalogPage((p) => p + 1)}
                      className="p-2 rounded-xl border bg-white dark:bg-slate-900 disabled:opacity-40"
                    >
                      <ChevronRight className="w-4 h-4" />
                    </button>
                  </div>
                )}
              </div>
            )}

            {activeTab === "MY_TESTS" && (
              <div className="space-y-4">
                {loadingMy ? (
                  <div className="flex items-center justify-center py-16 gap-2 text-brand-600 font-bold">
                    <Loader2 className="w-5 h-5 animate-spin" /> Đang tải đề của bạn...
                  </div>
                ) : myTests.length === 0 ? (
                  <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-12 text-center space-y-4">
                    <p className="text-base font-bold">Bạn chưa upload đề Listening nào</p>
                    <Link
                      href="/listening/upload"
                      className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-brand-600 text-white text-sm font-bold"
                    >
                      <PlusCircle className="w-4 h-4" /> Upload đề đầu tiên
                    </Link>
                  </div>
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                    {myTests.map((t) => renderTestCard(t, true))}
                  </div>
                )}

                {myTestsTotalPages > 1 && (
                  <div className="flex items-center justify-center gap-2 pt-2">
                    <button
                      type="button"
                      disabled={myTestsPage === 0}
                      onClick={() => setMyTestsPage((p) => Math.max(0, p - 1))}
                      className="p-2 rounded-xl border bg-white dark:bg-slate-900 disabled:opacity-40"
                    >
                      <ChevronLeft className="w-4 h-4" />
                    </button>
                    <span className="text-xs font-bold px-2">
                      Trang {myTestsPage + 1} / {myTestsTotalPages}
                    </span>
                    <button
                      type="button"
                      disabled={myTestsPage >= myTestsTotalPages - 1}
                      onClick={() => setMyTestsPage((p) => p + 1)}
                      className="p-2 rounded-xl border bg-white dark:bg-slate-900 disabled:opacity-40"
                    >
                      <ChevronRight className="w-4 h-4" />
                    </button>
                  </div>
                )}
              </div>
            )}

            {activeTab === "HISTORY" && (
              <div className="space-y-3">
                {loadingHistory ? (
                  <div className="flex items-center justify-center py-16 gap-2 text-brand-600 font-bold">
                    <Loader2 className="w-5 h-5 animate-spin" /> Đang tải lịch sử...
                  </div>
                ) : sessions.length === 0 ? (
                  <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-12 text-center">
                    <p className="text-base font-bold">Chưa có lịch sử luyện nghe nào</p>
                  </div>
                ) : (
                  sessions.map((s) => (
                    <div
                      key={s.sessionId}
                      className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 flex flex-wrap items-center justify-between gap-3"
                    >
                      <div className="space-y-1">
                        <div className="flex items-center gap-2">
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-slate-100 dark:bg-slate-800">
                            {s.mode === "EXAM" ? "Thi thật IDP" : "Luyện tập"}
                          </span>
                          <span
                            className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                              s.status === "SUBMITTED"
                                ? "bg-emerald-100 text-emerald-800"
                                : "bg-amber-100 text-amber-800"
                            }`}
                          >
                            {s.status === "SUBMITTED" ? "Đã nộp" : "Đang làm"}
                          </span>
                        </div>
                        <p className="text-sm font-extrabold">{s.testTitle}</p>
                        <p className="text-xs text-ink-500">
                          Parts: {s.selectedParts.join(", ")} · {formatClockSeconds(s.elapsedSeconds)}
                          {s.status === "SUBMITTED" && typeof s.estimatedBand === "number"
                            ? ` · ${s.correctCount}/${s.totalQuestions} (${s.accuracyPercent}%) · Band ${s.estimatedBand.toFixed(1)}`
                            : ""}
                        </p>
                      </div>
                      <Link
                        href={`/listening/session/${s.sessionId}`}
                        className="px-4 py-2 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold"
                      >
                        {s.status === "SUBMITTED" ? "Xem lại & dẫn chứng" : "Tiếp tục"}
                      </Link>
                    </div>
                  ))
                )}

                {historyTotalPages > 1 && (
                  <div className="flex items-center justify-center gap-2 pt-2">
                    <button
                      type="button"
                      disabled={historyPage === 0}
                      onClick={() => setHistoryPage((p) => Math.max(0, p - 1))}
                      className="p-2 rounded-xl border bg-white dark:bg-slate-900 disabled:opacity-40"
                    >
                      <ChevronLeft className="w-4 h-4" />
                    </button>
                    <span className="text-xs font-bold px-2">
                      Trang {historyPage + 1} / {historyTotalPages}
                    </span>
                    <button
                      type="button"
                      disabled={historyPage >= historyTotalPages - 1}
                      onClick={() => setHistoryPage((p) => p + 1)}
                      className="p-2 rounded-xl border bg-white dark:bg-slate-900 disabled:opacity-40"
                    >
                      <ChevronRight className="w-4 h-4" />
                    </button>
                  </div>
                )}
              </div>
            )}
          </>
        ) : null}
      </div>

      <StartListeningModal target={startTarget} onClose={() => setStartTarget(null)} />

      <ConfirmationModal
        isOpen={Boolean(deleteTargetId)}
        onClose={() => setDeleteTargetId(null)}
        onConfirm={handleConfirmDelete}
        title="Xóa đề Listening?"
        message="Đề và các phiên luyện tập liên quan sẽ bị xóa khỏi danh sách của bạn."
        confirmText="Xóa đề"
        confirmVariant="danger"
        isLoading={deleting}
      />
    </div>
  );
}
