"use client";

import React, { useEffect, useRef } from "react";
import { MessageSquare, Trash2 } from "lucide-react";
import type {
  ReadingAnnotationDto,
  ReadingContrastTheme,
  ReadingFontSize,
  ReadingPassageDto,
  ReadingQuestionGroupDto,
} from "../../types/reading";
import {
  getContrastThemeClasses,
  getFontSizeClasses,
} from "../../utils/questionLabels";
import type { DictionaryQueryTarget } from "./ReadingDictionaryPopover";
import type { TextSelectionAnchor } from "./SelectionToolbar";

export interface EvidenceHighlightTarget {
  paragraphId?: string | null;
  quote?: string | null;
  nonce: number;
}

interface PassagePaneProps {
  passage: ReadingPassageDto;
  passageGroups: ReadingQuestionGroupDto[];
  highlights: ReadingAnnotationDto[];
  userAnswers: Record<string, string>;
  allowDictionary: boolean;
  isSubmitted: boolean;
  fontSize: ReadingFontSize;
  contrastTheme: ReadingContrastTheme;
  activeEvidence: EvidenceHighlightTarget | null;
  onSelectText: (anchor: TextSelectionAnchor) => void;
  onRemoveHighlight: (id: string) => void;
  onDoubleClickWord: (target: DictionaryQueryTarget) => void;
  onAssignQuestionAnswer: (questionNumber: number, value: string) => void;
}

const HIGHLIGHT_CLASSES: Record<string, string> = {
  yellow: "bg-yellow-200/90 text-slate-900 rounded px-0.5",
  green: "bg-emerald-200/90 text-slate-900 rounded px-0.5",
  pink: "bg-pink-200/90 text-slate-900 rounded px-0.5",
  blue: "bg-sky-200/90 text-slate-900 rounded px-0.5",
};

interface TextSegment {
  text: string;
  annotation?: ReadingAnnotationDto;
  isEvidence?: boolean;
}

function isIgnoredOffsetNode(node: Node, boundary: HTMLElement): boolean {
  let curr: Node | null = node.nodeType === Node.TEXT_NODE ? node.parentNode : node;
  while (curr && curr !== boundary) {
    if (
      curr instanceof HTMLElement &&
      curr.getAttribute("data-ignore-offset") === "true"
    ) {
      return true;
    }
    curr = curr.parentNode;
  }
  return false;
}

function resolveSelectionOffsetsInContainer(
  bodyEl: HTMLElement | null,
  sel: Selection,
  fullText: string,
  quote: string
): { start: number; end: number } | null {
  const rawSel = sel.toString();
  const leadingWs = rawSel.length - rawSel.trimStart().length;

  if (
    bodyEl &&
    typeof sel.rangeCount === "number" &&
    sel.rangeCount > 0 &&
    typeof sel.getRangeAt === "function"
  ) {
    const range = sel.getRangeAt(0);
    if (
      range &&
      typeof Node !== "undefined" &&
      range.startContainer instanceof Node &&
      bodyEl.contains(range.startContainer) &&
      !isIgnoredOffsetNode(range.startContainer, bodyEl)
    ) {
      try {
        const preRange = range.cloneRange();
        preRange.selectNodeContents(bodyEl);
        preRange.setEnd(range.startContainer, range.startOffset);
        const frag = preRange.cloneContents();
        frag.querySelectorAll('[data-ignore-offset="true"]').forEach((el) => el.remove());
        const candidateStart = Math.max(0, (frag.textContent ?? "").length + leadingWs);
        const candidateEnd = Math.min(fullText.length, candidateStart + quote.length);
        if (fullText.slice(candidateStart, candidateEnd) === quote) {
          return { start: candidateStart, end: candidateEnd };
        }
        const nearbyIdx = fullText.indexOf(quote, Math.max(0, candidateStart - 16));
        if (nearbyIdx !== -1) {
          return { start: nearbyIdx, end: nearbyIdx + quote.length };
        }
      } catch {
        // Fallback to indexOf below
      }
    }
  }

  const fallbackIdx = fullText.indexOf(quote);
  if (fallbackIdx === -1) return null;
  return { start: fallbackIdx, end: fallbackIdx + quote.length };
}

function extractEnclosingSentence(fullText: string, start: number, end: number): string {
  const safeStart = Math.max(0, start);
  const safeEnd = Math.min(fullText.length, end);
  let left = safeStart;
  while (left > 0 && !/[.!?]\s/.test(fullText.slice(Math.max(0, left - 2), left))) {
    left--;
  }
  let right = safeEnd;
  while (right < fullText.length && !/[.!?]/.test(fullText[right])) {
    right++;
  }
  if (right < fullText.length) right++;
  return fullText.slice(left, right).trim();
}

function segmentParagraphText(
  text: string,
  annotations: ReadingAnnotationDto[],
  evidenceQuote?: string | null
): TextSegment[] {
  const points = new Set<number>([0, text.length]);

  const validAnnotations = annotations.filter(
    (a) => a.startOffset >= 0 && a.endOffset > a.startOffset && a.endOffset <= text.length
  );
  validAnnotations.forEach((a) => {
    points.add(a.startOffset);
    points.add(a.endOffset);
  });

  let evStart = -1;
  let evEnd = -1;
  if (evidenceQuote && evidenceQuote.trim().length > 0) {
    const idx = text.toLowerCase().indexOf(evidenceQuote.trim().toLowerCase());
    if (idx !== -1) {
      evStart = idx;
      evEnd = idx + evidenceQuote.trim().length;
      points.add(evStart);
      points.add(evEnd);
    }
  }

  const sorted = Array.from(points).sort((a, b) => a - b);
  const segments: TextSegment[] = [];
  for (let i = 0; i < sorted.length - 1; i++) {
    const s = sorted[i];
    const e = sorted[i + 1];
    if (e <= s) continue;
    const ann = validAnnotations.find((a) => a.startOffset <= s && a.endOffset >= e);
    const isEvidence = evStart !== -1 && s >= evStart && e <= evEnd;
    segments.push({
      text: text.slice(s, e),
      annotation: ann,
      isEvidence,
    });
  }
  return segments;
}

export function PassagePane({
  passage,
  passageGroups,
  highlights,
  userAnswers,
  allowDictionary,
  isSubmitted,
  fontSize,
  contrastTheme,
  activeEvidence,
  onSelectText,
  onRemoveHighlight,
  onDoubleClickWord,
  onAssignQuestionAnswer,
}: PassagePaneProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const fontCls = getFontSizeClasses(fontSize);
  const themeCls = getContrastThemeClasses(contrastTheme);

  const matchingHeadingsGroup = passageGroups.find(
    (g) => g.questionType === "MATCHING_HEADINGS"
  );

  useEffect(() => {
    if (!activeEvidence || !containerRef.current) return;
    const activeMark = containerRef.current.querySelector('[data-evidence-active="true"]');
    if (activeMark && typeof activeMark.scrollIntoView === "function") {
      activeMark.scrollIntoView({ behavior: "smooth", block: "center" });
      return;
    }
    if (activeEvidence.paragraphId) {
      const candidates = containerRef.current.querySelectorAll("[data-paragraph-id]");
      for (const paraEl of Array.from(candidates)) {
        if (
          paraEl.getAttribute("data-paragraph-id") === activeEvidence.paragraphId &&
          typeof paraEl.scrollIntoView === "function"
        ) {
          paraEl.scrollIntoView({ behavior: "smooth", block: "center" });
          break;
        }
      }
    }
  }, [activeEvidence]);

  const handleParagraphMouseUp = (
    paraId: string,
    fullText: string,
    e: React.MouseEvent<HTMLParagraphElement>
  ) => {
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed) return;
    const quote = sel.toString().trim();
    if (!quote || quote.length < 2 || quote.length > 500) return;

    const bodyEl = e.currentTarget.querySelector<HTMLElement>('[data-passage-body="true"]');
    const resolved = resolveSelectionOffsetsInContainer(bodyEl, sel, fullText, quote);
    if (!resolved) return;

    const range =
      typeof sel.rangeCount === "number" && sel.rangeCount > 0 && typeof sel.getRangeAt === "function"
        ? sel.getRangeAt(0)
        : null;
    const rect = range?.getBoundingClientRect();

    onSelectText({
      targetType: "PASSAGE",
      targetId: paraId,
      startOffset: resolved.start,
      endOffset: resolved.end,
      quote,
      contextSentence: extractEnclosingSentence(fullText, resolved.start, resolved.end),
      rect: {
        top: rect?.top || e.clientY,
        left: rect ? rect.left + rect.width / 2 : e.clientX,
      },
    });
  };

  const handleParagraphDoubleClick = (
    fullText: string,
    e: React.MouseEvent<HTMLParagraphElement>
  ) => {
    if (!allowDictionary) return;
    const sel = window.getSelection();
    const rawWord = sel?.toString().trim() ?? "";
    const cleaned = rawWord.replace(/^[^a-zA-Z-]+|[^a-zA-Z-]+$/g, "");
    if (!cleaned || cleaned.length < 2) return;

    const bodyEl = e.currentTarget.querySelector<HTMLElement>('[data-passage-body="true"]');
    const resolved = sel ? resolveSelectionOffsetsInContainer(bodyEl, sel, fullText, cleaned) : null;
    const idx = resolved ? resolved.start : fullText.toLowerCase().indexOf(cleaned.toLowerCase());
    const contextSentence =
      idx !== -1
        ? extractEnclosingSentence(fullText, idx, idx + cleaned.length)
        : fullText.slice(0, 260);

    onDoubleClickWord({
      selectionText: cleaned,
      contextSentence,
      passageTitle: passage.title,
    });
  };

  return (
    <div
      ref={containerRef}
      className={`p-5 sm:p-7 space-y-5 min-h-full ${themeCls.surface} ${themeCls.text}`}
    >
      <div className={`pb-4 border-b ${themeCls.border}`}>
        <p className="text-xs font-extrabold uppercase tracking-wider text-brand-600 dark:text-emerald-400">
          {passage.subtitle || `Reading Passage ${passage.passageNumber}`}
        </p>
        <h2 className="text-xl sm:text-2xl font-extrabold mt-1 leading-snug">
          {passage.title}
        </h2>
        {allowDictionary && (
          <p className={`text-[11px] mt-2 ${themeCls.mutedText}`}>
            Mẹo: Nhấp đúp (double-click) vào bất kỳ từ nào hoặc bôi đen cụm từ để tra từ điển &amp; lưu Sổ từ vựng.
          </p>
        )}
      </div>

      <div className={`space-y-5 ${fontCls.passageText}`}>
        {passage.paragraphs.map((para) => {
          const paraAnnotations = highlights.filter(
            (h) => h.targetType === "PASSAGE" && h.targetId === para.id
          );
          const evidenceMatchesPara =
            Boolean(activeEvidence?.quote) &&
            (!activeEvidence?.paragraphId ||
              activeEvidence.paragraphId === para.id ||
              para.text
                .toLowerCase()
                .includes((activeEvidence.quote ?? "").trim().toLowerCase()));

          const segments = segmentParagraphText(
            para.text,
            paraAnnotations,
            evidenceMatchesPara ? activeEvidence?.quote : null
          );

          // Optional inline heading drop target when MATCHING_HEADINGS targets paragraph labels
          const headingQuestion = matchingHeadingsGroup?.questions.find(
            (q) =>
              (q.placeholderLabel &&
                para.label &&
                q.placeholderLabel.toUpperCase() === para.label.toUpperCase()) ||
              q.prompt.trim().toUpperCase().endsWith(` ${para.label?.toUpperCase()}`)
          );
          const assignedHeadingKey = headingQuestion
            ? userAnswers[String(headingQuestion.questionNumber)] || ""
            : "";
          const assignedHeadingText = matchingHeadingsGroup?.sharedOptions.find(
            (o) => o.key === assignedHeadingKey
          )?.text;

          return (
            <div
              key={para.id}
              data-paragraph-id={para.id}
              className="space-y-2"
            >
              {headingQuestion && !isSubmitted && (
                <div
                  onDragOver={(e) => e.preventDefault()}
                  onDrop={(e) => {
                    e.preventDefault();
                    const key = e.dataTransfer.getData("text/plain");
                    if (key) {
                      onAssignQuestionAnswer(headingQuestion.questionNumber, key);
                    }
                  }}
                  className={`px-3 py-2 rounded-xl border border-dashed text-xs flex items-center justify-between gap-2 ${
                    assignedHeadingKey
                      ? "border-brand-500 bg-brand-50/70 text-brand-800 dark:bg-emerald-950/50 dark:text-emerald-200"
                      : `${themeCls.border} ${themeCls.mutedSurface}`
                  }`}
                >
                  <span className="font-bold">
                    Q{headingQuestion.questionNumber} (Heading cho đoạn {para.label}):{" "}
                    {assignedHeadingKey ? (
                      <span>
                        <strong>{assignedHeadingKey}</strong> — {assignedHeadingText}
                      </span>
                    ) : (
                      <span className="font-normal opacity-75">
                        Kéo tiêu đề từ cột phải vào đây hoặc chọn dropdown
                      </span>
                    )}
                  </span>
                  {assignedHeadingKey && (
                    <button
                      type="button"
                      onClick={() => onAssignQuestionAnswer(headingQuestion.questionNumber, "")}
                      className="text-[11px] font-bold text-rose-500 hover:underline"
                    >
                      Xóa
                    </button>
                  )}
                </div>
              )}

              <p
                onMouseUp={(e) => handleParagraphMouseUp(para.id, para.text, e)}
                onDoubleClick={(e) => handleParagraphDoubleClick(para.text, e)}
                className="select-text"
              >
                {para.label && (
                  <span
                    data-ignore-offset="true"
                    className="select-none inline-flex items-center justify-center w-6 h-6 mr-2 rounded-md bg-brand-100 dark:bg-emerald-900/60 text-brand-800 dark:text-emerald-200 font-extrabold text-xs align-baseline"
                  >
                    {para.label}
                  </span>
                )}
                <span data-passage-body="true">
                  {segments.map((seg, idx) => {
                    if (seg.isEvidence) {
                      return (
                        <mark
                          key={idx}
                          data-evidence-active="true"
                          className="bg-emerald-300/90 text-slate-950 ring-2 ring-emerald-600 rounded px-1 py-0.5 font-medium transition-all"
                        >
                          {seg.text}
                        </mark>
                      );
                    }
                    if (seg.annotation) {
                      const ann = seg.annotation;
                      return (
                        <mark
                          key={idx}
                          title={ann.noteText ? `Ghi chú: ${ann.noteText}` : "Click để xóa highlight"}
                          className={`${HIGHLIGHT_CLASSES[ann.color] ?? HIGHLIGHT_CLASSES.yellow} inline group relative cursor-pointer`}
                          onClick={(ev) => {
                            ev.stopPropagation();
                            const curSel = window.getSelection();
                            if (curSel && !curSel.isCollapsed && curSel.toString().trim().length > 0) {
                              return;
                            }
                            onRemoveHighlight(ann.id);
                          }}
                        >
                          {seg.text}
                          {ann.noteText && (
                            <span
                              data-ignore-offset="true"
                              className="select-none inline-flex items-center gap-0.5 ml-1 px-1 py-0.2 bg-amber-500 text-white rounded text-[10px] font-bold align-middle"
                            >
                              <MessageSquare className="w-2.5 h-2.5" />
                              {ann.noteText}
                            </span>
                          )}
                        </mark>
                      );
                    }
                    return <React.Fragment key={idx}>{seg.text}</React.Fragment>;
                  })}
                </span>
              </p>

              {/* Inline quick remove chip list if paragraph has notes */}
              {paraAnnotations.some((a) => Boolean(a.noteText)) && (
                <div className="flex flex-wrap gap-1.5 pt-1">
                  {paraAnnotations
                    .filter((a) => Boolean(a.noteText))
                    .map((ann) => (
                      <span
                        key={ann.id}
                        className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-amber-100 dark:bg-amber-950/60 text-amber-900 dark:text-amber-200 text-[11px] font-medium"
                      >
                        <MessageSquare className="w-3 h-3 shrink-0" />
                        <span>{ann.noteText}</span>
                        <button
                          type="button"
                          onClick={() => onRemoveHighlight(ann.id)}
                          aria-label="Xóa ghi chú"
                          className="hover:text-rose-600"
                        >
                          <Trash2 className="w-3 h-3" />
                        </button>
                      </span>
                    ))}
                </div>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}
