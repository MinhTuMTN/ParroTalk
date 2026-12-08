"use client";

import React, { useState } from "react";
import { BookOpenCheck, Highlighter, MessageSquarePlus, X } from "lucide-react";
import type { HighlightColor } from "../../types/reading";

export interface TextSelectionAnchor {
  targetType: "PASSAGE" | "QUESTION";
  targetId: string;
  startOffset: number;
  endOffset: number;
  quote: string;
  contextSentence: string;
  rect: { top: number; left: number };
}

interface SelectionToolbarProps {
  selection: TextSelectionAnchor | null;
  allowDictionary: boolean;
  onHighlight: (color: HighlightColor, noteText?: string) => void;
  onLookupDictionary: () => void;
  onClose: () => void;
}

const COLOR_DOTS: { color: HighlightColor; bg: string; label: string }[] = [
  { color: "yellow", bg: "bg-yellow-300 border-yellow-500", label: "Vàng" },
  { color: "green", bg: "bg-emerald-300 border-emerald-500", label: "Xanh lá" },
  { color: "pink", bg: "bg-pink-300 border-pink-500", label: "Hồng" },
  { color: "blue", bg: "bg-sky-300 border-sky-500", label: "Xanh dương" },
];

export function SelectionToolbar({
  selection,
  allowDictionary,
  onHighlight,
  onLookupDictionary,
  onClose,
}: SelectionToolbarProps) {
  const [noteOpen, setNoteOpen] = useState(false);
  const [noteText, setNoteText] = useState("");

  if (!selection) return null;

  const top = Math.max(58, selection.rect.top - 52);
  const left = Math.max(16, selection.rect.left);

  return (
    <div
      style={{ top: `${top}px`, left: `${left}px` }}
      className="fixed z-50 -translate-x-1/2 bg-slate-900 text-white rounded-2xl shadow-xl border border-slate-700 px-2.5 py-2 flex flex-col gap-2 max-w-xs"
      onMouseDown={(e) => e.stopPropagation()}
    >
      <div className="flex items-center gap-1.5 flex-wrap">
        <div className="flex items-center gap-1 pr-1.5 border-r border-slate-700">
          <Highlighter className="w-3.5 h-3.5 text-yellow-300 mr-0.5" />
          {COLOR_DOTS.map((dot) => (
            <button
              key={dot.color}
              type="button"
              title={`Highlight (${dot.label})`}
              onClick={() => {
                onHighlight(dot.color);
                setNoteOpen(false);
                setNoteText("");
              }}
              className={`w-5 h-5 rounded-full border ${dot.bg} hover:scale-110 transition-transform`}
            />
          ))}
        </div>

        <button
          type="button"
          onClick={() => setNoteOpen((v) => !v)}
          className="inline-flex items-center gap-1 px-2 py-1 rounded-lg text-xs font-bold hover:bg-slate-800"
        >
          <MessageSquarePlus className="w-3.5 h-3.5 text-amber-300" />
          Note
        </button>

        {allowDictionary && (
          <button
            type="button"
            onClick={() => {
              onLookupDictionary();
              setNoteOpen(false);
            }}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-bold bg-brand-600 hover:bg-brand-500 text-white"
          >
            <BookOpenCheck className="w-3.5 h-3.5" />
            Tra từ
          </button>
        )}

        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng thanh công cụ"
          className="p-1 rounded-lg text-slate-400 hover:text-white"
        >
          <X className="w-3.5 h-3.5" />
        </button>
      </div>

      {noteOpen && (
        <div className="flex items-center gap-1.5 pt-1 border-t border-slate-700">
          <input
            value={noteText}
            onChange={(e) => setNoteText(e.target.value)}
            placeholder="Nhập ghi chú nhanh..."
            className="flex-1 bg-slate-800 text-white text-xs px-2.5 py-1.5 rounded-lg border border-slate-600 focus:outline-none focus:border-amber-400"
            autoFocus
            onKeyDown={(e) => {
              if (e.key === "Enter" && noteText.trim()) {
                onHighlight("yellow", noteText.trim());
                setNoteOpen(false);
                setNoteText("");
              }
            }}
          />
          <button
            type="button"
            onClick={() => {
              if (!noteText.trim()) return;
              onHighlight("yellow", noteText.trim());
              setNoteOpen(false);
              setNoteText("");
            }}
            className="px-2.5 py-1.5 rounded-lg bg-amber-500 hover:bg-amber-600 text-xs font-bold text-slate-950"
          >
            Lưu
          </button>
        </div>
      )}
    </div>
  );
}
