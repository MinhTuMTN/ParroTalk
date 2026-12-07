"use client";

import React, { useState } from "react";
import { Flag, MessageSquare, ZoomIn } from "lucide-react";
import type {
  ReadingAnnotationDto,
  ReadingAnswerSpecDto,
  ReadingContrastTheme,
  ReadingFontSize,
  ReadingPassageDto,
  ReadingQuestionGroupDto,
  ReadingQuestionItemDto,
  ReadingQuestionResultDto,
} from "../../types/reading";
import {
  formatQuestionTypeLabel,
  getContrastThemeClasses,
  getFontSizeClasses,
} from "../../utils/questionLabels";
import type { DictionaryQueryTarget } from "./ReadingDictionaryPopover";
import type { TextSelectionAnchor } from "./SelectionToolbar";
import { QuestionReviewCard } from "./QuestionReviewCard";

interface QuestionPaneProps {
  testId: string;
  passage: ReadingPassageDto;
  groups: ReadingQuestionGroupDto[];
  highlights?: ReadingAnnotationDto[];
  userAnswers: Record<string, string>;
  reviewFlags: number[];
  activeQuestion: number;
  isSubmitted: boolean;
  isAuthenticated: boolean;
  allowDictionary: boolean;
  fontSize: ReadingFontSize;
  contrastTheme: ReadingContrastTheme;
  resultsByQuestion: Map<number, ReadingQuestionResultDto>;
  filterWrongOnly: boolean;
  onSelectQuestion: (qNum: number) => void;
  onChangeAnswer: (qNum: number, value: string) => void;
  onToggleReviewFlag: (qNum: number) => void;
  onLocateEvidence: (paragraphId?: string | null, quote?: string | null) => void;
  onExplanationUpdated: (spec: ReadingAnswerSpecDto) => void;
  onSelectText?: (anchor: TextSelectionAnchor) => void;
  onRemoveHighlight?: (id: string) => void;
  onDoubleClickWord: (target: DictionaryQueryTarget) => void;
}

const BLANK_TOKEN_REGEX = /(\{\{\d+\}\})/g;

const HIGHLIGHT_CLASSES: Record<string, string> = {
  yellow: "bg-yellow-200/90 text-slate-900 rounded px-0.5",
  green: "bg-emerald-200/90 text-slate-900 rounded px-0.5",
  pink: "bg-pink-200/90 text-slate-900 rounded px-0.5",
  blue: "bg-sky-200/90 text-slate-900 rounded px-0.5",
};

function isIgnoredQuestionNode(node: Node, boundary: HTMLElement): boolean {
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

function resolveQuestionSelectionOffsets(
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
      !isIgnoredQuestionNode(range.startContainer, bodyEl)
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
        // Fallback below
      }
    }
  }

  const fallbackIdx = fullText.indexOf(quote);
  if (fallbackIdx === -1) return null;
  return { start: fallbackIdx, end: fallbackIdx + quote.length };
}

function extractQuestionSentence(fullText: string, start: number, end: number): string {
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

function partitionMcqMultipleClusters(
  items: ReadingQuestionItemDto[]
): ReadingQuestionItemDto[][] {
  const clusters: ReadingQuestionItemDto[][] = [];
  const visited = new Set<number>();
  const byNum = new Map<number, ReadingQuestionItemDto>();
  items.forEach((it) => byNum.set(it.questionNumber, it));

  for (const item of items) {
    if (visited.has(item.questionNumber)) continue;
    if (item.linkedQuestionNumbers && item.linkedQuestionNumbers.length > 1) {
      const cluster: ReadingQuestionItemDto[] = [];
      for (const num of item.linkedQuestionNumbers) {
        const target = byNum.get(num);
        if (target && !visited.has(num)) {
          cluster.push(target);
          visited.add(num);
        }
      }
      if (cluster.length > 0) {
        clusters.push(cluster);
        continue;
      }
    }
    visited.add(item.questionNumber);
    clusters.push([item]);
  }
  return clusters;
}

export function QuestionPane({
  testId,
  passage,
  groups,
  highlights = [],
  userAnswers,
  reviewFlags,
  activeQuestion,
  isSubmitted,
  isAuthenticated,
  allowDictionary,
  fontSize,
  contrastTheme,
  resultsByQuestion,
  filterWrongOnly,
  onSelectQuestion,
  onChangeAnswer,
  onToggleReviewFlag,
  onLocateEvidence,
  onExplanationUpdated,
  onSelectText,
  onRemoveHighlight,
  onDoubleClickWord,
}: QuestionPaneProps) {
  const [zoomedDiagramUrl, setZoomedDiagramUrl] = useState<string | null>(null);
  const fontCls = getFontSizeClasses(fontSize);
  const themeCls = getContrastThemeClasses(contrastTheme);

  const handleQuestionDoubleClick = (contextText: string) => {
    if (!allowDictionary) return;
    const raw = window.getSelection()?.toString().trim() ?? "";
    const cleaned = raw.replace(/^[^a-zA-Z-]+|[^a-zA-Z-]+$/g, "");
    if (!cleaned || cleaned.length < 2) return;
    onDoubleClickWord({
      selectionText: cleaned,
      contextSentence: contextText,
      passageTitle: passage.title,
    });
  };

  const handleQuestionMouseUp = (
    targetId: string,
    fullText: string,
    e: React.MouseEvent<HTMLElement>
  ) => {
    if (!onSelectText) return;
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed) return;
    const quote = sel.toString().trim();
    if (!quote || quote.length < 2 || quote.length > 500) return;

    const bodyEl = e.currentTarget.querySelector<HTMLElement>('[data-question-body="true"]');
    const resolved = resolveQuestionSelectionOffsets(
      bodyEl ?? e.currentTarget,
      sel,
      fullText,
      quote
    );
    if (!resolved) return;

    const range =
      typeof sel.rangeCount === "number" && sel.rangeCount > 0 && typeof sel.getRangeAt === "function"
        ? sel.getRangeAt(0)
        : null;
    const rect = range?.getBoundingClientRect();

    onSelectText({
      targetType: "QUESTION",
      targetId,
      startOffset: resolved.start,
      endOffset: resolved.end,
      quote,
      contextSentence: extractQuestionSentence(fullText, resolved.start, resolved.end),
      rect: {
        top: rect?.top || e.clientY,
        left: rect ? rect.left + rect.width / 2 : e.clientX,
      },
    });
  };

  const renderHighlightedQuestionText = (text: string, targetId: string) => {
    const matching = highlights.filter(
      (h) =>
        h.targetType === "QUESTION" &&
        h.targetId === targetId &&
        h.startOffset >= 0 &&
        h.endOffset > h.startOffset &&
        h.endOffset <= text.length
    );

    if (matching.length === 0) {
      return text;
    }

    const points = new Set<number>([0, text.length]);
    matching.forEach((a) => {
      points.add(a.startOffset);
      points.add(a.endOffset);
    });
    const sorted = Array.from(points).sort((a, b) => a - b);

    return sorted.slice(0, -1).map((s, idx) => {
      const e = sorted[idx + 1];
      if (e <= s) return null;
      const ann = matching.find((a) => a.startOffset <= s && a.endOffset >= e);
      const slice = text.slice(s, e);
      if (!ann) {
        return <React.Fragment key={idx}>{slice}</React.Fragment>;
      }
      return (
        <mark
          key={idx}
          title={ann.noteText ? `Ghi chú: ${ann.noteText}` : "Click để xóa highlight"}
          className={`${HIGHLIGHT_CLASSES[ann.color] ?? HIGHLIGHT_CLASSES.yellow} inline cursor-pointer`}
          onClick={(ev) => {
            ev.stopPropagation();
            const curSel = window.getSelection();
            if (curSel && !curSel.isCollapsed && curSel.toString().trim().length > 0) {
              return;
            }
            onRemoveHighlight?.(ann.id);
          }}
        >
          {slice}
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
    });
  };

  const renderInlineSlot = (qNum: number, group: ReadingQuestionGroupDto) => {
    const val = userAnswers[String(qNum)] ?? "";
    const isWordBank = group.questionType === "SUMMARY_COMPLETION_WORD_BANK";
    const result = resultsByQuestion.get(qNum);

    const statusBorder =
      isSubmitted && result
        ? result.correct
          ? `border-emerald-500 bg-emerald-500/15 ${themeCls.text}`
          : `border-rose-500 bg-rose-500/15 ${themeCls.text}`
        : themeCls.input;

    if (isWordBank && group.sharedOptions.length > 0) {
      return (
        <span
          key={`slot-${qNum}`}
          id={`reading-question-${qNum}`}
          data-ignore-offset="true"
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => {
            e.preventDefault();
            if (isSubmitted) return;
            const dropped = e.dataTransfer.getData("text/plain");
            if (dropped) {
              onChangeAnswer(qNum, dropped);
            }
          }}
          className="inline-flex items-center gap-1 mx-1 align-baseline"
        >
          <span className="inline-flex items-center justify-center w-5 h-5 rounded-full bg-brand-600 text-white text-[10px] font-extrabold">
            {qNum}
          </span>
          <select
            aria-label={`Question ${qNum}`}
            disabled={isSubmitted}
            value={val}
            onFocus={() => onSelectQuestion(qNum)}
            onChange={(e) => onChangeAnswer(qNum, e.target.value)}
            className={`px-2 py-0.5 rounded-lg border text-xs font-bold min-w-[110px] ${statusBorder}`}
          >
            <option value="">-- Chọn --</option>
            {group.sharedOptions.map((opt) => (
              <option key={opt.key} value={opt.key}>
                {opt.key}. {opt.text}
              </option>
            ))}
          </select>
        </span>
      );
    }

    return (
      <span
        key={`slot-${qNum}`}
        id={`reading-question-${qNum}`}
        data-ignore-offset="true"
        className="inline-flex items-center gap-1 mx-1 align-baseline"
      >
        <span className="inline-flex items-center justify-center w-5 h-5 rounded-full bg-brand-600 text-white text-[10px] font-extrabold">
          {qNum}
        </span>
        <input
          type="text"
          aria-label={`Question ${qNum}`}
          disabled={isSubmitted}
          value={val}
          onFocus={() => onSelectQuestion(qNum)}
          onChange={(e) => onChangeAnswer(qNum, e.target.value)}
          placeholder={`(${qNum})`}
          className={`w-36 sm:w-44 px-2.5 py-0.5 rounded-lg border text-xs font-bold focus:outline-none ${statusBorder}`}
        />
      </span>
    );
  };

  const renderTextWithInlineSlots = (
    text: string,
    group: ReadingQuestionGroupDto,
    chunkKeyPrefix: string
  ) => {
    const parts = text.split(BLANK_TOKEN_REGEX);
    return parts.map((part, idx) => {
      const m = part.match(/^\{\{(\d+)\}\}$/);
      if (m) {
        return renderInlineSlot(Number(m[1]), group);
      }
      if (!part) return null;
      const chunkTargetId = `${group.groupId}:${chunkKeyPrefix}:${idx}`;
      return (
        <span
          key={idx}
          data-question-body="true"
          onMouseUp={(e) => handleQuestionMouseUp(chunkTargetId, part, e)}
          onDoubleClick={(e) => {
            e.stopPropagation();
            handleQuestionDoubleClick(part);
          }}
        >
          {renderHighlightedQuestionText(part, chunkTargetId)}
        </span>
      );
    });
  };

  const renderSharedOptionsBox = (group: ReadingQuestionGroupDto) => {
    if (!group.sharedOptions || group.sharedOptions.length === 0) return null;
    const isDraggable =
      !isSubmitted &&
      (group.questionType === "MATCHING_HEADINGS" ||
        group.questionType === "SUMMARY_COMPLETION_WORD_BANK" ||
        group.questionType === "MATCHING_INFORMATION" ||
        group.questionType === "MATCHING_FEATURES" ||
        group.questionType === "MATCHING_SENTENCE_ENDINGS");

    return (
      <div className={`p-3.5 rounded-2xl border ${themeCls.border} ${themeCls.mutedSurface} space-y-2`}>
        <p className="text-[11px] font-extrabold uppercase tracking-wider opacity-75">
          {isDraggable ? "Danh sách lựa chọn (kéo thả hoặc chọn ở dropdown bên dưới)" : "Danh sách lựa chọn"}
        </p>
        <div className="flex flex-wrap gap-2">
          {group.sharedOptions.map((opt) => (
            <div
              key={opt.key}
              draggable={isDraggable}
              onDragStart={(e) => {
                e.dataTransfer.setData("text/plain", opt.key);
              }}
              className={`px-3 py-1.5 rounded-xl border text-xs font-medium flex items-center gap-1.5 ${
                isDraggable ? "cursor-grab active:cursor-grabbing hover:border-brand-500" : ""
              } ${themeCls.surface} ${themeCls.border}`}
            >
              <span className="font-extrabold text-brand-700 dark:text-emerald-300">
                {opt.key}
              </span>
              <span>{opt.text}</span>
            </div>
          ))}
        </div>
      </div>
    );
  };

  const renderReviewBadgeButton = (qNum: number) => {
    const flagged = reviewFlags.includes(qNum);
    return (
      <button
        type="button"
        onClick={() => onToggleReviewFlag(qNum)}
        title="Đánh dấu xem lại (Review)"
        className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-lg text-[10px] font-bold border transition-colors ${
          flagged
            ? "bg-amber-100 border-amber-400 text-amber-900"
            : `${themeCls.border} opacity-65 hover:opacity-100`
        }`}
      >
        <Flag className="w-3 h-3" />
        Review
      </button>
    );
  };

  return (
    <div className={`p-5 sm:p-7 space-y-7 min-h-full ${themeCls.surface} ${themeCls.text}`}>
      {groups.map((group) => {
        const visibleQuestions =
          filterWrongOnly && isSubmitted
            ? group.questions.filter((q) => {
                const r = resultsByQuestion.get(q.questionNumber);
                return r && !r.correct;
              })
            : group.questions;

        if (filterWrongOnly && isSubmitted && visibleQuestions.length === 0) {
          return null;
        }

        const visibleSet = new Set(visibleQuestions.map((q) => q.questionNumber));
        const isMcqMultiple = group.questionType === "MULTIPLE_CHOICE_MULTIPLE";
        const isInlineTextGroup =
          (group.questionType === "NOTE_COMPLETION" ||
            group.questionType === "SUMMARY_COMPLETION" ||
            group.questionType === "SENTENCE_COMPLETION" ||
            group.questionType === "SUMMARY_COMPLETION_WORD_BANK") &&
          Boolean(group.contentTemplate);
        const isTableGroup =
          group.questionType === "TABLE_COMPLETION" && Boolean(group.tableData);
        const isDiagramGroup = group.questionType === "DIAGRAM_LABEL_COMPLETION";
        const diagramAsset = isDiagramGroup
          ? passage.diagrams.find((d) => d.id === group.diagramAssetId) ??
            passage.diagrams[0]
          : undefined;

        const instructionTargetId = `${group.groupId}:instruction`;

        return (
          <section
            key={group.groupId}
            className={`p-4 sm:p-5 rounded-2xl border ${themeCls.border} space-y-4`}
          >
            {/* Group Header */}
            <div className="space-y-1.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h3 className="text-sm sm:text-base font-extrabold text-brand-700 dark:text-emerald-300">
                  Questions {group.startQuestion}–{group.endQuestion}
                </h3>
                <span className={`px-2.5 py-0.5 rounded-full text-[11px] font-bold ${themeCls.mutedSurface} border ${themeCls.border}`}>
                  {formatQuestionTypeLabel(group.questionType)}
                </span>
              </div>
              <p
                onMouseUp={(e) => handleQuestionMouseUp(instructionTargetId, group.instruction, e)}
                onDoubleClick={() => handleQuestionDoubleClick(group.instruction)}
                className="text-xs sm:text-sm font-semibold leading-relaxed select-text"
              >
                <span data-question-body="true">
                  {renderHighlightedQuestionText(group.instruction, instructionTargetId)}
                </span>
              </p>
              {group.wordLimitInstruction && (
                <p className="inline-block px-2.5 py-1 rounded-lg bg-amber-100/90 text-amber-900 dark:bg-amber-950/60 dark:text-amber-200 text-xs font-extrabold uppercase">
                  {group.wordLimitInstruction}
                </p>
              )}
            </div>

            {renderSharedOptionsBox(group)}

            {/* Diagram Asset */}
            {diagramAsset && (
              <div className={`p-3 rounded-2xl border ${themeCls.border} bg-white text-slate-900 space-y-2`}>
                <div className="flex items-center justify-between gap-2">
                  <p className="text-xs font-bold text-slate-700">
                    {diagramAsset.caption || "Diagram"}
                  </p>
                  <button
                    type="button"
                    onClick={() => setZoomedDiagramUrl(diagramAsset.imageDataUrl)}
                    className="inline-flex items-center gap-1 text-xs font-bold text-brand-700 hover:underline"
                  >
                    <ZoomIn className="w-3.5 h-3.5" /> Phóng to
                  </button>
                </div>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img
                  src={diagramAsset.imageDataUrl}
                  alt={diagramAsset.caption || "IELTS Reading Diagram"}
                  className="w-full max-h-80 object-contain rounded-xl border border-slate-100"
                />
              </div>
            )}

            {/* Inline Template Group (NOTE / SUMMARY / SENTENCE / WORD_BANK) */}
            {isInlineTextGroup && group.contentTemplate && (
              <div
                className={`p-4 rounded-2xl border ${themeCls.border} ${themeCls.mutedSurface} whitespace-pre-line ${fontCls.questionText} leading-[2.2] select-text`}
              >
                {renderTextWithInlineSlots(group.contentTemplate, group, "tpl")}
              </div>
            )}

            {/* Table Completion Group */}
            {isTableGroup && group.tableData && (
              <div className={`overflow-x-auto rounded-2xl border ${themeCls.border}`}>
                <table className="w-full text-left border-collapse text-xs sm:text-sm">
                  {group.tableData.headers && group.tableData.headers.length > 0 && (
                    <thead>
                      <tr className={`${themeCls.mutedSurface} border-b ${themeCls.border}`}>
                        {group.tableData.headers.map((h, i) => (
                          <th key={i} className="p-3 font-extrabold border-r last:border-r-0 border-inherit">
                            {h}
                          </th>
                        ))}
                      </tr>
                    </thead>
                  )}
                  <tbody>
                    {group.tableData.rows.map((row, rIdx) => (
                      <tr key={rIdx} className={`border-b last:border-b-0 ${themeCls.border}`}>
                        {row.map((cell, cIdx) => (
                          <td
                            key={cIdx}
                            className={`p-3 border-r last:border-r-0 ${themeCls.border} align-middle leading-relaxed`}
                          >
                            {renderTextWithInlineSlots(cell, group, `tbl-${rIdx}-${cIdx}`)}
                          </td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            {/* Inline/Table Review Cards */}
            {(isInlineTextGroup || isTableGroup) && isSubmitted && (
              <div className="space-y-2 pt-2">
                {visibleQuestions.map((q) => {
                  const res = resultsByQuestion.get(q.questionNumber);
                  if (!res) return null;
                  return (
                    <QuestionReviewCard
                      key={q.questionNumber}
                      testId={testId}
                      result={res}
                      isAuthenticated={isAuthenticated}
                      onLocateEvidence={onLocateEvidence}
                      onExplanationUpdated={onExplanationUpdated}
                    />
                  );
                })}
              </div>
            )}

            {/* MULTIPLE_CHOICE_MULTIPLE linked cluster(s) rendering */}
            {isMcqMultiple &&
              partitionMcqMultipleClusters(group.questions).map((cluster, clusterIdx) => {
                const clusterVisibleQuestions = isSubmitted && filterWrongOnly
                  ? cluster.filter((q) => visibleSet.has(q.questionNumber))
                  : cluster;

                if (isSubmitted && filterWrongOnly && clusterVisibleQuestions.length === 0) {
                  return null;
                }

                const primaryItem =
                  cluster.find((q) => q.options && q.options.length > 0) ??
                  group.questions.find((q) => q.options && q.options.length > 0) ??
                  cluster[0];
                const linkedNums =
                  primaryItem?.linkedQuestionNumbers &&
                  primaryItem.linkedQuestionNumbers.length > 0
                    ? primaryItem.linkedQuestionNumbers
                    : cluster.map((q) => q.questionNumber);
                const maxSel = primaryItem?.maxSelections ?? linkedNums.length;
                const selectedSet = new Set(
                  linkedNums
                    .map((n) => (userAnswers[String(n)] || "").trim().toUpperCase())
                    .filter(Boolean)
                );

                const toggleMultiLetter = (letter: string) => {
                  if (isSubmitted) return;
                  const next = new Set(selectedSet);
                  if (next.has(letter)) {
                    next.delete(letter);
                  } else {
                    if (next.size >= maxSel) {
                      const first = Array.from(next)[0];
                      if (first) next.delete(first);
                    }
                    next.add(letter);
                  }
                  const sorted = Array.from(next).sort();
                  linkedNums.forEach((qNum, idx) => {
                    onChangeAnswer(qNum, sorted[idx] ?? "");
                  });
                };

                const clusterPromptTargetId = `${group.groupId}:cluster:${clusterIdx}`;
                const clusterPromptText =
                  primaryItem?.prompt && primaryItem.prompt.trim().length > 0
                    ? primaryItem.prompt
                    : "";

                return (
                  <div
                    key={linkedNums.join("-") || clusterIdx}
                    className={`space-y-3 ${clusterIdx > 0 ? `pt-4 border-t ${themeCls.border}` : ""}`}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-xs font-bold opacity-85">
                        Q{linkedNums[0]}–{linkedNums[linkedNums.length - 1]} · Chọn {maxSel} đáp án ({selectedSet.size}/{maxSel} đã chọn)
                      </span>
                      <div className="flex flex-wrap gap-1.5">
                        {linkedNums.map((n) => (
                          <span key={n} id={`reading-question-${n}`}>
                            {!isSubmitted && renderReviewBadgeButton(n)}
                          </span>
                        ))}
                      </div>
                    </div>

                    {clusterPromptText && (
                      <p
                        onMouseUp={(e) =>
                          handleQuestionMouseUp(clusterPromptTargetId, clusterPromptText, e)
                        }
                        onDoubleClick={() => handleQuestionDoubleClick(clusterPromptText)}
                        className={`${fontCls.questionText} font-semibold select-text`}
                      >
                        <span data-question-body="true">
                          {renderHighlightedQuestionText(clusterPromptText, clusterPromptTargetId)}
                        </span>
                      </p>
                    )}

                    <div className="space-y-2">
                      {(primaryItem?.options ?? []).map((opt) => {
                        const checked = selectedSet.has(opt.key.toUpperCase());
                        return (
                          <label
                            key={opt.key}
                            className={`flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                              checked
                                ? themeCls.selectedOption
                                : `${themeCls.border} hover:border-brand-400`
                            }`}
                          >
                            <input
                              type="checkbox"
                              disabled={isSubmitted}
                              checked={checked}
                              onChange={() => toggleMultiLetter(opt.key.toUpperCase())}
                              className="mt-1 accent-emerald-600"
                            />
                            <span className={fontCls.questionText}>
                              <strong className="mr-2">{opt.key}.</strong>
                              {opt.text}
                            </span>
                          </label>
                        );
                      })}
                    </div>

                    {isSubmitted &&
                      clusterVisibleQuestions.map((q) => {
                        const res = resultsByQuestion.get(q.questionNumber);
                        return res ? (
                          <QuestionReviewCard
                            key={q.questionNumber}
                            testId={testId}
                            result={res}
                            isAuthenticated={isAuthenticated}
                            onLocateEvidence={onLocateEvidence}
                            onExplanationUpdated={onExplanationUpdated}
                          />
                        ) : null;
                      })}
                  </div>
                );
              })}

            {/* Standard Per-Question Items (TFNG, YNNG, MCQ Single, Matching, Short Answer, Diagram) */}
            {!isInlineTextGroup && !isTableGroup && !isMcqMultiple && (
              <div className="space-y-4">
                {visibleQuestions.map((q) => {
                  const qNum = q.questionNumber;
                  const val = userAnswers[String(qNum)] ?? "";
                  const isActive = activeQuestion === qNum;
                  const result = resultsByQuestion.get(qNum);
                  const promptTargetId = `${group.groupId}:q:${qNum}`;

                  return (
                    <div
                      key={qNum}
                      id={`reading-question-${qNum}`}
                      onClick={() => onSelectQuestion(qNum)}
                      className={`p-3.5 rounded-2xl border transition-all space-y-2.5 ${
                        isActive
                          ? "border-brand-500 ring-1 ring-brand-500/40"
                          : themeCls.border
                      }`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <p
                          onMouseUp={(e) => handleQuestionMouseUp(promptTargetId, q.prompt, e)}
                          onDoubleClick={() => handleQuestionDoubleClick(q.prompt)}
                          className={`${fontCls.questionText} font-semibold select-text`}
                        >
                          <span
                            data-ignore-offset="true"
                            className="select-none inline-flex items-center justify-center w-6 h-6 mr-2 rounded-full bg-brand-600 text-white text-xs font-extrabold"
                          >
                            {qNum}
                          </span>
                          <span data-question-body="true">
                            {renderHighlightedQuestionText(q.prompt, promptTargetId)}
                          </span>
                        </p>
                        {!isSubmitted && renderReviewBadgeButton(qNum)}
                      </div>

                      {/* TFNG / YNNG */}
                      {(group.questionType === "TRUE_FALSE_NOT_GIVEN" ||
                        group.questionType === "YES_NO_NOT_GIVEN") && (
                        <div className="flex flex-wrap gap-2 pl-8">
                          {(group.questionType === "TRUE_FALSE_NOT_GIVEN"
                            ? ["TRUE", "FALSE", "NOT GIVEN"]
                            : ["YES", "NO", "NOT GIVEN"]
                          ).map((opt) => (
                            <button
                              key={opt}
                              type="button"
                              disabled={isSubmitted}
                              onClick={() => onChangeAnswer(qNum, opt)}
                              className={`px-3.5 py-1.5 rounded-xl text-xs font-extrabold border transition-all ${
                                val.toUpperCase() === opt
                                  ? "bg-brand-600 text-white border-brand-600 shadow-sm"
                                  : `${themeCls.surface} ${themeCls.border} hover:border-brand-400`
                              }`}
                            >
                              {opt}
                            </button>
                          ))}
                        </div>
                      )}

                      {/* MCQ Single */}
                      {group.questionType === "MULTIPLE_CHOICE_SINGLE" && (
                        <div className="space-y-1.5 pl-8">
                          {q.options.map((opt) => (
                            <label
                              key={opt.key}
                              className={`flex items-start gap-2.5 p-2.5 rounded-xl border cursor-pointer text-xs sm:text-sm ${
                                val.toUpperCase() === opt.key.toUpperCase()
                                  ? `${themeCls.selectedOption} font-semibold`
                                  : `${themeCls.border} hover:border-brand-400`
                              }`}
                            >
                              <input
                                type="radio"
                                name={`q-${qNum}`}
                                disabled={isSubmitted}
                                checked={val.toUpperCase() === opt.key.toUpperCase()}
                                onChange={() => onChangeAnswer(qNum, opt.key)}
                                className="mt-1 accent-emerald-600"
                              />
                              <span>
                                <strong className="mr-1.5">{opt.key}.</strong>
                                {opt.text}
                              </span>
                            </label>
                          ))}
                        </div>
                      )}

                      {/* Matching & Word Bank dropdown + dropzone */}
                      {(group.questionType === "MATCHING_HEADINGS" ||
                        group.questionType === "MATCHING_INFORMATION" ||
                        group.questionType === "MATCHING_FEATURES" ||
                        group.questionType === "MATCHING_SENTENCE_ENDINGS" ||
                        group.questionType === "SUMMARY_COMPLETION_WORD_BANK") && (
                        <div
                          onDragOver={(e) => e.preventDefault()}
                          onDrop={(e) => {
                            e.preventDefault();
                            if (isSubmitted) return;
                            const key = e.dataTransfer.getData("text/plain");
                            if (key) onChangeAnswer(qNum, key);
                          }}
                          className="pl-8 flex flex-wrap items-center gap-2"
                        >
                          <select
                            aria-label={`Question ${qNum}`}
                            disabled={isSubmitted}
                            value={val}
                            onChange={(e) => onChangeAnswer(qNum, e.target.value)}
                            className={`px-3 py-2 rounded-xl border text-xs sm:text-sm font-bold min-w-[200px] max-w-full ${themeCls.input}`}
                          >
                            <option value="">-- Chọn hoặc kéo thả đáp án --</option>
                            {group.sharedOptions.map((opt) => (
                              <option key={opt.key} value={opt.key}>
                                {opt.key}. {opt.text}
                              </option>
                            ))}
                          </select>
                        </div>
                      )}

                      {/* Short Answer / Diagram / Fallback Input */}
                      {(group.questionType === "SHORT_ANSWER" ||
                        group.questionType === "DIAGRAM_LABEL_COMPLETION" ||
                        group.questionType === "NOTE_COMPLETION" ||
                        group.questionType === "SUMMARY_COMPLETION" ||
                        group.questionType === "SENTENCE_COMPLETION" ||
                        group.questionType === "TABLE_COMPLETION") && (
                        <div className="pl-8">
                          <input
                            type="text"
                            aria-label={`Question ${qNum}`}
                            disabled={isSubmitted}
                            value={val}
                            onChange={(e) => onChangeAnswer(qNum, e.target.value)}
                            placeholder={`Nhập câu trả lời Q${qNum}...`}
                            className={`w-full max-w-md px-3.5 py-2 rounded-xl border text-xs sm:text-sm font-semibold focus:outline-none ${themeCls.input}`}
                          />
                        </div>
                      )}

                      {isSubmitted && result && (
                        <QuestionReviewCard
                          testId={testId}
                          result={result}
                          isAuthenticated={isAuthenticated}
                          onLocateEvidence={onLocateEvidence}
                          onExplanationUpdated={onExplanationUpdated}
                        />
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </section>
        );
      })}

      {/* Zoomed Diagram Modal */}
      {zoomedDiagramUrl && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/80 flex items-center justify-center p-4"
          onClick={() => setZoomedDiagramUrl(null)}
        >
          <div className="bg-white rounded-3xl p-4 max-w-4xl w-full max-h-[90vh] overflow-auto">
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img
              src={zoomedDiagramUrl}
              alt="Zoomed Reading Diagram"
              className="w-full h-auto object-contain"
            />
          </div>
        </div>
      )}
    </div>
  );
}
