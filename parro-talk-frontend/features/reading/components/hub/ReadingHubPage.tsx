"use client";

import React, { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  BookOpen,
  BookOpenCheck,
  Clock,
  FileText,
  GraduationCap,
  History,
  Layers,
  Loader2,
  Menu,
  Play,
  PlusCircle,
  Search,
  Sparkles,
  Trash2,
} from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import ConfirmationModal from "@/components/ui/ConfirmationModal";
import { readingService } from "../../services/readingService";
import type {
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
import { ReadingStructureConfirmCard } from "../upload/ReadingStructureConfirmCard";

type HubTab = "CATALOG" | "MY_TESTS" | "HISTORY";

export function ReadingHubPage() {
  const { isAuthenticated } = useAuth();
  const { openMobileMenu } = useUI();
  const router = useRouter();

  const [activeTab, setActiveTab] = useState<HubTab>("CATALOG");
  const [search, setSearch] = useState("");
  const [testTypeFilter, setTestTypeFilter] = useState<"" | ReadingTestType>("");
  const [passageCountFilter, setPassageCountFilter] = useState<"" | "1" | "3">("");
  const [questionTypeFilter, setQuestionTypeFilter] = useState<string>("");

  const [publicTests, setPublicTests] = useState<ReadingTestSummaryDto[]>([]);
  const [myTests, setMyTests] = useState<ReadingTestSummaryDto[]>([]);
  const [sessions, setSessions] = useState<ReadingSessionSummaryDto[]>([]);
  const [activeSessions, setActiveSessions] = useState<ReadingSessionSummaryDto[]>([]);

  const [loadingPublic, setLoadingPublic] = useState(true);
  const [loadingMy, setLoadingMy] = useState(false);
  const [loadingHistory, setLoadingHistory] = useState(false);

  const [startTarget, setStartTarget] = useState<StartReadingTarget | null>(null);
  const [inspectVerification, setInspectVerification] =
    useState<ReadingStructureVerificationDto | null>(null);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [deleting, setDeleting] = useState(false);

  const fetchPublicTests = useCallback(async () => {
    setLoadingPublic(true);
    try {
      const res = await readingService.listPublicTests({
        testType: testTypeFilter || undefined,
        passageCount: passageCountFilter ? Number(passageCountFilter) : undefined,
        questionType: questionTypeFilter || undefined,
        search: search.trim() || undefined,
        page: 0,
        size: 24,
      });
      setPublicTests(res.content ?? []);
    } catch {
      setPublicTests([]);
    } finally {
      setLoadingPublic(false);
    }
  }, [testTypeFilter, passageCountFilter, questionTypeFilter, search]);

  const fetchMyTests = useCallback(async () => {
    if (!isAuthenticated) {
      setMyTests([]);
      return;
    }
    setLoadingMy(true);
    try {
      const res = await readingService.listMyTests(0, 30);
      setMyTests(res.content ?? []);
    } catch {
      setMyTests([]);
    } finally {
      setLoadingMy(false);
    }
  }, [isAuthenticated]);

  const fetchSessions = useCallback(async () => {
    if (!isAuthenticated) {
      setSessions([]);
      setActiveSessions([]);
      return;
    }
    setLoadingHistory(true);
    try {
      const [historyRes, activeRes] = await Promise.all([
        readingService.listMySessions(0, 20),
        readingService.listActiveSessions(),
      ]);
      setSessions(historyRes.content ?? []);
      setActiveSessions(activeRes ?? []);
    } catch {
      setSessions([]);
    } finally {
      setLoadingHistory(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    fetchPublicTests();
  }, [fetchPublicTests]);

  useEffect(() => {
    if (isAuthenticated) {
      fetchMyTests();
      fetchSessions();
    }
  }, [isAuthenticated, fetchMyTests, fetchSessions]);

  const openStartForTest = (t: ReadingTestSummaryDto) => {
    setStartTarget({
      testId: t.id,
      title: t.title,
      testType: t.testType,
      passageCount: t.passageCount,
      totalQuestions: t.totalQuestions,
      recommendedTimeMinutes: t.recommendedTimeMinutes,
      answerSource: t.answerSource,
    });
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
    setDeleting(true);
    try {
      await readingService.deleteTest(deleteTargetId);
      setMyTests((prev) => prev.filter((t) => t.id !== deleteTargetId));
      setDeleteTargetId(null);
    } finally {
      setDeleting(false);
    }
  };

  const renderTestCard = (test: ReadingTestSummaryDto, isMyLibrary: boolean) => {
    const ansBadge = formatAnswerSourceLabel(test.answerSource);
    return (
      <div
        key={test.id}
        className="group bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-5 shadow-sm hover:shadow-md hover:border-brand-300 dark:hover:border-emerald-700 transition-all flex flex-col justify-between gap-4"
      >
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="px-2.5 py-0.5 rounded-full text-[11px] font-bold bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800">
                {formatTestTypeLabel(test.testType)}
              </span>
              <span className="px-2.5 py-0.5 rounded-full text-[11px] font-bold bg-slate-100 dark:bg-slate-800 text-ink-700 dark:text-slate-300">
                {test.passageCount >= 3 ? `Full Test (${test.passageCount} Passages)` : `${test.passageCount} Passage`}
              </span>
            </div>
            <span
              className={`px-2 py-0.5 rounded-full text-[11px] font-bold ${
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

          <div>
            <h3 className="text-base font-extrabold text-ink-900 dark:text-slate-100 group-hover:text-brand-700 dark:group-hover:text-emerald-300 transition-colors line-clamp-2">
              {test.title}
            </h3>
            {test.description && (
              <p className="text-xs text-ink-500 dark:text-slate-400 mt-1.5 line-clamp-2 leading-relaxed">
                {test.description}
              </p>
            )}
          </div>

          <div className="flex flex-wrap gap-1.5">
            {test.questionTypeTags.slice(0, 3).map((tag) => (
              <span
                key={tag}
                className="px-2 py-0.5 rounded-lg text-[10px] font-semibold bg-ink-50 dark:bg-slate-800 text-ink-600 dark:text-slate-300"
              >
                {formatQuestionTypeLabel(tag)}
              </span>
            ))}
            {test.questionTypeTags.length > 3 && (
              <span className="px-2 py-0.5 rounded-lg text-[10px] font-semibold bg-ink-50 dark:bg-slate-800 text-ink-500">
                +{test.questionTypeTags.length - 3} dạng
              </span>
            )}
          </div>
        </div>

        <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between gap-2">
          <div className="flex items-center gap-3 text-xs font-semibold text-ink-500 dark:text-slate-400">
            <span className="inline-flex items-center gap-1">
              <Layers className="w-3.5 h-3.5" />
              {test.totalQuestions} câu
            </span>
            <span className="inline-flex items-center gap-1">
              <Clock className="w-3.5 h-3.5" />
              {test.recommendedTimeMinutes}p
            </span>
          </div>

          <div className="flex items-center gap-1.5">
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
                  <Trash2 className="w-4 h-4" />
                </button>
              </>
            )}
            <button
              type="button"
              onClick={() => openStartForTest(test)}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-extrabold bg-brand-600 hover:bg-brand-700 text-white shadow-sm"
            >
              <Play className="w-3.5 h-3.5" />
              Làm bài
            </button>
          </div>
        </div>
      </div>
    );
  };

  return (
    <div className="min-h-screen bg-[#F8FAF9] dark:bg-slate-950 pb-16">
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
              <div className="w-9 h-9 rounded-2xl bg-brand-100 dark:bg-emerald-950 text-brand-700 dark:text-emerald-300 flex items-center justify-center">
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
              className="inline-flex items-center gap-2 px-4 py-2 rounded-2xl text-xs sm:text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white shadow-sm transition-all"
            >
              <PlusCircle className="w-4 h-4" />
              Upload đề muốn luyện
            </Link>
            {isAuthenticated ? (
              <UserMenu />
            ) : (
              <Link
                href="/login"
                className="px-4 py-2 rounded-2xl text-xs sm:text-sm font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-800 dark:text-slate-100 hover:border-brand-400 transition-colors"
              >
                Đăng nhập
              </Link>
            )}
          </div>
        </div>
      </header>

      <main className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 pt-6 space-y-6">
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
              <GraduationCap className="w-4 h-4 text-brand-600" />
              Chế độ 1: Thi thật 100%
            </div>
            <div className="px-4 py-2.5 rounded-2xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 flex items-center gap-2 text-xs font-bold text-ink-800 dark:text-slate-200">
              <BookOpenCheck className="w-4 h-4 text-brand-600" />
              Chế độ 2: Thi + Tra từ điển
            </div>
          </div>
        </section>

        {/* Active In-Progress Sessions Resume Strip */}
        {activeSessions.length > 0 && (
          <section className="rounded-3xl bg-amber-50/90 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/70 p-4 sm:p-5 space-y-3">
            <div className="flex items-center gap-2 text-sm font-extrabold text-amber-900 dark:text-amber-200">
              <Sparkles className="w-4 h-4 text-amber-600" />
              Bạn có {activeSessions.length} bài đang làm dở (đã tự động lưu nháp)
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
              {activeSessions.map((s) => (
                <div
                  key={s.sessionId}
                  className="bg-white dark:bg-slate-900 rounded-2xl border border-amber-200/80 dark:border-amber-800/50 p-3.5 flex items-center justify-between gap-3"
                >
                  <div className="min-w-0">
                    <p className="text-xs font-bold text-amber-700 dark:text-amber-300">
                      {s.mode === "EXAM" ? "Chế độ 1 · Thi thật" : "Chế độ 2 · Từ điển"} · Passage{" "}
                      {s.selectedPassages.join(", ")}
                    </p>
                    <p className="text-sm font-bold text-ink-900 dark:text-slate-100 truncate">
                      {s.testTitle}
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => router.push(`/reading/session/${s.sessionId}`)}
                    className="shrink-0 px-3.5 py-2 rounded-xl text-xs font-extrabold bg-amber-500 hover:bg-amber-600 text-white"
                  >
                    Làm tiếp
                  </button>
                </div>
              ))}
            </div>
          </section>
        )}

        {/* Navigation Tabs */}
        <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-3">
          <div className="flex flex-wrap gap-2">
            {(
              [
                { id: "CATALOG", label: "Kho đề mẫu IELTS", icon: BookOpen },
                { id: "MY_TESTS", label: `Đề tải lên của tôi (${myTests.length})`, icon: FileText },
                { id: "HISTORY", label: "Lịch sử & Kết quả", icon: History },
              ] as const
            ).map((tab) => (
              <button
                key={tab.id}
                type="button"
                onClick={() => setActiveTab(tab.id)}
                className={`inline-flex items-center gap-2 px-4 py-2.5 rounded-2xl text-sm font-bold transition-all ${
                  activeTab === tab.id
                    ? "bg-brand-600 text-white shadow-sm"
                    : "bg-white dark:bg-slate-900 text-ink-600 dark:text-slate-300 border border-slate-200 dark:border-slate-800 hover:border-brand-300"
                }`}
              >
                <tab.icon className="w-4 h-4" />
                {tab.label}
              </button>
            ))}
          </div>
        </div>

        {/* Tab Content */}
        {activeTab === "CATALOG" && (
          <div className="space-y-5">
            {/* Filters */}
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
              <div className="relative">
                <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
                <input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Tìm kiếm đề Reading..."
                  className="w-full pl-10 pr-4 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-sm"
                />
              </div>
              <select
                value={testTypeFilter}
                onChange={(e) => setTestTypeFilter(e.target.value as "" | ReadingTestType)}
                className="px-3.5 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-sm font-semibold"
              >
                <option value="">Tất cả loại đề (Academic &amp; GT)</option>
                <option value="ACADEMIC">Academic</option>
                <option value="GENERAL_TRAINING">General Training</option>
              </select>
              <select
                value={passageCountFilter}
                onChange={(e) => setPassageCountFilter(e.target.value as "" | "1" | "3")}
                className="px-3.5 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-sm font-semibold"
              >
                <option value="">Tất cả độ dài</option>
                <option value="3">Full Test (3 Passages)</option>
                <option value="1">Bài đọc lẻ (1 Passage)</option>
              </select>
              <select
                value={questionTypeFilter}
                onChange={(e) => setQuestionTypeFilter(e.target.value)}
                className="px-3.5 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-sm font-semibold"
              >
                <option value="">Tất cả dạng câu hỏi</option>
                {Object.entries(QUESTION_TYPE_LABELS).map(([k, label]) => (
                  <option key={k} value={k}>
                    {label}
                  </option>
                ))}
              </select>
            </div>

            {loadingPublic ? (
              <div className="py-16 flex items-center justify-center gap-2 text-brand-600 font-semibold">
                <Loader2 className="w-5 h-5 animate-spin" />
                Đang tải kho đề mẫu...
              </div>
            ) : publicTests.length === 0 ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center text-ink-500">
                Không tìm thấy đề phù hợp bộ lọc hiện tại.
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                {publicTests.map((t) => renderTestCard(t, false))}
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
            ) : loadingMy ? (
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
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
                {myTests.map((t) => renderTestCard(t, true))}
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
            ) : loadingHistory ? (
              <div className="py-16 flex items-center justify-center gap-2 text-brand-600 font-semibold">
                <Loader2 className="w-5 h-5 animate-spin" />
                Đang tải lịch sử...
              </div>
            ) : sessions.length === 0 ? (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-10 text-center text-ink-500">
                Bạn chưa hoàn thành bài luyện Reading nào.
              </div>
            ) : (
              <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 overflow-hidden">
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
                          <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-amber-100 text-amber-800">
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
            )}
          </div>
        )}
      </main>

      <StartReadingModal target={startTarget} onClose={() => setStartTarget(null)} />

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
