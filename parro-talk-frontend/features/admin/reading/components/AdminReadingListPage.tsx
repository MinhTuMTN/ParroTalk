"use client";

import React, { useCallback, useEffect, useId, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  AlertTriangle,
  BookOpen,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Clock,
  Edit3,
  FileWarning,
  Filter,
  Globe,
  Layers,
  Loader2,
  Lock,
  RotateCcw,
  Search,
  Sparkles,
  Tag,
  Trash2,
  Users,
  X,
} from "lucide-react";
import Button from "@/components/ui/Button";
import ConfirmationModal from "@/components/ui/ConfirmationModal";
import FloatingToast from "@/components/ui/FloatingToast";
import type {
  PageResponse,
  ReadingAnswerSource,
  ReadingStructureVerificationDto,
  ReadingTestStatus,
  ReadingTestType,
  ReadingTestVisibility,
} from "@/features/reading/types/reading";
import {
  formatAnswerSourceLabel,
  formatTestTypeLabel,
} from "@/features/reading/utils/questionLabels";
import { adminReadingService } from "../services/adminReadingService";
import {
  CEFR_LEVELS,
  type AdminReadingBulkActionType,
  type AdminReadingSortBy,
  type AdminReadingStatsDto,
  type AdminReadingTestSummaryDto,
} from "../types";
import AdminReadingUploadModal from "./AdminReadingUploadModal";

const PAGE_SIZE = 15;

type ToastState = {
  message: string;
  variant: "info" | "success" | "warning" | "error";
} | null;

function formatDateVi(iso?: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleDateString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

function getAnswerToneClasses(tone: "emerald" | "amber" | "sky" | "rose"): string {
  switch (tone) {
    case "emerald":
      return "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-800/70 dark:bg-emerald-950/50 dark:text-emerald-300";
    case "sky":
      return "border-sky-200 bg-sky-50 text-sky-700 dark:border-sky-800/70 dark:bg-sky-950/50 dark:text-sky-300";
    case "amber":
      return "border-amber-200 bg-amber-50 text-amber-700 dark:border-amber-800/70 dark:bg-amber-950/50 dark:text-amber-300";
    case "rose":
    default:
      return "border-rose-200 bg-rose-50 text-rose-700 dark:border-rose-800/70 dark:bg-rose-950/50 dark:text-rose-300";
  }
}

export default function AdminReadingListPage() {
  const router = useRouter();
  const bulkCategoryListId = useId();
  const bulkModalTitleId = useId();

  // Data state
  const [stats, setStats] = useState<AdminReadingStatsDto | null>(null);
  const [statsLoading, setStatsLoading] = useState(true);
  const [categories, setCategories] = useState<string[]>([]);
  const [pageData, setPageData] = useState<PageResponse<AdminReadingTestSummaryDto> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [toast, setToast] = useState<ToastState>(null);

  // Filter & pagination state
  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [visibilityFilter, setVisibilityFilter] = useState<ReadingTestVisibility | "">("");
  const [statusFilter, setStatusFilter] = useState<ReadingTestStatus | "">("");
  const [testTypeFilter, setTestTypeFilter] = useState<ReadingTestType | "">("");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [cefrFilter, setCefrFilter] = useState("");
  const [answerSourceFilter, setAnswerSourceFilter] = useState<ReadingAnswerSource | "">("");
  const [sortBy, setSortBy] = useState<AdminReadingSortBy>("createdAt");
  const [sortDir, setSortDir] = useState<"asc" | "desc">("desc");
  const [page, setPage] = useState(0);

  // Selection & row action state
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [rowBusyIds, setRowBusyIds] = useState<Set<string>>(new Set());
  const [bulkBusy, setBulkBusy] = useState(false);

  // Modals state
  const [uploadModalOpen, setUploadModalOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<AdminReadingTestSummaryDto | null>(null);
  const [deletingSingle, setDeletingSingle] = useState(false);
  const [bulkDeleteConfirmOpen, setBulkDeleteConfirmOpen] = useState(false);
  const [bulkMetaModalOpen, setBulkMetaModalOpen] = useState(false);
  const [bulkCategory, setBulkCategory] = useState("");
  const [bulkCefr, setBulkCefr] = useState("");

  const showToast = useCallback(
    (message: string, variant: "info" | "success" | "warning" | "error" = "success") => {
      setToast({ message, variant });
    },
    []
  );

  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => setToast(null), 4000);
    return () => clearTimeout(timer);
  }, [toast]);

  const prevSearchRef = useRef("");

  // Debounce search input
  useEffect(() => {
    const timer = setTimeout(() => {
      const trimmed = searchInput.trim();
      if (prevSearchRef.current !== trimmed) {
        prevSearchRef.current = trimmed;
        setDebouncedSearch(trimmed);
        setPage(0);
      }
    }, 350);
    return () => clearTimeout(timer);
  }, [searchInput]);

  // Escape key for bulk metadata modal
  useEffect(() => {
    if (!bulkMetaModalOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !bulkBusy) {
        setBulkMetaModalOpen(false);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [bulkMetaModalOpen, bulkBusy]);

  const fetchStatsAndCategories = useCallback(async () => {
    setStatsLoading(true);
    try {
      const [statsRes, catsRes] = await Promise.all([
        adminReadingService.getStats(),
        adminReadingService.listCategories(),
      ]);
      setStats(statsRes);
      setCategories(catsRes);
    } catch (err) {
      console.error("Failed to fetch reading admin stats/categories", err);
    } finally {
      setStatsLoading(false);
    }
  }, []);

  const fetchTests = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const res = await adminReadingService.listTests({
        search: debouncedSearch || undefined,
        visibility: visibilityFilter || undefined,
        status: statusFilter || undefined,
        testType: testTypeFilter || undefined,
        category: categoryFilter || undefined,
        cefrLevel: cefrFilter || undefined,
        answerSource: answerSourceFilter || undefined,
        page,
        size: PAGE_SIZE,
        sortBy,
        sortDir,
      });
      if (res.totalPages > 0 && page >= res.totalPages) {
        setPage(res.totalPages - 1);
        return;
      }
      setPageData(res);
      setSelectedIds(new Set());
    } catch (err) {
      console.error("Failed to load admin reading tests", err);
      setError("Không thể tải danh sách đề IELTS Reading. Vui lòng thử lại.");
    } finally {
      setLoading(false);
    }
  }, [
    debouncedSearch,
    visibilityFilter,
    statusFilter,
    testTypeFilter,
    categoryFilter,
    cefrFilter,
    answerSourceFilter,
    page,
    sortBy,
    sortDir,
  ]);

  useEffect(() => {
    fetchStatsAndCategories();
  }, [fetchStatsAndCategories]);

  useEffect(() => {
    fetchTests();
  }, [fetchTests]);

  const hasActiveFilters = Boolean(
    searchInput.trim() ||
      visibilityFilter ||
      statusFilter ||
      testTypeFilter ||
      categoryFilter ||
      cefrFilter ||
      answerSourceFilter
  );

  const resetAllFilters = () => {
    prevSearchRef.current = "";
    setSearchInput("");
    setDebouncedSearch("");
    setVisibilityFilter("");
    setStatusFilter("");
    setTestTypeFilter("");
    setCategoryFilter("");
    setCefrFilter("");
    setAnswerSourceFilter("");
    setSortBy("createdAt");
    setSortDir("desc");
    setPage(0);
  };

  const rows = useMemo(() => pageData?.content ?? [], [pageData]);
  const allVisibleSelected = rows.length > 0 && rows.every((r) => selectedIds.has(r.id));
  const someVisibleSelected = rows.some((r) => selectedIds.has(r.id)) && !allVisibleSelected;

  const toggleSelectAll = () => {
    if (allVisibleSelected) {
      setSelectedIds(new Set());
    } else {
      setSelectedIds(new Set(rows.map((r) => r.id)));
    }
  };

  const toggleSelectRow = (id: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const setRowBusy = (id: string, busy: boolean) => {
    setRowBusyIds((prev) => {
      const next = new Set(prev);
      if (busy) next.add(id);
      else next.delete(id);
      return next;
    });
  };

  const handleToggleVisibility = async (item: AdminReadingTestSummaryDto) => {
    const nextVis: ReadingTestVisibility = item.visibility === "PUBLIC" ? "PRIVATE" : "PUBLIC";
    setRowBusy(item.id, true);
    try {
      const updated = await adminReadingService.updateVisibility(item.id, nextVis);
      setPageData((prev) =>
        prev
          ? {
              ...prev,
              content: prev.content.map((row) => (row.id === item.id ? updated : row)),
            }
          : prev
      );
      showToast(
        `Đã chuyển "${item.title}" sang ${nextVis === "PUBLIC" ? "Công khai (PUBLIC)" : "Riêng tư (PRIVATE)"}.`,
        "success"
      );
      fetchStatsAndCategories();
    } catch (err) {
      console.error(err);
      showToast("Không thể cập nhật trạng thái hiển thị.", "error");
    } finally {
      setRowBusy(item.id, false);
    }
  };

  const handleConfirmReady = async (item: AdminReadingTestSummaryDto) => {
    setRowBusy(item.id, true);
    try {
      const updated = await adminReadingService.updateStatus(item.id, "READY");
      setPageData((prev) =>
        prev
          ? {
              ...prev,
              content: prev.content.map((row) => (row.id === item.id ? updated : row)),
            }
          : prev
      );
      showToast(`Đã xác nhận Ready cho đề "${item.title}".`, "success");
      fetchStatsAndCategories();
    } catch (err) {
      console.error(err);
      showToast("Không thể cập nhật trạng thái đề thi.", "error");
    } finally {
      setRowBusy(item.id, false);
    }
  };

  const handleConfirmDeleteSingle = async () => {
    if (!deleteTarget) return;
    setDeletingSingle(true);
    try {
      await adminReadingService.deleteTest(deleteTarget.id);
      showToast(`Đã xóa đề "${deleteTarget.title}".`, "success");
      setDeleteTarget(null);
      await Promise.all([fetchTests(), fetchStatsAndCategories()]);
    } catch (err) {
      console.error(err);
      showToast("Xóa đề thi thất bại. Vui lòng thử lại.", "error");
    } finally {
      setDeletingSingle(false);
    }
  };

  const executeBulkAction = async (
    action: AdminReadingBulkActionType,
    extra?: { category?: string; cefrLevel?: string }
  ) => {
    const ids = Array.from(selectedIds);
    if (ids.length === 0) return;

    setBulkBusy(true);
    try {
      const res = await adminReadingService.bulkAction({
        testIds: ids,
        action,
        ...(extra?.category ? { category: extra.category } : {}),
        ...(extra?.cefrLevel ? { cefrLevel: extra.cefrLevel } : {}),
      });
      const labelMap: Record<AdminReadingBulkActionType, string> = {
        SET_PUBLIC: "Đã công khai",
        SET_PRIVATE: "Đã chuyển sang Private",
        SET_READY: "Đã xác nhận Ready cho",
        UPDATE_METADATA: "Đã cập nhật metadata cho",
        DELETE: "Đã xóa",
      };
      showToast(`${labelMap[action]} ${res.affectedCount} đề thi.`, "success");
      setBulkDeleteConfirmOpen(false);
      setBulkMetaModalOpen(false);
      setBulkCategory("");
      setBulkCefr("");
      await Promise.all([fetchTests(), fetchStatsAndCategories()]);
    } catch (err) {
      console.error(err);
      showToast("Thao tác hàng loạt thất bại. Vui lòng thử lại.", "error");
    } finally {
      setBulkBusy(false);
    }
  };

  const handleUploadCreated = (result: ReadingStructureVerificationDto) => {
    setUploadModalOpen(false);
    showToast(`Đã tạo đề "${result.title}" thành công! Đang mở trình chỉnh sửa...`, "success");
    router.push(`/admin/reading/${result.testId}`);
  };

  const totalPages = pageData?.totalPages ?? 0;
  const totalElements = pageData?.totalElements ?? 0;

  const pageNumbers = useMemo(() => {
    if (totalPages <= 1) return [];
    const current = page + 1;
    const nums: (number | "...")[] = [];
    if (totalPages <= 7) {
      for (let i = 1; i <= totalPages; i++) nums.push(i);
    } else if (current <= 4) {
      nums.push(1, 2, 3, 4, 5, "...", totalPages);
    } else if (current >= totalPages - 3) {
      nums.push(1, "...", totalPages - 4, totalPages - 3, totalPages - 2, totalPages - 1, totalPages);
    } else {
      nums.push(1, "...", current - 1, current, current + 1, "...", totalPages);
    }
    return nums;
  }, [page, totalPages]);

  return (
    <div className="space-y-5">
      {toast && (
        <FloatingToast
          message={toast.message}
          variant={toast.variant}
          onClose={() => setToast(null)}
        />
      )}

      {/* Header */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-100 px-2.5 py-0.5 text-xs font-semibold text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300">
              <BookOpen className="h-3.5 w-3.5" aria-hidden="true" /> IELTS Reading Studio
            </span>
          </div>
          <h1 className="mt-1 text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Quản lý đề IELTS Reading
          </h1>
          <p className="mt-0.5 text-sm text-slate-500 dark:text-slate-400">
            Quản trị kho đề đọc, kiểm duyệt cấu trúc, chuẩn hóa đáp án và theo dõi lượt làm bài của học viên.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <Button
            variant="outline"
            onClick={() => {
              fetchStatsAndCategories();
              fetchTests();
            }}
            disabled={loading}
            className="dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
            aria-label="Làm mới dữ liệu"
          >
            <RotateCcw
              className={`h-4 w-4 ${loading ? "animate-spin" : ""}`}
              aria-hidden="true"
            />
            Làm mới
          </Button>

          <Button
            variant="primary"
            onClick={() => setUploadModalOpen(true)}
            leftIcon={<Sparkles className="h-4 w-4" aria-hidden="true" />}
          >
            Tạo đề bằng AI
          </Button>
        </div>
      </div>

      {/* KPI Summary Cards */}
      <div className="grid grid-cols-1 gap-3.5 sm:grid-cols-2 lg:grid-cols-5">
        {/* Total Tests */}
        <button
          type="button"
          onClick={() => {
            setVisibilityFilter("");
            setStatusFilter("");
            setAnswerSourceFilter("");
            setPage(0);
          }}
          className={`group cursor-pointer rounded-2xl border p-4 text-left transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
            !visibilityFilter && !statusFilter && !answerSourceFilter
              ? "border-emerald-300 bg-white ring-1 ring-emerald-500/30 dark:border-emerald-700 dark:bg-slate-900"
              : "border-slate-200 bg-white hover:border-slate-300 dark:border-slate-800 dark:bg-slate-900 dark:hover:border-slate-700"
          }`}
        >
          <div className="flex items-center justify-between text-slate-500 dark:text-slate-400">
            <span className="text-[11px] font-semibold uppercase tracking-wider">Tổng số đề</span>
            <div className="rounded-lg bg-slate-100 p-1.5 text-slate-600 dark:bg-slate-800 dark:text-slate-300">
              <Layers className="h-4 w-4" aria-hidden="true" />
            </div>
          </div>
          <div className="mt-2 text-2xl font-extrabold tabular-nums text-slate-900 dark:text-white">
            {statsLoading && !stats ? "—" : (stats?.totalTests ?? 0).toLocaleString()}
          </div>
          <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
            {stats?.privateTests ?? 0} riêng tư
          </p>
        </button>

        {/* Public Tests */}
        <button
          type="button"
          onClick={() => {
            setVisibilityFilter((prev) => (prev === "PUBLIC" ? "" : "PUBLIC"));
            setPage(0);
          }}
          className={`group cursor-pointer rounded-2xl border p-4 text-left transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
            visibilityFilter === "PUBLIC"
              ? "border-emerald-500 bg-emerald-50/40 ring-1 ring-emerald-500/40 dark:border-emerald-600 dark:bg-emerald-950/20"
              : "border-slate-200 bg-white hover:border-emerald-300 dark:border-slate-800 dark:bg-slate-900 dark:hover:border-emerald-800"
          }`}
        >
          <div className="flex items-center justify-between text-slate-500 dark:text-slate-400">
            <span className="text-[11px] font-semibold uppercase tracking-wider">Công khai</span>
            <div className="rounded-lg bg-emerald-50 p-1.5 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
              <Globe className="h-4 w-4" aria-hidden="true" />
            </div>
          </div>
          <div className="mt-2 text-2xl font-extrabold tabular-nums text-slate-900 dark:text-white">
            {statsLoading && !stats ? "—" : (stats?.publicTests ?? 0).toLocaleString()}
          </div>
          <p className="mt-1 text-xs font-medium text-emerald-600 dark:text-emerald-400">
            Nhấn để lọc PUBLIC
          </p>
        </button>

        {/* Pending Review */}
        <button
          type="button"
          onClick={() => {
            setStatusFilter((prev) => (prev === "PENDING_REVIEW" ? "" : "PENDING_REVIEW"));
            setPage(0);
          }}
          className={`group cursor-pointer rounded-2xl border p-4 text-left transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500 ${
            statusFilter === "PENDING_REVIEW"
              ? "border-amber-500 bg-amber-50/50 ring-1 ring-amber-500/40 dark:border-amber-600 dark:bg-amber-950/20"
              : "border-slate-200 bg-white hover:border-amber-300 dark:border-slate-800 dark:bg-slate-900 dark:hover:border-amber-800"
          }`}
        >
          <div className="flex items-center justify-between text-slate-500 dark:text-slate-400">
            <span className="text-[11px] font-semibold uppercase tracking-wider">Chờ duyệt</span>
            <div className="rounded-lg bg-amber-50 p-1.5 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400">
              <Clock className="h-4 w-4" aria-hidden="true" />
            </div>
          </div>
          <div className="mt-2 text-2xl font-extrabold tabular-nums text-slate-900 dark:text-white">
            {statsLoading && !stats ? "—" : (stats?.pendingReviewTests ?? 0).toLocaleString()}
          </div>
          <p className="mt-1 text-xs font-medium text-amber-600 dark:text-amber-400">
            PENDING_REVIEW
          </p>
        </button>

        {/* Missing Answer Key */}
        <button
          type="button"
          onClick={() => {
            setAnswerSourceFilter((prev) => (prev === "MISSING" ? "" : "MISSING"));
            setPage(0);
          }}
          className={`group cursor-pointer rounded-2xl border p-4 text-left transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 ${
            answerSourceFilter === "MISSING"
              ? "border-rose-500 bg-rose-50/50 ring-1 ring-rose-500/40 dark:border-rose-600 dark:bg-rose-950/20"
              : "border-slate-200 bg-white hover:border-rose-300 dark:border-slate-800 dark:bg-slate-900 dark:hover:border-rose-800"
          }`}
        >
          <div className="flex items-center justify-between text-slate-500 dark:text-slate-400">
            <span className="text-[11px] font-semibold uppercase tracking-wider">
              Thiếu Answer Key
            </span>
            <div className="rounded-lg bg-rose-50 p-1.5 text-rose-600 dark:bg-rose-950/60 dark:text-rose-400">
              <FileWarning className="h-4 w-4" aria-hidden="true" />
            </div>
          </div>
          <div className="mt-2 text-2xl font-extrabold tabular-nums text-slate-900 dark:text-white">
            {statsLoading && !stats ? "—" : (stats?.missingAnswerKeyTests ?? 0).toLocaleString()}
          </div>
          <p className="mt-1 text-xs font-medium text-rose-600 dark:text-rose-400">
            Cần bổ sung đáp án
          </p>
        </button>

        {/* Total Sessions */}
        <div className="rounded-2xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center justify-between text-slate-500 dark:text-slate-400">
            <span className="text-[11px] font-semibold uppercase tracking-wider">
              Tổng lượt làm bài
            </span>
            <div className="rounded-lg bg-sky-50 p-1.5 text-sky-600 dark:bg-sky-950/60 dark:text-sky-400">
              <Users className="h-4 w-4" aria-hidden="true" />
            </div>
          </div>
          <div className="mt-2 text-2xl font-extrabold tabular-nums text-slate-900 dark:text-white">
            {statsLoading && !stats ? "—" : (stats?.totalSessions ?? 0).toLocaleString()}
          </div>
          <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
            <span className="font-semibold text-emerald-600 dark:text-emerald-400">
              {stats?.submittedSessions ?? 0} đã nộp
            </span>{" "}
            • {stats?.inProgressSessions ?? 0} đang làm
          </p>
        </div>
      </div>

      {/* Main Card: Filters + Bulk Bar + Table + Pagination */}
      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs dark:border-slate-800 dark:bg-slate-900">
        {/* Filter Bar */}
        <div className="space-y-3 border-b border-slate-200 p-4 dark:border-slate-800">
          <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
            {/* Search Input */}
            <div className="relative flex-1 lg:max-w-md">
              <Search
                className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                aria-hidden="true"
              />
              <input
                type="text"
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
                placeholder="Tìm theo tên đề, danh mục, người tạo..."
                aria-label="Tìm kiếm đề Reading"
                className="w-full rounded-xl border border-slate-200 bg-slate-50/70 py-2 pl-9 pr-9 text-sm text-slate-900 placeholder:text-slate-400 transition-colors focus:border-emerald-500 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100 dark:placeholder:text-slate-500 dark:focus:bg-slate-900"
              />
              {searchInput && (
                <button
                  type="button"
                  onClick={() => setSearchInput("")}
                  aria-label="Xóa từ khóa tìm kiếm"
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 cursor-pointer rounded-md p-1 text-slate-400 hover:bg-slate-200/70 hover:text-slate-600 dark:hover:bg-slate-700 dark:hover:text-slate-200"
                >
                  <X className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
              )}
            </div>

            {/* Sort & Reset */}
            <div className="flex flex-wrap items-center gap-2">
              <select
                aria-label="Sắp xếp theo"
                value={`${sortBy}:${sortDir}`}
                onChange={(e) => {
                  const [field, dir] = e.target.value.split(":") as [
                    AdminReadingSortBy,
                    "asc" | "desc",
                  ];
                  setSortBy(field);
                  setSortDir(dir);
                  setPage(0);
                }}
                className="cursor-pointer rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
              >
                <option value="createdAt:desc">Mới nhất</option>
                <option value="createdAt:asc">Cũ nhất</option>
                <option value="updatedAt:desc">Cập nhật gần nhất</option>
                <option value="sessionCount:desc">Nhiều lượt làm nhất</option>
                <option value="title:asc">Tên đề (A → Z)</option>
                <option value="totalQuestions:desc">Nhiều câu hỏi nhất</option>
              </select>

              {hasActiveFilters && (
                <button
                  type="button"
                  onClick={resetAllFilters}
                  className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-300 dark:hover:bg-slate-700"
                >
                  <X className="h-3.5 w-3.5" aria-hidden="true" />
                  Đặt lại bộ lọc
                </button>
              )}
            </div>
          </div>

          {/* Filter Dropdowns Row */}
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1 text-xs font-semibold text-slate-400 dark:text-slate-500">
              <Filter className="h-3.5 w-3.5" aria-hidden="true" />
              Lọc:
            </span>

            <select
              aria-label="Lọc hiển thị"
              value={visibilityFilter}
              onChange={(e) => {
                setVisibilityFilter(e.target.value as ReadingTestVisibility | "");
                setPage(0);
              }}
              className="cursor-pointer rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              <option value="">Hiển thị: Tất cả</option>
              <option value="PUBLIC">PUBLIC (Công khai)</option>
              <option value="PRIVATE">PRIVATE (Riêng tư)</option>
            </select>

            <select
              aria-label="Lọc trạng thái"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value as ReadingTestStatus | "");
                setPage(0);
              }}
              className="cursor-pointer rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              <option value="">Trạng thái: Tất cả</option>
              <option value="READY">READY</option>
              <option value="PENDING_REVIEW">PENDING_REVIEW</option>
            </select>

            <select
              aria-label="Lọc loại đề"
              value={testTypeFilter}
              onChange={(e) => {
                setTestTypeFilter(e.target.value as ReadingTestType | "");
                setPage(0);
              }}
              className="cursor-pointer rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              <option value="">Loại đề: Tất cả</option>
              <option value="ACADEMIC">Academic</option>
              <option value="GENERAL_TRAINING">General Training</option>
            </select>

            <select
              aria-label="Lọc danh mục"
              value={categoryFilter}
              onChange={(e) => {
                setCategoryFilter(e.target.value);
                setPage(0);
              }}
              className="cursor-pointer rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              <option value="">Danh mục: Tất cả</option>
              {categories.map((cat) => (
                <option key={cat} value={cat}>
                  {cat}
                </option>
              ))}
            </select>

            <select
              aria-label="Lọc trình độ CEFR"
              value={cefrFilter}
              onChange={(e) => {
                setCefrFilter(e.target.value);
                setPage(0);
              }}
              className="cursor-pointer rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              <option value="">CEFR: Tất cả</option>
              {CEFR_LEVELS.map((lvl) => (
                <option key={lvl} value={lvl}>
                  {lvl}
                </option>
              ))}
            </select>

            <select
              aria-label="Lọc nguồn đáp án"
              value={answerSourceFilter}
              onChange={(e) => {
                setAnswerSourceFilter(e.target.value as ReadingAnswerSource | "");
                setPage(0);
              }}
              className="cursor-pointer rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              <option value="">Đáp án: Tất cả</option>
              <option value="CURATED">Đáp án chuẩn</option>
              <option value="EXTRACTED">Tách từ file</option>
              <option value="USER_PROVIDED">User cung cấp</option>
              <option value="AI_GENERATED">AI gợi ý</option>
              <option value="MISSING">Chưa có đáp án</option>
            </select>
          </div>
        </div>

        {/* Bulk Action Bar */}
        {selectedIds.size > 0 && (
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-emerald-200 bg-emerald-50/80 px-4 py-2.5 dark:border-emerald-900/60 dark:bg-emerald-950/40">
            <div className="flex items-center gap-3 text-sm font-semibold text-emerald-900 dark:text-emerald-200">
              <span>Đã chọn {selectedIds.size} đề thi</span>
              <button
                type="button"
                onClick={() => setSelectedIds(new Set())}
                className="cursor-pointer text-xs font-medium text-emerald-700 underline-offset-2 hover:underline dark:text-emerald-400"
              >
                Bỏ chọn
              </button>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <Button
                size="sm"
                variant="outline"
                disabled={bulkBusy}
                onClick={() => executeBulkAction("SET_PUBLIC")}
                className="border-emerald-300 bg-white text-emerald-700 hover:bg-emerald-50 dark:border-emerald-800 dark:bg-slate-900 dark:text-emerald-300 dark:hover:bg-emerald-950/60"
                leftIcon={<Globe className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Công khai
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={bulkBusy}
                onClick={() => executeBulkAction("SET_PRIVATE")}
                className="border-slate-300 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800"
                leftIcon={<Lock className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Ẩn về Private
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={bulkBusy}
                onClick={() => executeBulkAction("SET_READY")}
                className="border-emerald-300 bg-white text-emerald-700 hover:bg-emerald-50 dark:border-emerald-800 dark:bg-slate-900 dark:text-emerald-300 dark:hover:bg-emerald-950/60"
                leftIcon={<CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Xác nhận Ready
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={bulkBusy}
                onClick={() => setBulkMetaModalOpen(true)}
                className="border-sky-300 bg-white text-sky-700 hover:bg-sky-50 dark:border-sky-800 dark:bg-slate-900 dark:text-sky-300 dark:hover:bg-sky-950/60"
                leftIcon={<Tag className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Gán Category / CEFR
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={bulkBusy}
                onClick={() => setBulkDeleteConfirmOpen(true)}
                className="border-rose-300 bg-white text-rose-600 hover:bg-rose-50 dark:border-rose-800 dark:bg-slate-900 dark:text-rose-400 dark:hover:bg-rose-950/60"
                leftIcon={<Trash2 className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Xóa hàng loạt
              </Button>
            </div>
          </div>
        )}

        {/* Error Alert */}
        {error && (
          <div
            role="alert"
            className="m-4 flex items-center gap-2.5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700 dark:border-rose-900 dark:bg-rose-950/50 dark:text-rose-300"
          >
            <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
            <span>{error}</span>
          </div>
        )}

        {/* Data Table */}
        <div
          className="overflow-x-auto"
          tabIndex={0}
          role="region"
          aria-label="Danh sách đề IELTS Reading"
        >
          <table className="w-full min-w-[1040px] border-collapse text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-slate-800/60 dark:text-slate-400">
              <tr>
                <th scope="col" className="w-10 px-4 py-3">
                  <input
                    type="checkbox"
                    checked={allVisibleSelected}
                    ref={(el) => {
                      if (el) el.indeterminate = someVisibleSelected;
                    }}
                    onChange={toggleSelectAll}
                    aria-label="Chọn tất cả đề trên trang này"
                    className="h-4 w-4 cursor-pointer rounded border-slate-300 text-emerald-600 focus:ring-emerald-500 dark:border-slate-600 dark:bg-slate-800"
                  />
                </th>
                <th scope="col" className="px-3 py-3">
                  Đề thi
                </th>
                <th scope="col" className="px-3 py-3">
                  Loại đề
                </th>
                <th scope="col" className="px-3 py-3">
                  Hiển thị
                </th>
                <th scope="col" className="px-3 py-3">
                  Trạng thái
                </th>
                <th scope="col" className="px-3 py-3">
                  Đáp án
                </th>
                <th scope="col" className="px-3 py-3">
                  Người tạo
                </th>
                <th scope="col" className="px-3 py-3">
                  Lượt làm bài
                </th>
                <th scope="col" className="px-3 py-3">
                  Ngày tạo
                </th>
                <th scope="col" className="px-4 py-3 text-right">
                  Thao tác
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800/80">
              {loading ? (
                Array.from({ length: 6 }).map((_, idx) => (
                  <tr key={idx} className="animate-pulse">
                    <td className="px-4 py-3.5">
                      <div className="h-4 w-4 rounded bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-4 w-56 rounded bg-slate-200 dark:bg-slate-800" />
                      <div className="mt-1.5 h-3 w-36 rounded bg-slate-100 dark:bg-slate-800/60" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-5 w-20 rounded-full bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-6 w-20 rounded-full bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-5 w-20 rounded-full bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-5 w-24 rounded-full bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-4 w-24 rounded bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-4 w-16 rounded bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-3 py-3.5">
                      <div className="h-4 w-20 rounded bg-slate-200 dark:bg-slate-800" />
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="ml-auto h-7 w-16 rounded bg-slate-200 dark:bg-slate-800" />
                    </td>
                  </tr>
                ))
              ) : rows.length === 0 ? (
                <tr>
                  <td colSpan={10} className="px-6 py-14 text-center">
                    <div className="mx-auto flex max-w-sm flex-col items-center">
                      <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl bg-slate-100 text-slate-400 dark:bg-slate-800 dark:text-slate-500">
                        <BookOpen className="h-6 w-6" aria-hidden="true" />
                      </div>
                      <p className="text-sm font-semibold text-slate-800 dark:text-slate-200">
                        {hasActiveFilters
                          ? "Không tìm thấy đề Reading phù hợp bộ lọc"
                          : "Chưa có đề IELTS Reading nào"}
                      </p>
                      <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                        {hasActiveFilters
                          ? "Thử xóa bớt điều kiện lọc hoặc đổi từ khóa tìm kiếm."
                          : "Bắt đầu tạo đề đầu tiên bằng cách tải file PDF/DOCX/TXT hoặc dán văn bản cho AI phân tích."}
                      </p>
                      <div className="mt-4 flex items-center gap-2">
                        {hasActiveFilters ? (
                          <Button size="sm" variant="outline" onClick={resetAllFilters}>
                            Đặt lại bộ lọc
                          </Button>
                        ) : (
                          <Button
                            size="sm"
                            variant="primary"
                            onClick={() => setUploadModalOpen(true)}
                            leftIcon={<Sparkles className="h-3.5 w-3.5" aria-hidden="true" />}
                          >
                            Tạo đề bằng AI
                          </Button>
                        )}
                      </div>
                    </div>
                  </td>
                </tr>
              ) : (
                rows.map((item) => {
                  const isSelected = selectedIds.has(item.id);
                  const isBusy = rowBusyIds.has(item.id);
                  const answerBadge = formatAnswerSourceLabel(item.answerSource);

                  return (
                    <tr
                      key={item.id}
                      className={`transition-colors ${
                        isSelected
                          ? "bg-emerald-50/40 dark:bg-emerald-950/20"
                          : "hover:bg-slate-50/80 dark:hover:bg-slate-800/40"
                      }`}
                    >
                      {/* Checkbox */}
                      <td className="px-4 py-3">
                        <input
                          type="checkbox"
                          checked={isSelected}
                          onChange={() => toggleSelectRow(item.id)}
                          aria-label={`Chọn đề ${item.title}`}
                          className="h-4 w-4 cursor-pointer rounded border-slate-300 text-emerald-600 focus:ring-emerald-500 dark:border-slate-600 dark:bg-slate-800"
                        />
                      </td>

                      {/* Title + badges + counts */}
                      <td className="max-w-xs px-3 py-3">
                        <Link
                          href={`/admin/reading/${item.id}`}
                          className="line-clamp-1 font-semibold text-slate-900 transition-colors hover:text-emerald-600 focus-visible:outline-none focus-visible:underline dark:text-white dark:hover:text-emerald-400"
                        >
                          {item.title}
                        </Link>
                        <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[11px]">
                          {item.category && (
                            <span className="inline-flex items-center rounded-md border border-slate-200 bg-slate-100 px-1.5 py-0.5 font-medium text-slate-700 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-300">
                              {item.category}
                            </span>
                          )}
                          {item.cefrLevel && (
                            <span className="inline-flex items-center rounded-md border border-indigo-200 bg-indigo-50 px-1.5 py-0.5 font-semibold text-indigo-700 dark:border-indigo-800/70 dark:bg-indigo-950/50 dark:text-indigo-300">
                              {item.cefrLevel}
                            </span>
                          )}
                          <span className="text-slate-500 dark:text-slate-400">
                            {item.passageCount} đoạn • {item.totalQuestions} câu
                          </span>
                        </div>
                      </td>

                      {/* Type */}
                      <td className="whitespace-nowrap px-3 py-3 text-xs font-medium text-slate-700 dark:text-slate-300">
                        {formatTestTypeLabel(item.testType)}
                      </td>

                      {/* Visibility Quick Toggle Pill */}
                      <td className="whitespace-nowrap px-3 py-3">
                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => handleToggleVisibility(item)}
                          title="Nhấn để chuyển nhanh giữa PUBLIC và PRIVATE"
                          className={`inline-flex cursor-pointer items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:opacity-50 ${
                            item.visibility === "PUBLIC"
                              ? "border-emerald-200 bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:border-emerald-800/80 dark:bg-emerald-950/50 dark:text-emerald-300 dark:hover:bg-emerald-950"
                              : "border-slate-300 bg-slate-100 text-slate-700 hover:bg-slate-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-300 dark:hover:bg-slate-700"
                          }`}
                        >
                          {isBusy ? (
                            <Loader2 className="h-3 w-3 animate-spin" aria-hidden="true" />
                          ) : item.visibility === "PUBLIC" ? (
                            <Globe className="h-3 w-3" aria-hidden="true" />
                          ) : (
                            <Lock className="h-3 w-3" aria-hidden="true" />
                          )}
                          {item.visibility}
                        </button>
                      </td>

                      {/* Status + Quick Confirm Ready */}
                      <td className="whitespace-nowrap px-3 py-3">
                        <div className="flex items-center gap-1.5">
                          <span
                            className={`inline-flex items-center rounded-full border px-2 py-0.5 text-[11px] font-semibold ${
                              item.status === "READY"
                                ? "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-800/70 dark:bg-emerald-950/40 dark:text-emerald-300"
                                : "border-amber-200 bg-amber-50 text-amber-700 dark:border-amber-800/70 dark:bg-amber-950/40 dark:text-amber-300"
                            }`}
                          >
                            {item.status === "READY" ? "READY" : "Chờ duyệt"}
                          </span>
                          {item.status === "PENDING_REVIEW" && (
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() => handleConfirmReady(item)}
                              title="Xác nhận đề sẵn sàng (READY)"
                              className="cursor-pointer rounded-md border border-emerald-200 bg-white px-1.5 py-0.5 text-[11px] font-semibold text-emerald-700 transition-colors hover:bg-emerald-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:opacity-50 dark:border-emerald-800 dark:bg-slate-900 dark:text-emerald-400 dark:hover:bg-emerald-950/60"
                            >
                              Duyệt
                            </button>
                          )}
                        </div>
                      </td>

                      {/* Answer Source Badge */}
                      <td className="whitespace-nowrap px-3 py-3">
                        <span
                          className={`inline-flex items-center rounded-full border px-2 py-0.5 text-[11px] font-semibold ${getAnswerToneClasses(
                            answerBadge.tone
                          )}`}
                        >
                          {answerBadge.label}
                        </span>
                      </td>

                      {/* Owner */}
                      <td className="max-w-[160px] px-3 py-3 text-xs">
                        {item.ownerId ? (
                          <div>
                            <p className="truncate font-medium text-slate-800 dark:text-slate-200">
                              {item.ownerName || "Người dùng"}
                            </p>
                            {item.ownerEmail && (
                              <p className="truncate text-[11px] text-slate-500 dark:text-slate-400">
                                {item.ownerEmail}
                              </p>
                            )}
                          </div>
                        ) : (
                          <span className="inline-flex items-center rounded-md bg-slate-100 px-2 py-0.5 text-[11px] font-semibold text-slate-600 dark:bg-slate-800 dark:text-slate-300">
                            System
                          </span>
                        )}
                      </td>

                      {/* Sessions Count (links directly to ?tab=sessions) */}
                      <td className="whitespace-nowrap px-3 py-3 text-xs">
                        <Link
                          href={`/admin/reading/${item.id}?tab=sessions`}
                          title={`${item.submittedSessionCount} đã nộp / ${item.inProgressSessionCount} đang làm`}
                          className="group inline-flex flex-col focus-visible:outline-none focus-visible:underline"
                        >
                          <span className="font-bold tabular-nums text-slate-900 group-hover:text-emerald-600 dark:text-white dark:group-hover:text-emerald-400">
                            {item.sessionCount.toLocaleString()} lượt
                          </span>
                          <span className="text-[11px] text-slate-500 dark:text-slate-400">
                            {item.submittedSessionCount} nộp / {item.inProgressSessionCount} đang làm
                          </span>
                        </Link>
                      </td>

                      {/* Created Date */}
                      <td className="whitespace-nowrap px-3 py-3 text-xs text-slate-500 dark:text-slate-400">
                        {formatDateVi(item.createdAt)}
                      </td>

                      {/* Actions */}
                      <td className="whitespace-nowrap px-4 py-3 text-right">
                        <div className="inline-flex items-center justify-end gap-1">
                          <Link
                            href={`/admin/reading/${item.id}`}
                            aria-label={`Chỉnh sửa đề ${item.title}`}
                            className="inline-flex items-center gap-1 rounded-lg px-2 py-1.5 text-xs font-semibold text-emerald-700 transition-colors hover:bg-emerald-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 dark:text-emerald-400 dark:hover:bg-emerald-950/50"
                          >
                            <Edit3 className="h-3.5 w-3.5" aria-hidden="true" />
                            Sửa
                          </Link>
                          <button
                            type="button"
                            onClick={() => setDeleteTarget(item)}
                            aria-label={`Xóa đề ${item.title}`}
                            className="inline-flex cursor-pointer items-center justify-center rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-rose-50 hover:text-rose-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 dark:hover:bg-rose-950/50 dark:hover:text-rose-400"
                          >
                            <Trash2 className="h-4 w-4" aria-hidden="true" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination Footer */}
        <div className="flex flex-col items-center justify-between gap-3 border-t border-slate-200 bg-slate-50/50 px-4 py-3 text-xs text-slate-600 sm:flex-row dark:border-slate-800 dark:bg-slate-900/60 dark:text-slate-400">
          <div>
            Hiển thị{" "}
            <strong className="text-slate-900 dark:text-white">
              {totalElements === 0 ? 0 : page * PAGE_SIZE + 1}
            </strong>{" "}
            –{" "}
            <strong className="text-slate-900 dark:text-white">
              {Math.min((page + 1) * PAGE_SIZE, totalElements)}
            </strong>{" "}
            trong tổng số{" "}
            <strong className="text-slate-900 dark:text-white">
              {totalElements.toLocaleString()}
            </strong>{" "}
            đề thi
          </div>

          {totalPages > 1 && (
            <div className="flex items-center gap-1">
              <button
                type="button"
                disabled={page === 0 || loading}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                aria-label="Trang trước"
                className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium text-slate-700 transition-colors hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
              >
                <ChevronLeft className="h-3.5 w-3.5" aria-hidden="true" />
                Trước
              </button>

              {pageNumbers.map((num, idx) =>
                num === "..." ? (
                  <span key={`dots-${idx}`} className="px-1.5 text-slate-400">
                    ...
                  </span>
                ) : (
                  <button
                    key={num}
                    type="button"
                    onClick={() => setPage(num - 1)}
                    aria-current={page + 1 === num ? "page" : undefined}
                    className={`h-8 min-w-8 cursor-pointer rounded-lg px-2 text-xs font-semibold transition-colors ${
                      page + 1 === num
                        ? "bg-emerald-600 text-white shadow-xs"
                        : "text-slate-600 hover:bg-slate-200/70 dark:text-slate-300 dark:hover:bg-slate-800"
                    }`}
                  >
                    {num}
                  </button>
                )
              )}

              <button
                type="button"
                disabled={page >= totalPages - 1 || loading}
                onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                aria-label="Trang sau"
                className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-medium text-slate-700 transition-colors hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
              >
                Sau
                <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Upload Modal */}
      <AdminReadingUploadModal
        isOpen={uploadModalOpen}
        onClose={() => setUploadModalOpen(false)}
        existingCategories={categories}
        onCreated={handleUploadCreated}
      />

      {/* Single Delete Confirmation */}
      <ConfirmationModal
        isOpen={Boolean(deleteTarget)}
        onClose={() => !deletingSingle && setDeleteTarget(null)}
        onConfirm={handleConfirmDeleteSingle}
        title="Xóa đề IELTS Reading?"
        message={
          deleteTarget
            ? `Bạn có chắc muốn xóa đề "${deleteTarget.title}"? Toàn bộ lượt làm bài liên quan cũng sẽ bị ẩn/xóa. Hành động này không thể hoàn tác.`
            : ""
        }
        confirmText="Xóa đề"
        cancelText="Hủy"
        confirmVariant="danger"
        isLoading={deletingSingle}
      />

      {/* Bulk Delete Confirmation */}
      <ConfirmationModal
        isOpen={bulkDeleteConfirmOpen}
        onClose={() => !bulkBusy && setBulkDeleteConfirmOpen(false)}
        onConfirm={() => executeBulkAction("DELETE")}
        title={`Xóa ${selectedIds.size} đề thi đã chọn?`}
        message={`Bạn sắp xóa hàng loạt ${selectedIds.size} đề IELTS Reading cùng toàn bộ lượt làm bài liên quan. Hành động này không thể hoàn tác.`}
        confirmText="Xóa hàng loạt"
        cancelText="Hủy"
        confirmVariant="danger"
        isLoading={bulkBusy}
      />

      {/* Bulk Metadata Modal */}
      {bulkMetaModalOpen && (
        <div
          className="fixed inset-0 z-[90] flex items-center justify-center p-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby={bulkModalTitleId}
        >
          <div
            className="absolute inset-0 bg-slate-950/60 backdrop-blur-xs"
            onClick={() => !bulkBusy && setBulkMetaModalOpen(false)}
          />
          <div className="relative z-10 w-full max-w-md rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <div className="flex items-center justify-between">
              <h2
                id={bulkModalTitleId}
                className="text-base font-bold text-slate-900 dark:text-white"
              >
                Gán Category & CEFR ({selectedIds.size} đề)
              </h2>
              <button
                type="button"
                onClick={() => setBulkMetaModalOpen(false)}
                disabled={bulkBusy}
                aria-label="Đóng"
                className="cursor-pointer rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800 dark:hover:text-slate-200"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Để trống trường nào nếu không muốn thay đổi giá trị hiện tại của trường đó.
            </p>

            <div className="mt-4 space-y-4">
              <div>
                <label
                  htmlFor="bulk-category-input"
                  className="mb-1 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Danh mục (Category)
                </label>
                <input
                  id="bulk-category-input"
                  type="text"
                  list={bulkCategoryListId}
                  value={bulkCategory}
                  onChange={(e) => setBulkCategory(e.target.value)}
                  placeholder="VD: Cambridge 19, Technology..."
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                />
                <datalist id={bulkCategoryListId}>
                  {categories.map((cat) => (
                    <option key={cat} value={cat} />
                  ))}
                </datalist>
              </div>

              <div>
                <label
                  htmlFor="bulk-cefr-select"
                  className="mb-1 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Trình độ CEFR
                </label>
                <select
                  id="bulk-cefr-select"
                  value={bulkCefr}
                  onChange={(e) => setBulkCefr(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                >
                  <option value="">-- Giữ nguyên --</option>
                  {CEFR_LEVELS.map((lvl) => (
                    <option key={lvl} value={lvl}>
                      {lvl}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="mt-6 flex items-center justify-end gap-2">
              <Button
                variant="outline"
                size="sm"
                disabled={bulkBusy}
                onClick={() => setBulkMetaModalOpen(false)}
                className="dark:border-slate-700 dark:text-slate-300"
              >
                Hủy
              </Button>
              <Button
                variant="primary"
                size="sm"
                isLoading={bulkBusy}
                disabled={!bulkCategory.trim() && !bulkCefr}
                onClick={() =>
                  executeBulkAction("UPDATE_METADATA", {
                    category: bulkCategory.trim() || undefined,
                    cefrLevel: bulkCefr || undefined,
                  })
                }
              >
                Áp dụng
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
