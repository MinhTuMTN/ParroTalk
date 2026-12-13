"use client";

import React, { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  ArrowUpDown,
  Award,
  Calendar,
  ChevronLeft,
  ChevronRight,
  Clock,
  Eye,
  Headphones,
  History,
  Play,
  RotateCcw,
  Search,
  Sparkles,
  X,
} from "lucide-react";
import {
  lessonService,
  type DictationMode,
  type LessonHistorySort,
  type LessonHistorySummary,
} from "@/features/lesson/services/lessonService";

const PAGE_SIZE = 10;

const MODE_OPTIONS: { value: DictationMode | "ALL"; label: string }[] = [
  { value: "ALL", label: "Tất cả chế độ" },
  { value: "FULL", label: "Full Dictation" },
  { value: "EASY", label: "Điền từ · Dễ" },
  { value: "MEDIUM", label: "Điền từ · Trung bình" },
  { value: "HARD", label: "Điền từ · Khó" },
];

const SORT_OPTIONS: { value: LessonHistorySort; label: string }[] = [
  { value: "latest", label: "Gần nhất" },
  { value: "highest_score", label: "Điểm cao nhất" },
  { value: "lowest_score", label: "Điểm thấp nhất" },
];

export function formatDictationModeLabel(mode: DictationMode): string {
  switch (mode) {
    case "EASY":
      return "Điền từ · Dễ";
    case "MEDIUM":
      return "Điền từ · TB";
    case "HARD":
      return "Điền từ · Khó";
    case "FULL":
    default:
      return "Full Dictation";
  }
}

export function getModeBadgeClass(mode: DictationMode): string {
  switch (mode) {
    case "EASY":
      return "bg-emerald-50 text-emerald-700 border-emerald-200/80 dark:bg-emerald-950/60 dark:text-emerald-300 dark:border-emerald-800/60";
    case "MEDIUM":
      return "bg-sky-50 text-sky-700 border-sky-200/80 dark:bg-sky-950/60 dark:text-sky-300 dark:border-sky-800/60";
    case "HARD":
      return "bg-amber-50 text-amber-700 border-amber-200/80 dark:bg-amber-950/60 dark:text-amber-300 dark:border-amber-800/60";
    case "FULL":
    default:
      return "bg-indigo-50 text-indigo-700 border-indigo-200/80 dark:bg-indigo-950/60 dark:text-indigo-300 dark:border-indigo-800/60";
  }
}

export function getScoreColorClass(score: number): string {
  if (score >= 85) {
    return "text-emerald-600 dark:text-emerald-400";
  }
  if (score >= 65) {
    return "text-amber-600 dark:text-amber-400";
  }
  return "text-rose-600 dark:text-rose-400";
}

export function formatDateTimeVi(iso?: string | null): string {
  if (!iso) return "";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return "";
  return new Intl.DateTimeFormat("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
}

function formatDurationMinutes(seconds?: number | null): string | null {
  if (!seconds || seconds <= 0) return null;
  const mins = Math.ceil(seconds / 60);
  return `${mins} phút`;
}

interface LessonHistorySectionProps {
  onExploreLibrary?: () => void;
}

export default function LessonHistorySection({
  onExploreLibrary,
}: LessonHistorySectionProps) {
  const [searchInput, setSearchInput] = useState("");
  const [debouncedQuery, setDebouncedQuery] = useState("");
  const [selectedMode, setSelectedMode] = useState<DictationMode | "ALL">("ALL");
  const [sortBy, setSortBy] = useState<LessonHistorySort>("latest");
  const [page, setPage] = useState(0);

  const [items, setItems] = useState<LessonHistorySummary[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [hasError, setHasError] = useState(false);

  const requestIdRef = useRef(0);

  // Debounce search query
  useEffect(() => {
    const timer = setTimeout(() => {
      setDebouncedQuery(searchInput.trim());
      setPage(0);
    }, 300);
    return () => clearTimeout(timer);
  }, [searchInput]);

  const fetchHistory = useCallback(async () => {
    const reqId = ++requestIdRef.current;
    setLoading(true);
    setHasError(false);

    try {
      const data = await lessonService.getLessonHistory({
        q: debouncedQuery || undefined,
        mode: selectedMode === "ALL" ? undefined : selectedMode,
        sort: sortBy,
        page,
        size: PAGE_SIZE,
      });

      if (reqId !== requestIdRef.current) return;

      setItems(data?.content ?? []);
      setTotalElements(data?.totalElements ?? 0);
      setTotalPages(data?.totalPages ?? 0);
    } catch (error) {
      if (reqId !== requestIdRef.current) return;
      console.error("Failed to fetch lesson history:", error);
      setHasError(true);
    } finally {
      if (reqId === requestIdRef.current) {
        setLoading(false);
      }
    }
  }, [debouncedQuery, selectedMode, sortBy, page]);

  useEffect(() => {
    fetchHistory();
  }, [fetchHistory]);

  const hasActiveFilters = Boolean(debouncedQuery || selectedMode !== "ALL" || sortBy !== "latest");

  const handleResetFilters = () => {
    setSearchInput("");
    setDebouncedQuery("");
    setSelectedMode("ALL");
    setSortBy("latest");
    setPage(0);
  };

  return (
    <section className="max-w-6xl mx-auto px-4 md:px-8 space-y-6">
      {/* Filter & Sort Panel */}
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-4 sm:p-5 shadow-2xs space-y-4">
        <div className="flex flex-col md:flex-row md:items-center gap-3">
          {/* Search Input */}
          <div className="relative flex-1 min-w-0">
            <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Tìm kiếm bài học đã luyện..."
              className="w-full pl-10 pr-9 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-800/60 text-sm text-slate-800 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-emerald-500/30 focus:border-emerald-500 transition-all"
            />
            {searchInput && (
              <button
                type="button"
                onClick={() => setSearchInput("")}
                aria-label="Xóa từ khóa"
                className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            )}
          </div>

          {/* Sort Dropdown */}
          <div className="flex items-center gap-2 shrink-0">
            <div className="relative flex items-center">
              <ArrowUpDown className="w-4 h-4 text-slate-400 absolute left-3 pointer-events-none" />
              <select
                aria-label="Sắp xếp lịch sử"
                value={sortBy}
                onChange={(e) => {
                  setSortBy(e.target.value as LessonHistorySort);
                  setPage(0);
                }}
                className="pl-9 pr-8 py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-sm font-semibold text-slate-700 dark:text-slate-200 focus:outline-none focus:ring-2 focus:ring-emerald-500/30 focus:border-emerald-500 cursor-pointer"
              >
                {SORT_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>
          </div>
        </div>

        {/* Mode Filter Pills */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            {MODE_OPTIONS.map((opt) => {
              const active = selectedMode === opt.value;
              return (
                <button
                  key={opt.value}
                  type="button"
                  onClick={() => {
                    setSelectedMode(opt.value);
                    setPage(0);
                  }}
                  className={`px-3.5 py-1.5 rounded-full text-xs font-bold transition-all cursor-pointer border ${
                    active
                      ? "bg-emerald-600 text-white border-emerald-600 shadow-2xs"
                      : "bg-slate-50 dark:bg-slate-800/70 text-slate-600 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-emerald-300 hover:text-emerald-700 dark:hover:text-emerald-300"
                  }`}
                >
                  {opt.label}
                </button>
              );
            })}
          </div>

          {totalElements > 0 && !loading && (
            <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
              {totalElements} bài học đã hoàn thành
            </span>
          )}
        </div>
      </div>

      {/* Content Area */}
      {loading && items.length === 0 ? (
        <div className="space-y-3">
          {Array.from({ length: 4 }).map((_, idx) => (
            <div
              key={idx}
              className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/70 dark:border-slate-800 p-4 sm:p-5 flex items-center gap-4 animate-pulse"
            >
              <div className="w-20 h-16 sm:w-28 sm:h-20 rounded-2xl bg-slate-200/80 dark:bg-slate-800 shrink-0" />
              <div className="flex-1 space-y-2.5">
                <div className="h-4 w-2/3 rounded-lg bg-slate-200/80 dark:bg-slate-800" />
                <div className="h-3 w-1/2 rounded-lg bg-slate-100 dark:bg-slate-800/60" />
                <div className="h-3 w-1/3 rounded-lg bg-slate-100 dark:bg-slate-800/60" />
              </div>
              <div className="w-24 h-10 rounded-xl bg-slate-200/80 dark:bg-slate-800 shrink-0 hidden sm:block" />
            </div>
          ))}
        </div>
      ) : hasError ? (
        <div className="bg-white dark:bg-slate-900 rounded-3xl border border-rose-100 dark:border-rose-900/50 p-8 text-center shadow-2xs flex flex-col items-center gap-3">
          <div className="w-12 h-12 rounded-full bg-rose-50 dark:bg-rose-950/60 text-rose-600 dark:text-rose-400 flex items-center justify-center">
            <AlertCircle className="w-6 h-6" />
          </div>
          <h3 className="text-base font-bold text-slate-800 dark:text-slate-100">
            Không thể tải lịch sử học tập
          </h3>
          <p className="text-sm text-slate-500 dark:text-slate-400 max-w-md">
            Đã xảy ra sự cố khi kết nối với máy chủ. Vui lòng thử lại sau giây lát.
          </p>
          <button
            type="button"
            onClick={fetchHistory}
            className="mt-1 inline-flex items-center gap-2 px-5 py-2.5 rounded-full bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-bold transition-all active:scale-95 cursor-pointer"
          >
            <RotateCcw className="w-4 h-4" />
            <span>Thử tải lại</span>
          </button>
        </div>
      ) : items.length === 0 ? (
        <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 p-10 text-center flex flex-col items-center gap-3">
          <div className="w-14 h-14 rounded-2xl bg-emerald-50 dark:bg-emerald-950/60 text-emerald-600 dark:text-emerald-400 flex items-center justify-center">
            <History className="w-7 h-7" />
          </div>
          <h3 className="text-lg font-extrabold text-slate-800 dark:text-slate-100">
            {hasActiveFilters
              ? "Không tìm thấy bài học phù hợp"
              : "Chưa có lịch sử luyện nghe nào"}
          </h3>
          <p className="text-sm text-slate-500 dark:text-slate-400 max-w-md">
            {hasActiveFilters
              ? "Thử thay đổi từ khóa tìm kiếm hoặc chọn chế độ luyện tập khác."
              : "Hoàn thành và nộp một bài Nghe chép chính tả để lưu lại kết quả và xem lại từng câu trả lời tại đây."}
          </p>
          {hasActiveFilters ? (
            <button
              type="button"
              onClick={handleResetFilters}
              className="mt-2 inline-flex items-center gap-2 px-5 py-2.5 rounded-full bg-slate-900 dark:bg-emerald-600 text-white text-sm font-bold hover:opacity-90 transition-all cursor-pointer"
            >
              <RotateCcw className="w-4 h-4" />
              <span>Xóa bộ lọc</span>
            </button>
          ) : onExploreLibrary ? (
            <button
              type="button"
              onClick={onExploreLibrary}
              className="mt-2 inline-flex items-center gap-2 px-5 py-2.5 rounded-full bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-bold transition-all cursor-pointer"
            >
              <Sparkles className="w-4 h-4" />
              <span>Khám phá thư viện bài học</span>
            </button>
          ) : null}
        </div>
      ) : (
        <div className="space-y-5">
          <div
            className={`bg-white dark:bg-slate-900 rounded-3xl border border-slate-200/80 dark:border-slate-800 overflow-hidden shadow-2xs transition-opacity duration-150 ${
              loading ? "opacity-60 pointer-events-none" : "opacity-100"
            }`}
          >
            <div className="divide-y divide-slate-100 dark:divide-slate-800">
              {items.map((item) => {
                const durationLabel = formatDurationMinutes(item.duration);
                return (
                  <div
                    key={item.lessonId}
                    className="p-4 sm:p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4 hover:bg-emerald-50/30 dark:hover:bg-slate-800/40 transition-colors"
                  >
                    {/* Left: Thumbnail + Lesson Info */}
                    <div className="flex items-start gap-4 min-w-0 flex-1">
                      <Link
                        href={`/library/history/${item.lessonId}`}
                        className="relative w-20 h-16 sm:w-28 sm:h-20 rounded-2xl overflow-hidden shrink-0 bg-gradient-to-br from-emerald-500 to-teal-600 flex items-center justify-center group"
                      >
                        {item.thumbnailUrl ? (
                          // eslint-disable-next-line @next/next/no-img-element
                          <img
                            src={item.thumbnailUrl}
                            alt={item.lessonTitle || "Lesson thumbnail"}
                            className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                          />
                        ) : (
                          <Headphones className="w-7 h-7 text-white/90" />
                        )}
                      </Link>

                      <div className="min-w-0 flex-1 space-y-1.5">
                        <div className="flex flex-wrap items-center gap-1.5">
                          {item.program && (
                            <span className="px-2 py-0.5 rounded-full text-[11px] font-bold bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                              {item.program}
                            </span>
                          )}
                          {item.modesPracticed.map((m) => (
                            <span
                              key={m}
                              className={`px-2 py-0.5 rounded-full text-[11px] font-bold border ${getModeBadgeClass(m)}`}
                            >
                              {formatDictationModeLabel(m)}
                            </span>
                          ))}
                        </div>

                        <Link
                          href={`/library/history/${item.lessonId}`}
                          className="block font-extrabold text-slate-900 dark:text-slate-100 hover:text-emerald-700 dark:hover:text-emerald-400 transition-colors line-clamp-2 text-sm sm:text-base"
                        >
                          {item.lessonTitle || "Bài học không tiêu đề"}
                        </Link>

                        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-500 dark:text-slate-400 font-medium">
                          <span className="inline-flex items-center gap-1">
                            <History className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
                            {item.attemptCount} lần nộp
                          </span>
                          <span className="inline-flex items-center gap-1">
                            <Calendar className="w-3.5 h-3.5" />
                            Gần nhất: {formatDateTimeVi(item.lastSubmittedAt)}
                          </span>
                          {durationLabel && (
                            <span className="inline-flex items-center gap-1">
                              <Clock className="w-3.5 h-3.5" />
                              {durationLabel}
                            </span>
                          )}
                        </div>
                      </div>
                    </div>

                    {/* Right: Score + Actions */}
                    <div className="flex flex-wrap sm:flex-nowrap items-center justify-between lg:justify-end gap-4 pt-2 lg:pt-0 border-t lg:border-t-0 border-slate-100 dark:border-slate-800 shrink-0">
                      <div className="flex items-center gap-3">
                        <div className="text-left sm:text-right">
                          <div className="inline-flex items-center gap-1 text-[11px] font-bold uppercase tracking-wider text-slate-400 dark:text-slate-500">
                            <Award className="w-3.5 h-3.5 text-amber-500" />
                            <span>Điểm cao nhất</span>
                          </div>
                          <p
                            className={`text-xl font-black leading-tight ${getScoreColorClass(
                              item.bestScore,
                            )}`}
                          >
                            {item.bestScore}%
                          </p>
                          {item.attemptCount > 1 && item.latestScore !== item.bestScore && (
                            <p className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">
                              Lần gần nhất: {item.latestScore}%
                            </p>
                          )}
                        </div>
                      </div>

                      <div className="flex items-center gap-2">
                        <Link
                          href={`/library/history/${item.lessonId}`}
                          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-extrabold bg-emerald-600 hover:bg-emerald-700 text-white shadow-2xs transition-all active:scale-95"
                        >
                          <Eye className="w-3.5 h-3.5" />
                          <span>Xem chi tiết</span>
                        </Link>
                        <Link
                          href={`/practice/${item.lessonId}`}
                          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-extrabold border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:border-emerald-500 hover:text-emerald-700 dark:hover:text-emerald-400 transition-all active:scale-95"
                        >
                          <Play className="w-3.5 h-3.5" />
                          <span>Luyện lại</span>
                        </Link>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          {/* Pagination */}
          {totalPages > 1 && (
            <div className="flex flex-col sm:flex-row items-center justify-between gap-3 pt-1">
              <p className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                Trang {page + 1} / {totalPages} · Tổng {totalElements} bài học
              </p>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={page === 0 || loading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  className="inline-flex items-center gap-1 px-3.5 py-2 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 disabled:opacity-40 disabled:cursor-not-allowed hover:border-emerald-400 transition-all cursor-pointer"
                >
                  <ChevronLeft className="w-4 h-4" />
                  <span>Trước</span>
                </button>
                <button
                  type="button"
                  disabled={page + 1 >= totalPages || loading}
                  onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                  className="inline-flex items-center gap-1 px-3.5 py-2 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 disabled:opacity-40 disabled:cursor-not-allowed hover:border-emerald-400 transition-all cursor-pointer"
                >
                  <span>Sau</span>
                  <ChevronRight className="w-4 h-4" />
                </button>
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
