"use client";

import React from "react";
import { ChevronLeft, ChevronRight, Loader2 } from "lucide-react";

interface ReadingPaginationBarProps {
  /** Zero-based current page index */
  page: number;
  totalPages: number;
  totalElements: number;
  pageSize: number;
  itemLabel?: string;
  loading?: boolean;
  onPageChange: (nextPage: number) => void;
}

function buildPageRange(currentPage: number, totalPages: number): (number | "ellipsis")[] {
  if (totalPages <= 7) {
    return Array.from({ length: totalPages }, (_, i) => i);
  }

  const pages: (number | "ellipsis")[] = [0];
  const start = Math.max(1, currentPage - 1);
  const end = Math.min(totalPages - 2, currentPage + 1);

  if (start > 1) {
    pages.push("ellipsis");
  }
  for (let i = start; i <= end; i += 1) {
    pages.push(i);
  }
  if (end < totalPages - 2) {
    pages.push("ellipsis");
  }
  pages.push(totalPages - 1);
  return pages;
}

export function ReadingPaginationBar({
  page,
  totalPages,
  totalElements,
  pageSize,
  itemLabel = "đề",
  loading = false,
  onPageChange,
}: ReadingPaginationBarProps) {
  if (totalElements <= 0) {
    return null;
  }

  const safeTotalPages = Math.max(1, totalPages);
  const startItem = page * pageSize + 1;
  const endItem = Math.min((page + 1) * pageSize, totalElements);
  const pageItems = buildPageRange(page, safeTotalPages);

  return (
    <div className="mt-2 pt-5 pb-2 border-t border-slate-200/80 dark:border-slate-800 flex flex-col sm:flex-row items-center justify-between gap-4">
      <p className="text-xs sm:text-sm font-medium text-ink-500 dark:text-slate-400 inline-flex items-center gap-2">
        <span>
          Hiển thị{" "}
          <span className="font-bold text-ink-800 dark:text-slate-200">
            {startItem}–{endItem}
          </span>{" "}
          trên{" "}
          <span className="font-bold text-ink-800 dark:text-slate-200">
            {totalElements}
          </span>{" "}
          {itemLabel}
        </span>
        {loading && (
          <span className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 dark:text-emerald-400">
            <Loader2 className="w-3.5 h-3.5 animate-spin" />
            Đang tải...
          </span>
        )}
      </p>

      {safeTotalPages > 1 && (
        <nav
          aria-label="Phân trang"
          className="flex items-center gap-1.5 flex-wrap justify-center"
        >
          <button
            type="button"
            disabled={loading || page <= 0}
            onClick={() => onPageChange(page - 1)}
            aria-label="Trang trước"
            className="inline-flex items-center gap-1 px-3 py-2 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-300 hover:border-brand-400 dark:hover:border-emerald-600 disabled:opacity-40 disabled:pointer-events-none transition-colors"
          >
            <ChevronLeft className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Trước</span>
          </button>

          {pageItems.map((item, idx) =>
            item === "ellipsis" ? (
              <span
                key={`ellipsis-${idx}`}
                className="px-2 py-1.5 text-xs font-semibold text-ink-400 dark:text-slate-500 select-none"
              >
                ...
              </span>
            ) : (
              <button
                key={item}
                type="button"
                disabled={loading}
                onClick={() => onPageChange(item)}
                aria-label={`Trang ${item + 1}`}
                aria-current={item === page ? "page" : undefined}
                className={`min-w-[36px] h-9 px-2.5 rounded-xl text-xs font-extrabold transition-all ${
                  item === page
                    ? "bg-brand-600 text-white shadow-sm"
                    : "border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-300 hover:border-brand-400 dark:hover:border-emerald-600"
                } disabled:opacity-60`}
              >
                {item + 1}
              </button>
            )
          )}

          <button
            type="button"
            disabled={loading || page >= safeTotalPages - 1}
            onClick={() => onPageChange(page + 1)}
            aria-label="Trang sau"
            className="inline-flex items-center gap-1 px-3 py-2 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-300 hover:border-brand-400 dark:hover:border-emerald-600 disabled:opacity-40 disabled:pointer-events-none transition-colors"
          >
            <span className="hidden sm:inline">Sau</span>
            <ChevronRight className="w-3.5 h-3.5" />
          </button>
        </nav>
      )}
    </div>
  );
}
