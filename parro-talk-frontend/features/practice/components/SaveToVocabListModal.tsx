"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { BookmarkPlus, Check, ExternalLink, FolderPlus, Loader2, X } from "lucide-react";
import type { StudyNoteVocabItem } from "@/features/practice/types/studyNotes";
import {
  addWordToCustomList,
  addWordsToCustomList,
  createCustomVocabularyList,
  fetchCustomVocabularyLists,
} from "@/features/vocabulary/services/customVocabularyListService";
import type { VocabularyListSummaryResponse } from "@/features/vocabulary/types/customList";

interface SaveToVocabListModalProps {
  isOpen: boolean;
  onClose: () => void;
  items: StudyNoteVocabItem[];
  lessonTitle?: string;
  onSaved?: (savedItemIds: string[]) => void;
}

function buildContextNote(item: StudyNoteVocabItem): string {
  const parts: string[] = [];
  if (item.meaningVi) {
    parts.push(item.meaningVi.trim());
  }
  if (item.quote) {
    parts.push(`VD: "${item.quote.trim()}"`);
  }
  return parts.join("\n");
}

export default function SaveToVocabListModal({
  isOpen,
  onClose,
  items,
  lessonTitle,
  onSaved,
}: SaveToVocabListModalProps) {
  const [lists, setLists] = useState<VocabularyListSummaryResponse[]>([]);
  const [loadingLists, setLoadingLists] = useState(false);
  const [mode, setMode] = useState<"existing" | "new">("existing");
  const [selectedListId, setSelectedListId] = useState("");
  const [newListTitle, setNewListTitle] = useState("");
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedSummary, setSavedSummary] = useState<{
    count: number;
    listTitle: string;
  } | null>(null);

  const isBulk = items.length > 1;

  useEffect(() => {
    if (!isOpen) return;
    setError(null);
    setSavedSummary(null);
    setSelectedIds(new Set(items.map((item) => item.id)));
    const defaultTitle = lessonTitle?.trim()
      ? `Tổng hợp: ${lessonTitle.trim()}`.slice(0, 180)
      : "Từ vựng bài nghe";
    setNewListTitle(defaultTitle);

    let active = true;
    setLoadingLists(true);
    fetchCustomVocabularyLists()
      .then((res) => {
        if (!active) return;
        const owned = res.myLists ?? [];
        setLists(owned);
        if (owned.length > 0) {
          setSelectedListId(owned[0].id);
          setMode(isBulk ? "new" : "existing");
        } else {
          setSelectedListId("");
          setMode("new");
        }
      })
      .catch(() => {
        if (!active) return;
        setLists([]);
        setMode("new");
      })
      .finally(() => {
        if (active) setLoadingLists(false);
      });

    return () => {
      active = false;
    };
  }, [isOpen, items, isBulk, lessonTitle]);

  const selectedItems = useMemo(
    () => items.filter((item) => selectedIds.has(item.id)),
    [items, selectedIds]
  );

  if (!isOpen || items.length === 0) return null;

  const toggleItem = (id: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (selectedItems.length === 0) {
      setError("Vui lòng chọn ít nhất một từ vựng để lưu.");
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      let targetListId = selectedListId;
      let targetListTitle =
        lists.find((l) => l.id === selectedListId)?.title ?? "Bộ từ vựng";

      if (mode === "new" || !targetListId) {
        const cleanTitle = newListTitle.trim();
        if (!cleanTitle) {
          setError("Vui lòng nhập tên bộ từ mới.");
          setSubmitting(false);
          return;
        }
        const created = await createCustomVocabularyList({
          title: cleanTitle,
          description: lessonTitle
            ? `Từ vựng tổng hợp từ bài nghe: ${lessonTitle}`
            : undefined,
        });
        targetListId = created.id;
        targetListTitle = created.title;
      }

      if (selectedItems.length === 1) {
        const single = selectedItems[0];
        const rawWord = (single.lookupWord || single.term).trim();
        await addWordToCustomList(targetListId, {
          rawWord,
          vocabularyId: single.vocabularyId ?? undefined,
          crawlIfMissing: false,
          userNote: buildContextNote(single),
        });
      } else {
        const wordNotes: Record<string, string> = {};
        const words: string[] = [];
        for (const item of selectedItems) {
          const word = (item.lookupWord || item.term).trim();
          if (!word) continue;
          words.push(word);
          const note = buildContextNote(item);
          if (note) {
            wordNotes[word] = note;
          }
        }
        await addWordsToCustomList(targetListId, {
          words,
          wordNotes,
          crawlIfMissing: false,
        });
      }

      onSaved?.(selectedItems.map((i) => i.id));
      setSavedSummary({ count: selectedItems.length, listTitle: targetListTitle });
    } catch (err) {
      console.error("Failed to save words to custom list:", err);
      setError("Không thể lưu từ vựng vào bộ từ. Vui lòng thử lại.");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4"
      role="dialog"
      aria-modal="true"
      aria-label="Lưu vào bộ từ cá nhân"
    >
      <div className="bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 rounded-2xl shadow-2xl border border-slate-200 dark:border-slate-700 w-full max-w-lg max-h-[90vh] overflow-y-auto relative p-6">
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng"
          className="absolute top-4 right-4 p-2 rounded-lg text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
        >
          <X size={18} />
        </button>

        <div className="flex items-center gap-2.5 mb-4 pr-8">
          <div className="w-9 h-9 rounded-xl bg-emerald-100 dark:bg-emerald-900/60 text-emerald-700 dark:text-emerald-300 flex items-center justify-center shrink-0">
            <BookmarkPlus size={18} />
          </div>
          <div>
            <h3 className="text-lg font-extrabold">
              {isBulk ? "Lưu bộ từ từ bài nghe" : "Lưu từ vào bộ từ cá nhân"}
            </h3>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              {isBulk
                ? "Tự động kèm nghĩa ngữ cảnh và câu trích dẫn để ôn Flashcard / Quiz."
                : `"${items[0].term}" — ${items[0].meaningVi}`}
            </p>
          </div>
        </div>

        {savedSummary ? (
          <div className="py-6 text-center space-y-4">
            <div className="w-12 h-12 mx-auto rounded-full bg-emerald-100 dark:bg-emerald-900/60 text-emerald-600 dark:text-emerald-300 flex items-center justify-center">
              <Check size={24} />
            </div>
            <div>
              <p className="font-bold text-base">
                Đã lưu {savedSummary.count} mục vào &quot;{savedSummary.listTitle}&quot;
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Bạn có thể mở bộ từ để luyện tập Flashcard, Multiple Choice hoặc Cloze ngay.
              </p>
            </div>
            <div className="flex items-center justify-center gap-3 pt-2">
              <Link
                href="/vocabulary/lists"
                onClick={onClose}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-bold transition-colors"
              >
                <span>Mở Bộ từ cá nhân</span>
                <ExternalLink size={14} />
              </Link>
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 rounded-xl bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-sm font-bold transition-colors cursor-pointer"
              >
                Đóng
              </button>
            </div>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-4">
            {isBulk && (
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs font-bold text-slate-600 dark:text-slate-300">
                  <span>
                    Chọn từ muốn lưu ({selectedItems.length}/{items.length})
                  </span>
                  <button
                    type="button"
                    onClick={() =>
                      setSelectedIds(
                        selectedItems.length === items.length
                          ? new Set()
                          : new Set(items.map((i) => i.id))
                      )
                    }
                    className="text-emerald-600 dark:text-emerald-400 hover:underline cursor-pointer"
                  >
                    {selectedItems.length === items.length ? "Bỏ chọn tất cả" : "Chọn tất cả"}
                  </button>
                </div>
                <div className="max-h-44 overflow-y-auto rounded-xl border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                  {items.map((item) => {
                    const checked = selectedIds.has(item.id);
                    return (
                      <label
                        key={item.id}
                        className="flex items-start gap-2.5 px-3 py-2 text-xs hover:bg-slate-50 dark:hover:bg-slate-800/60 cursor-pointer"
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() => toggleItem(item.id)}
                          className="mt-0.5 accent-emerald-600"
                        />
                        <div className="min-w-0 flex-1">
                          <span className="font-bold text-slate-800 dark:text-slate-100">
                            {item.term}
                          </span>
                          <span className="text-slate-500 dark:text-slate-400">
                            {" — "}
                            {item.meaningVi}
                          </span>
                        </div>
                      </label>
                    );
                  })}
                </div>
              </div>
            )}

            <div className="flex gap-2 p-1 rounded-xl bg-slate-100 dark:bg-slate-800">
              <button
                type="button"
                onClick={() => setMode("existing")}
                disabled={lists.length === 0}
                className={`flex-1 py-1.5 rounded-lg text-xs font-bold transition-colors cursor-pointer disabled:opacity-40 ${
                  mode === "existing"
                    ? "bg-white dark:bg-slate-900 text-emerald-700 dark:text-emerald-300 shadow-xs"
                    : "text-slate-600 dark:text-slate-400"
                }`}
              >
                Chọn bộ từ có sẵn
              </button>
              <button
                type="button"
                onClick={() => setMode("new")}
                className={`flex-1 py-1.5 rounded-lg text-xs font-bold transition-colors inline-flex items-center justify-center gap-1 cursor-pointer ${
                  mode === "new"
                    ? "bg-white dark:bg-slate-900 text-emerald-700 dark:text-emerald-300 shadow-xs"
                    : "text-slate-600 dark:text-slate-400"
                }`}
              >
                <FolderPlus size={13} />
                <span>Tạo bộ từ mới</span>
              </button>
            </div>

            {loadingLists ? (
              <div className="flex items-center gap-2 text-xs text-slate-500 py-2">
                <Loader2 size={14} className="animate-spin" />
                <span>Đang tải danh sách bộ từ...</span>
              </div>
            ) : mode === "existing" && lists.length > 0 ? (
              <div>
                <label className="block text-xs font-bold text-slate-600 dark:text-slate-300 mb-1.5">
                  Bộ từ đích
                </label>
                <select
                  value={selectedListId}
                  onChange={(e) => setSelectedListId(e.target.value)}
                  className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-sm font-medium focus:outline-none focus:ring-2 focus:ring-emerald-500"
                >
                  {lists.map((list) => (
                    <option key={list.id} value={list.id}>
                      {list.title} ({list.wordCount ?? 0} từ)
                    </option>
                  ))}
                </select>
              </div>
            ) : (
              <div>
                <label className="block text-xs font-bold text-slate-600 dark:text-slate-300 mb-1.5">
                  Tên bộ từ mới
                </label>
                <input
                  type="text"
                  value={newListTitle}
                  onChange={(e) => setNewListTitle(e.target.value)}
                  placeholder="Ví dụ: Từ vựng bài nghe BBC 6 Minute..."
                  maxLength={200}
                  className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-sm font-medium focus:outline-none focus:ring-2 focus:ring-emerald-500"
                />
              </div>
            )}

            {error && (
              <p className="text-xs font-semibold text-rose-600 dark:text-rose-400">{error}</p>
            )}

            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={onClose}
                disabled={submitting}
                className="px-4 py-2 rounded-xl bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-xs font-bold cursor-pointer"
              >
                Hủy
              </button>
              <button
                type="submit"
                disabled={submitting || selectedItems.length === 0}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold disabled:opacity-50 cursor-pointer"
              >
                {submitting && <Loader2 size={14} className="animate-spin" />}
                <span>
                  {isBulk
                    ? `Lưu ${selectedItems.length} từ vào bộ từ`
                    : "Lưu vào bộ từ"}
                </span>
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
