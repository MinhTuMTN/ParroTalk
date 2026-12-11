"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import { BookMarked, Check, ChevronDown, FolderOpen, Search, X } from "lucide-react";
import type { ReadingCategoryCountDto } from "../../types/reading";

interface ReadingCategoryBarProps {
  categories: ReadingCategoryCountDto[];
  selectedCategory: string;
  totalCount: number;
  loading?: boolean;
  onSelectCategory: (category: string) => void;
}

const TOP_VISIBLE_LIMIT = 7;

export function ReadingCategoryBar({
  categories,
  selectedCategory,
  totalCount,
  loading = false,
  onSelectCategory,
}: ReadingCategoryBarProps) {
  const [isOpen, setIsOpen] = useState(false);
  const [popoverQuery, setPopoverQuery] = useState("");
  const containerRef = useRef<HTMLDivElement>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!isOpen) return;

    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
        setPopoverQuery("");
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setIsOpen(false);
        setPopoverQuery("");
      }
    };

    document.addEventListener("mousedown", handleClickOutside);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [isOpen]);

  useEffect(() => {
    if (isOpen) {
      const timer = setTimeout(() => searchInputRef.current?.focus(), 20);
      return () => clearTimeout(timer);
    }
  }, [isOpen]);

  const visibleChips = useMemo(() => {
    const top = categories.slice(0, TOP_VISIBLE_LIMIT);
    if (!selectedCategory) return top;
    const isAlreadyInTop = top.some((c) => c.category === selectedCategory);
    if (isAlreadyInTop) return top;
    const selectedItem = categories.find((c) => c.category === selectedCategory);
    return selectedItem ? [selectedItem, ...top.slice(0, TOP_VISIBLE_LIMIT - 1)] : top;
  }, [categories, selectedCategory]);

  const filteredPopoverCategories = useMemo(() => {
    const q = popoverQuery.trim().toLowerCase();
    if (!q) return categories;
    return categories.filter((c) => c.category.toLowerCase().includes(q));
  }, [categories, popoverQuery]);

  if (!loading && categories.length === 0) {
    return null;
  }

  return (
    <div ref={containerRef} className="relative pt-3 border-t border-slate-100 dark:border-slate-800/80">
      <div className="flex flex-wrap items-center gap-2">
        <span className="inline-flex items-center gap-1.5 text-xs font-bold text-ink-500 dark:text-slate-400 mr-1">
          <FolderOpen className="w-3.5 h-3.5 text-brand-600 dark:text-emerald-400" />
          Bộ đề:
        </span>

        {/* All categories chip */}
        <button
          type="button"
          aria-pressed={selectedCategory === ""}
          onClick={() => onSelectCategory("")}
          className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-bold whitespace-nowrap transition-all ${
            selectedCategory === ""
              ? "bg-brand-600 text-white shadow-sm"
              : "bg-slate-100 dark:bg-slate-800 text-ink-700 dark:text-slate-300 hover:bg-slate-200/80 dark:hover:bg-slate-700"
          }`}
        >
          <span>Tất cả</span>
          <span
            className={`px-1.5 py-0.5 rounded-full text-[10px] font-extrabold shrink-0 ${
              selectedCategory === ""
                ? "bg-white/20 text-white"
                : "bg-white dark:bg-slate-900 text-ink-500 dark:text-slate-400"
            }`}
          >
            {totalCount}
          </span>
        </button>

        {/* Top category chips */}
        {visibleChips.map((item) => {
          const active = selectedCategory === item.category;
          return (
            <button
              key={item.category}
              type="button"
              aria-pressed={active}
              onClick={() => onSelectCategory(active ? "" : item.category)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-bold whitespace-nowrap transition-all ${
                active
                  ? "bg-brand-600 text-white shadow-sm"
                  : "bg-slate-100 dark:bg-slate-800 text-ink-700 dark:text-slate-300 hover:bg-slate-200/80 dark:hover:bg-slate-700"
              }`}
            >
              <span className="truncate max-w-[180px]">{item.category}</span>
              <span
                className={`px-1.5 py-0.5 rounded-full text-[10px] font-extrabold shrink-0 ${
                  active
                    ? "bg-white/20 text-white"
                    : "bg-white dark:bg-slate-900 text-ink-500 dark:text-slate-400"
                }`}
              >
                {item.testCount}
              </span>
            </button>
          );
        })}

        {/* Browse all collections popover trigger */}
        {categories.length > TOP_VISIBLE_LIMIT && (
          <button
            type="button"
            onClick={() => {
              if (isOpen) {
                setIsOpen(false);
                setPopoverQuery("");
              } else {
                setIsOpen(true);
              }
            }}
            aria-expanded={isOpen}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-bold border transition-all ${
              isOpen
                ? "border-brand-500 bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300"
                : "border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-700 dark:text-slate-300 hover:border-brand-400 dark:hover:border-emerald-600"
            }`}
          >
            <BookMarked className="w-3.5 h-3.5 text-brand-600 dark:text-emerald-400" />
            <span>Tất cả bộ đề ({categories.length})</span>
            <ChevronDown className={`w-3.5 h-3.5 transition-transform ${isOpen ? "rotate-180" : ""}`} />
          </button>
        )}
      </div>

      {/* Popover panel */}
      {isOpen && (
        <div
          className="absolute left-0 right-0 sm:right-auto sm:w-[540px] sm:max-w-[calc(100vw-3rem)] mt-2 z-40 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 shadow-xl p-3.5 space-y-3"
          role="dialog"
          aria-label="Chọn bộ đề IELTS Reading"
        >
          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              ref={searchInputRef}
              value={popoverQuery}
              onChange={(e) => setPopoverQuery(e.target.value)}
              placeholder="Tìm bộ đề (VD: Cambridge, Vol, Forecast...)"
              className="w-full pl-9 pr-8 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800/70 text-xs sm:text-sm text-ink-900 dark:text-slate-100 focus:outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500"
            />
            {popoverQuery && (
              <button
                type="button"
                onClick={() => setPopoverQuery("")}
                aria-label="Xóa từ khóa"
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>

          <div className="max-h-72 overflow-y-auto pr-1 grid grid-cols-1 sm:grid-cols-2 gap-1.5">
            {filteredPopoverCategories.length === 0 ? (
              <p className="col-span-full py-6 text-center text-xs text-ink-500 dark:text-slate-400">
                Không tìm thấy bộ đề phù hợp.
              </p>
            ) : (
              filteredPopoverCategories.map((item) => {
                const active = selectedCategory === item.category;
                return (
                  <button
                    key={item.category}
                    type="button"
                    onClick={() => {
                      onSelectCategory(active ? "" : item.category);
                      setIsOpen(false);
                      setPopoverQuery("");
                    }}
                    className={`flex items-center justify-between gap-2 px-3 py-2 rounded-xl text-left text-xs font-semibold transition-colors ${
                      active
                        ? "bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 border border-brand-200 dark:border-emerald-800"
                        : "hover:bg-slate-100 dark:hover:bg-slate-800 text-ink-700 dark:text-slate-300 border border-transparent"
                    }`}
                  >
                    <span className="truncate flex items-center gap-1.5">
                      {active && <Check className="w-3.5 h-3.5 shrink-0 text-brand-600 dark:text-emerald-400" />}
                      <span className="truncate">{item.category}</span>
                    </span>
                    <span className="shrink-0 px-2 py-0.5 rounded-full text-[11px] font-bold bg-slate-100 dark:bg-slate-800 text-ink-500 dark:text-slate-400">
                      {item.testCount}
                    </span>
                  </button>
                );
              })
            )}
          </div>
        </div>
      )}
    </div>
  );
}
