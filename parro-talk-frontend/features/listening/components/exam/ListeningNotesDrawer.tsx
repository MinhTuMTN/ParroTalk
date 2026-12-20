"use client";

import React, { useState } from "react";
import { Highlighter, Plus, StickyNote, Trash2, X } from "lucide-react";
import type {
  ListeningAnnotationDto,
  ListeningContrastTheme,
  ListeningFreeNoteDto,
} from "../../types/listening";
import { getContrastThemeClasses } from "../../utils/listeningLabels";

interface ListeningNotesDrawerProps {
  open: boolean;
  activePartNumber: number;
  highlights: ListeningAnnotationDto[];
  freeNotes: ListeningFreeNoteDto[];
  contrastTheme: ListeningContrastTheme;
  onAddFreeNote: (text: string) => void;
  onDeleteFreeNote: (id: string) => void;
  onDeleteHighlight: (id: string) => void;
  onClose: () => void;
}

export function ListeningNotesDrawer({
  open,
  activePartNumber,
  highlights,
  freeNotes,
  contrastTheme,
  onAddFreeNote,
  onDeleteFreeNote,
  onDeleteHighlight,
  onClose,
}: ListeningNotesDrawerProps) {
  const [draft, setDraft] = useState("");
  if (!open) return null;

  const themeCls = getContrastThemeClasses(contrastTheme);

  const handleAdd = () => {
    const trimmed = draft.trim();
    if (!trimmed) return;
    onAddFreeNote(trimmed);
    setDraft("");
  };

  return (
    <aside
      aria-label="Notes drawer"
      className={`w-80 shrink-0 border-l ${themeCls.border} ${themeCls.surface} ${themeCls.text} flex flex-col h-full`}
    >
      <div className={`px-4 py-3 border-b ${themeCls.border} flex items-center justify-between`}>
        <div className="flex items-center gap-2 font-extrabold text-sm">
          <StickyNote className="w-4 h-4 text-amber-500" />
          Notes
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng Notes"
          className="p-1 rounded-lg opacity-65 hover:opacity-100"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      {/* Quick Free Note Composer */}
      <div className={`p-3 border-b ${themeCls.border} space-y-2`}>
        <textarea
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          rows={2}
          placeholder={`Ghi chú nhanh cho Part ${activePartNumber}...`}
          className={`w-full px-3 py-2 rounded-xl border text-xs resize-none focus:outline-none ${themeCls.input}`}
        />
        <button
          type="button"
          onClick={handleAdd}
          disabled={!draft.trim()}
          className="w-full inline-flex items-center justify-center gap-1.5 px-3 py-1.5 rounded-xl bg-amber-500 hover:bg-amber-600 disabled:opacity-45 text-slate-950 text-xs font-extrabold"
        >
          <Plus className="w-3.5 h-3.5" /> Thêm ghi chú
        </button>
      </div>

      {/* Scrollable Notes & Highlights list */}
      <div className="flex-1 overflow-y-auto p-3 space-y-2.5">
        {freeNotes.length === 0 && highlights.length === 0 && (
          <p className="text-xs opacity-60 text-center py-6 leading-relaxed">
            Your private notes will show here. Select text to highlight or create a note.
          </p>
        )}

        {freeNotes.map((note) => (
          <div
            key={note.id}
            className={`p-3 rounded-xl border ${themeCls.border} ${themeCls.mutedSurface} space-y-1`}
          >
            <div className="flex items-center justify-between gap-2 text-[10px] font-bold opacity-70">
              <span>{note.partNumber ? `Part ${note.partNumber}` : "Ghi chú"}</span>
              <button
                type="button"
                onClick={() => onDeleteFreeNote(note.id)}
                aria-label="Xóa ghi chú"
                className="text-rose-500 hover:opacity-80"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            </div>
            <p className="text-xs whitespace-pre-wrap leading-relaxed">{note.text}</p>
          </div>
        ))}

        {highlights.map((h) => (
          <div
            key={h.id}
            className={`p-3 rounded-xl border ${themeCls.border} ${themeCls.mutedSurface} space-y-1.5`}
          >
            <div className="flex items-center justify-between gap-2 text-[10px] font-bold opacity-70">
              <span className="inline-flex items-center gap-1">
                <Highlighter className="w-3 h-3 text-yellow-500" />
                {h.targetType === "TRANSCRIPT" ? "Transcript" : "Câu hỏi"}
              </span>
              <button
                type="button"
                onClick={() => onDeleteHighlight(h.id)}
                aria-label="Xóa highlight"
                className="text-rose-500 hover:opacity-80"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            </div>
            <p className="text-xs italic border-l-2 border-yellow-400 pl-2">&ldquo;{h.quote}&rdquo;</p>
            {h.noteText && <p className="text-xs font-semibold text-amber-600 dark:text-amber-300">{h.noteText}</p>}
          </div>
        ))}
      </div>
    </aside>
  );
}
