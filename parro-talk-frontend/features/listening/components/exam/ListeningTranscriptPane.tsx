"use client";

import React, { useEffect, useRef } from "react";
import { Play, Volume2 } from "lucide-react";
import type {
  ListeningAnnotationDto,
  ListeningContrastTheme,
  ListeningFontSize,
  ListeningPartDto,
} from "../../types/listening";
import {
  formatClockSeconds,
  getContrastThemeClasses,
  getFontSizeClasses,
} from "../../utils/listeningLabels";
import type { ListeningDictionaryTarget } from "./ListeningDictionaryPopover";
import type { TextSelectionAnchor } from "@/features/reading/components/exam/SelectionToolbar";

export interface TranscriptEvidenceTarget {
  partNumber: number;
  segmentId?: string | null;
  timestampSec?: number | null;
  quote?: string | null;
  nonce: number;
}

interface ListeningTranscriptPaneProps {
  part: ListeningPartDto;
  audioCurrentTime: number;
  isAudioPlaying: boolean;
  highlights: ListeningAnnotationDto[];
  allowDictionary: boolean;
  fontSize: ListeningFontSize;
  contrastTheme: ListeningContrastTheme;
  activeEvidence: TranscriptEvidenceTarget | null;
  onSeekToSegment: (startTime: number) => void;
  onSelectText?: (anchor: TextSelectionAnchor) => void;
  onRemoveHighlight?: (id: string) => void;
  onDoubleClickWord: (target: ListeningDictionaryTarget) => void;
}

const HIGHLIGHT_CLASSES: Record<string, string> = {
  yellow: "bg-yellow-200/90 text-slate-900 rounded px-0.5",
  green: "bg-emerald-200/90 text-slate-900 rounded px-0.5",
  pink: "bg-pink-200/90 text-slate-900 rounded px-0.5",
  blue: "bg-sky-200/90 text-slate-900 rounded px-0.5",
};

export function ListeningTranscriptPane({
  part,
  audioCurrentTime,
  isAudioPlaying,
  highlights,
  allowDictionary,
  fontSize,
  contrastTheme,
  activeEvidence,
  onSeekToSegment,
  onSelectText,
  onRemoveHighlight,
  onDoubleClickWord,
}: ListeningTranscriptPaneProps) {
  const themeCls = getContrastThemeClasses(contrastTheme);
  const fontCls = getFontSizeClasses(fontSize);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!activeEvidence || activeEvidence.partNumber !== part.partNumber) return;
    if (!activeEvidence.segmentId) return;
    const el = document.getElementById(`transcript-seg-${activeEvidence.segmentId}`);
    if (el && typeof el.scrollIntoView === "function") {
      el.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }, [activeEvidence, part.partNumber]);

  const handleMouseUp = (
    segId: string,
    text: string,
    e: React.MouseEvent<HTMLDivElement>
  ) => {
    if (!onSelectText) return;
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed) return;
    const quote = sel.toString().trim();
    if (!quote || quote.length < 2 || quote.length > 500) return;
    const start = text.indexOf(quote);
    if (start === -1) return;
    const range = sel.rangeCount > 0 ? sel.getRangeAt(0) : null;
    const rect = range?.getBoundingClientRect();
    onSelectText({
      targetType: "PASSAGE",
      targetId: segId,
      startOffset: start,
      endOffset: start + quote.length,
      quote,
      contextSentence: text,
      rect: {
        top: rect?.top || e.clientY,
        left: rect ? rect.left + rect.width / 2 : e.clientX,
      },
    });
  };

  const renderText = (text: string, segId: string, isEvidenceSeg: boolean) => {
    const evidenceQuote =
      isEvidenceSeg && activeEvidence?.quote ? activeEvidence.quote.trim() : "";
    if (evidenceQuote) {
      const idx = text.toLowerCase().indexOf(evidenceQuote.toLowerCase());
      if (idx !== -1) {
        return (
          <>
            {text.slice(0, idx)}
            <mark className="bg-amber-300 text-slate-950 font-bold rounded px-1 ring-2 ring-amber-500">
              {text.slice(idx, idx + evidenceQuote.length)}
            </mark>
            {text.slice(idx + evidenceQuote.length)}
          </>
        );
      }
    }

    const segHighlights = highlights.filter(
      (h) =>
        h.targetId === segId &&
        h.startOffset >= 0 &&
        h.endOffset > h.startOffset &&
        h.endOffset <= text.length
    );
    if (segHighlights.length === 0) return text;

    const points = new Set<number>([0, text.length]);
    segHighlights.forEach((h) => {
      points.add(h.startOffset);
      points.add(h.endOffset);
    });
    const sorted = Array.from(points).sort((a, b) => a - b);
    return sorted.slice(0, -1).map((s, i) => {
      const e = sorted[i + 1];
      const ann = segHighlights.find((h) => h.startOffset <= s && h.endOffset >= e);
      const slice = text.slice(s, e);
      if (!ann) return <React.Fragment key={i}>{slice}</React.Fragment>;
      return (
        <mark
          key={i}
          className={`${HIGHLIGHT_CLASSES[ann.color] ?? HIGHLIGHT_CLASSES.yellow} cursor-pointer`}
          title={ann.noteText ? `Ghi chú: ${ann.noteText}` : "Click để xóa highlight"}
          onClick={(ev) => {
            ev.stopPropagation();
            onRemoveHighlight?.(ann.id);
          }}
        >
          {slice}
        </mark>
      );
    });
  };

  return (
    <div
      ref={containerRef}
      className={`p-5 sm:p-6 space-y-4 min-h-full ${themeCls.surface} ${themeCls.text}`}
    >
      <div className={`pb-3 border-b ${themeCls.border}`}>
        <p className="text-[11px] font-extrabold uppercase tracking-wider text-brand-700 dark:text-emerald-300">
          Transcript đồng bộ Audio · Part {part.partNumber}
        </p>
        <h2 className="text-base font-extrabold mt-0.5">{part.title}</h2>
        <p className="text-xs opacity-65 mt-1">
          Nhấn vào bất kỳ câu nào để nhảy tới đúng đoạn audio tương ứng.
          {allowDictionary ? " Bôi đen hoặc double-click từ để tra từ điển." : ""}
        </p>
      </div>

      {part.transcriptSegments.length === 0 ? (
        <div className={`p-6 rounded-2xl border border-dashed ${themeCls.border} text-center text-sm opacity-70`}>
          Part này chưa có dữ liệu Transcript. Bạn vẫn có thể tua thanh audio để nghe lại.
        </div>
      ) : (
        <div className="space-y-2.5">
          {part.transcriptSegments.map((seg) => {
            const isSpoken =
              audioCurrentTime >= seg.startTime && audioCurrentTime < seg.endTime;
            const isEvidenceSeg =
              activeEvidence?.partNumber === part.partNumber &&
              activeEvidence?.segmentId === seg.id;

            return (
              <div
                key={seg.id}
                id={`transcript-seg-${seg.id}`}
                onMouseUp={(e) => handleMouseUp(seg.id, seg.text, e)}
                onDoubleClick={() => {
                  if (!allowDictionary) return;
                  const raw = window.getSelection()?.toString().trim() ?? "";
                  const cleaned = raw.replace(/^[^a-zA-Z-]+|[^a-zA-Z-]+$/g, "");
                  if (cleaned.length >= 2) {
                    onDoubleClickWord({
                      selectionText: cleaned,
                      contextSentence: seg.text,
                      partTitle: part.title,
                    });
                  }
                }}
                className={`p-3 rounded-2xl border transition-all ${
                  isEvidenceSeg
                    ? "border-amber-500 bg-amber-50/70 dark:bg-amber-950/30 ring-1 ring-amber-400"
                    : isSpoken
                    ? "border-emerald-500 bg-emerald-50/70 dark:bg-emerald-950/30"
                    : `${themeCls.border} hover:border-brand-400`
                }`}
              >
                <div className="flex items-center justify-between gap-2 mb-1">
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={() => onSeekToSegment(seg.startTime)}
                      aria-label={`Phát từ ${formatClockSeconds(seg.startTime)}`}
                      className="inline-flex items-center gap-1 px-2 py-0.5 rounded-lg bg-slate-900 dark:bg-emerald-600 text-white text-[10px] font-mono font-bold hover:opacity-90"
                    >
                      {isSpoken && isAudioPlaying ? (
                        <Volume2 className="w-3 h-3" />
                      ) : (
                        <Play className="w-2.5 h-2.5 fill-current" />
                      )}
                      {formatClockSeconds(seg.startTime)}
                    </button>
                    {seg.speaker && (
                      <span className="text-[11px] font-extrabold opacity-80">
                        {seg.speaker}
                      </span>
                    )}
                  </div>
                </div>
                <p className={`${fontCls.passageText} leading-relaxed select-text`}>
                  {renderText(seg.text, seg.id, isEvidenceSeg)}
                </p>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
