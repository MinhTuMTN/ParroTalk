"use client";

import { useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  ArrowRight,
  BookmarkPlus,
  CheckCircle2,
  FolderPlus,
  Loader2,
  LogIn,
} from "lucide-react";
import type { VocabularyListSummaryResponse } from "../../types/customList";
import type {
  LookupExistingListInfo,
  SaveLookupVocabularyResponse,
} from "../../types/lookup";
import { saveLookedUpVocabulary } from "../../services/vocabularyLookupService";

export const DEFAULT_LIST_VALUE = "__default__";
export const NEW_LIST_VALUE = "__new__";

interface LookupSaveBarProps {
  vocabularyId: string;
  selectedSenseIds: string[];
  selectedIdiomIds: string[];
  selectedPhrasalVerbIds: string[];
  userNote: string;
  onUserNoteChange: (note: string) => void;
  myLists: VocabularyListSummaryResponse[];
  loadingLists: boolean;
  targetListValue: string;
  onTargetListChange: (value: string) => void;
  newListTitle: string;
  onNewListTitleChange: (title: string) => void;
  existingInLists?: LookupExistingListInfo[];
  lockedListId?: string;
  lockedListTitle?: string;
  isAuthenticated: boolean;
  onSaved?: (result: SaveLookupVocabularyResponse) => void | Promise<void>;
  onListsUpdated?: () => void | Promise<void>;
}

export function LookupSaveBar({
  vocabularyId,
  selectedSenseIds,
  selectedIdiomIds,
  selectedPhrasalVerbIds,
  userNote,
  onUserNoteChange,
  myLists,
  loadingLists,
  targetListValue,
  onTargetListChange,
  newListTitle,
  onNewListTitleChange,
  existingInLists = [],
  lockedListId,
  lockedListTitle,
  isAuthenticated,
  onSaved,
  onListsUpdated,
}: LookupSaveBarProps) {
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedFeedback, setSavedFeedback] = useState<{
    response: SaveLookupVocabularyResponse;
    savedCount: number;
    updated: boolean;
  } | null>(null);

  const selectedCount =
    selectedSenseIds.length +
    selectedIdiomIds.length +
    selectedPhrasalVerbIds.length;

  const effectiveListId = lockedListId
    ? lockedListId
    : targetListValue !== DEFAULT_LIST_VALUE && targetListValue !== NEW_LIST_VALUE
      ? targetListValue
      : undefined;

  const isUpdatingExisting = Boolean(
    effectiveListId && existingInLists.some((ex) => ex.listId === effectiveListId)
  );

  const isCreatingNew = !lockedListId && targetListValue === NEW_LIST_VALUE;
  const canSubmit =
    isAuthenticated &&
    selectedCount > 0 &&
    !saving &&
    (!isCreatingNew || Boolean(newListTitle.trim()));

  const handleSave = async () => {
    if (!canSubmit) return;
    const countSnapshot = selectedCount;
    const wasUpdatingExisting = isUpdatingExisting;

    setSaving(true);
    setError(null);
    setSavedFeedback(null);

    try {
      const response = await saveLookedUpVocabulary({
        vocabularyId,
        listId: effectiveListId,
        newListTitle: isCreatingNew ? newListTitle.trim() : undefined,
        selectedSenseIds,
        selectedIdiomIds,
        selectedPhrasalVerbIds,
        userNote: userNote.trim() || undefined,
      });

      const itemSelectedCount = response.item
        ? (response.item.selectedSenseIds?.length ?? 0) +
          (response.item.selectedIdiomIds?.length ?? 0) +
          (response.item.selectedPhrasalVerbIds?.length ?? 0)
        : undefined;
      const resolvedCount =
        typeof response.selectedCount === "number"
          ? response.selectedCount
          : (itemSelectedCount ?? countSnapshot);
      const isCreatedNew = Boolean(
        response.createdNewList ?? response.createdList
      );
      const resolvedUpdated =
        typeof response.updatedExistingItem === "boolean"
          ? response.updatedExistingItem
          : !isCreatedNew && wasUpdatingExisting;

      setSavedFeedback({
        response,
        savedCount: resolvedCount,
        updated: resolvedUpdated,
      });
      if (isCreatingNew) {
        onNewListTitleChange("");
      }
      await onListsUpdated?.();
      await onSaved?.(response);
    } catch (err: unknown) {
      const axiosMsg = (err as { response?: { data?: { message?: string } } })
        ?.response?.data?.message;
      setError(
        axiosMsg ||
          (err instanceof Error
            ? err.message
            : "Không thể lưu từ vựng vào danh sách. Vui lòng thử lại.")
      );
    } finally {
      setSaving(false);
    }
  };

  if (!isAuthenticated) {
    return (
      <div className="rounded-2xl border border-ink-200/80 bg-white p-5 shadow-card">
        <div className="flex flex-col items-start justify-between gap-4 sm:flex-row sm:items-center">
          <div>
            <p className="text-sm font-bold text-ink-900">
              Bạn đã chọn {selectedCount} mục kiến thức
            </p>
            <p className="mt-0.5 text-xs text-ink-500">
              Đăng nhập để lưu các nét nghĩa và cụm từ đã chọn vào danh sách ôn tập cá nhân.
            </p>
          </div>
          <Link
            href="/login"
            className="inline-flex items-center gap-2 rounded-xl bg-brand-600 px-4 py-2.5 text-xs font-bold text-white shadow-sm hover:bg-brand-700"
          >
            <LogIn className="h-4 w-4" /> Đăng nhập để lưu
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="rounded-2xl border border-ink-200/80 bg-white p-5 shadow-card space-y-4">
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        {/* Target list selector */}
        <div>
          <label className="block text-xs font-bold text-ink-700">
            Danh sách đích
          </label>
          {lockedListId ? (
            <div className="mt-1.5 flex items-center gap-2 rounded-xl border border-brand-200 bg-brand-50/50 px-3.5 py-2.5 text-xs font-semibold text-brand-800">
              <BookmarkPlus className="h-4 w-4 text-brand-600" />
              <span>{lockedListTitle || "Danh sách hiện tại"}</span>
              {isUpdatingExisting && (
                <span className="ml-auto rounded-full bg-brand-100 px-2 py-0.5 text-[10px] font-bold text-brand-700">
                  Đã có trong danh sách
                </span>
              )}
            </div>
          ) : (
            <div className="mt-1.5 space-y-2">
              <select
                value={targetListValue}
                disabled={loadingLists}
                onChange={(e) => {
                  setSavedFeedback(null);
                  onTargetListChange(e.target.value);
                }}
                className="w-full rounded-xl border border-ink-200 bg-white px-3.5 py-2.5 text-xs font-semibold text-ink-900 focus:border-brand-500 focus:outline-hidden sm:text-sm"
              >
                {!myLists.some(
                  (l) => l.title.trim().toLowerCase() === "từ vựng của tôi"
                ) && (
                  <option value={DEFAULT_LIST_VALUE}>
                    Từ vựng của tôi (Mặc định)
                  </option>
                )}
                {myLists.map((list) => {
                  const hasWord = existingInLists.some(
                    (ex) => ex.listId === list.id
                  );
                  return (
                    <option key={list.id} value={list.id}>
                      {list.title} ({list.wordCount} từ)
                      {hasWord ? " — Đã có từ này" : ""}
                    </option>
                  );
                })}
                <option value={NEW_LIST_VALUE}>+ Tạo danh sách mới</option>
              </select>

              {isCreatingNew && (
                <div className="relative">
                  <FolderPlus className="pointer-events-none absolute top-2.5 left-3.5 h-4 w-4 text-brand-600" />
                  <input
                    type="text"
                    value={newListTitle}
                    onChange={(e) => onNewListTitleChange(e.target.value)}
                    placeholder="Nhập tên danh sách mới (VD: IELTS Reading Academic)..."
                    className="w-full rounded-xl border border-brand-300 bg-brand-50/30 py-2 pr-3.5 pl-10 text-xs text-ink-900 focus:border-brand-500 focus:outline-hidden sm:text-sm"
                  />
                </div>
              )}
            </div>
          )}
        </div>

        {/* Optional User Note */}
        <div>
          <label className="block text-xs font-bold text-ink-700">
            Ghi chú cá nhân (tuỳ chọn)
          </label>
          <input
            type="text"
            value={userNote}
            onChange={(e) => {
              setSavedFeedback(null);
              onUserNoteChange(e.target.value);
            }}
            placeholder="VD: Hay dùng trong IELTS Writing Task 2..."
            className="mt-1.5 w-full rounded-xl border border-ink-200 px-3.5 py-2.5 text-xs text-ink-900 focus:border-brand-500 focus:outline-hidden sm:text-sm"
          />
        </div>
      </div>

      {/* Error & Success Feedback */}
      {error && (
        <div className="flex items-center gap-2 rounded-xl border border-coral-200 bg-coral-50 px-3.5 py-2.5 text-xs font-medium text-coral-700">
          <AlertCircle className="h-4 w-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {savedFeedback && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs text-emerald-800">
          <div className="flex items-center gap-2 font-semibold">
            <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-600" />
            <span>
              {savedFeedback.updated
                ? `Đã cập nhật ${savedFeedback.savedCount} mục trong "${savedFeedback.response.listTitle}".`
                : `Đã lưu ${savedFeedback.savedCount} mục vào "${savedFeedback.response.listTitle}".`}
            </span>
          </div>
          {!lockedListId && (
            <Link
              href={`/vocabulary/lists/${savedFeedback.response.listId}`}
              className="inline-flex items-center gap-1 font-bold text-brand-700 hover:underline"
            >
              Mở danh sách <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          )}
        </div>
      )}

      {/* Footer Action Row */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-t border-ink-100 pt-3">
        <div className="text-xs text-ink-600">
          Đã chọn{" "}
          <span className="font-bold text-ink-900">{selectedCount}</span> mục (
          {selectedSenseIds.length} nét nghĩa
          {selectedIdiomIds.length + selectedPhrasalVerbIds.length > 0
            ? `, ${selectedIdiomIds.length + selectedPhrasalVerbIds.length} cụm từ`
            : ""}
          )
        </div>

        <button
          type="button"
          disabled={!canSubmit}
          onClick={handleSave}
          className="inline-flex items-center gap-2 rounded-xl bg-brand-600 px-5 py-2.5 text-xs font-bold text-white shadow-sm transition hover:bg-brand-700 disabled:cursor-not-allowed disabled:opacity-50 sm:text-sm"
        >
          {saving ? (
            <>
              <Loader2 className="h-4 w-4 animate-spin" /> Đang lưu...
            </>
          ) : isUpdatingExisting ? (
            <>
              <BookmarkPlus className="h-4 w-4" /> Cập nhật trong danh sách
            </>
          ) : (
            <>
              <BookmarkPlus className="h-4 w-4" /> Lưu {selectedCount} mục vào danh sách
            </>
          )}
        </button>
      </div>
    </div>
  );
}
