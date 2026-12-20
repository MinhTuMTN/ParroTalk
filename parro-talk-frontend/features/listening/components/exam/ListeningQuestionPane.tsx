"use client";

import React, { useState } from "react";
import { ArrowDown, Flag, HelpCircle, X, ZoomIn } from "lucide-react";
import type {
  ListeningAnnotationDto,
  ListeningAnswerSpecDto,
  ListeningContrastTheme,
  ListeningDiagramAssetDto,
  ListeningFontSize,
  ListeningPartDto,
  ListeningQuestionGroupDto,
  ListeningQuestionItemDto,
  ListeningQuestionResultDto,
} from "../../types/listening";
import {
  formatListeningQuestionTypeLabel,
  getContrastThemeClasses,
  getFontSizeClasses,
} from "../../utils/listeningLabels";
import type { ListeningDictionaryTarget } from "./ListeningDictionaryPopover";
import { ListeningQuestionReviewCard } from "./ListeningQuestionReviewCard";
import type { TextSelectionAnchor } from "@/features/reading/components/exam/SelectionToolbar";

interface ListeningQuestionPaneProps {
  testId: string;
  part: ListeningPartDto;
  groups: ListeningQuestionGroupDto[];
  highlights: ListeningAnnotationDto[];
  userAnswers: Record<string, string>;
  reviewFlags: number[];
  activeQuestion: number;
  isSubmitted: boolean;
  isAuthenticated: boolean;
  allowDictionary: boolean;
  fontSize: ListeningFontSize;
  contrastTheme: ListeningContrastTheme;
  resultsByQuestion: Map<number, ListeningQuestionResultDto>;
  filterWrongOnly: boolean;
  onSelectQuestion: (qNum: number) => void;
  onChangeAnswer: (qNum: number, value: string) => void;
  onToggleReviewFlag: (qNum: number) => void;
  onLocateEvidence: (payload: {
    partNumber: number;
    segmentId?: string | null;
    timestampSec?: number | null;
    quote?: string | null;
  }) => void;
  onExplanationUpdated: (spec: ListeningAnswerSpecDto) => void;
  onSelectText?: (anchor: TextSelectionAnchor) => void;
  onRemoveHighlight?: (id: string) => void;
  onDoubleClickWord: (target: ListeningDictionaryTarget) => void;
}

const BLANK_TOKEN_REGEX = /(\{\{\d+\}\})/g;

const HIGHLIGHT_CLASSES: Record<string, string> = {
  yellow: "bg-yellow-200/90 text-slate-900 rounded px-0.5 cursor-pointer",
  green: "bg-emerald-200/90 text-slate-900 rounded px-0.5 cursor-pointer",
  pink: "bg-pink-200/90 text-slate-900 rounded px-0.5 cursor-pointer",
  blue: "bg-sky-200/90 text-slate-900 rounded px-0.5 cursor-pointer",
};

function partitionMcqMultipleClusters(
  items: ListeningQuestionItemDto[]
): ListeningQuestionItemDto[][] {
  const clusters: ListeningQuestionItemDto[][] = [];
  const visited = new Set<number>();
  const byNum = new Map<number, ListeningQuestionItemDto>();
  items.forEach((it) => byNum.set(it.questionNumber, it));

  for (const item of items) {
    if (visited.has(item.questionNumber)) continue;
    if (item.linkedQuestionNumbers && item.linkedQuestionNumbers.length > 1) {
      const cluster: ListeningQuestionItemDto[] = [];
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

export function ListeningQuestionPane({
  testId,
  part,
  groups,
  highlights,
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
}: ListeningQuestionPaneProps) {
  const [zoomedDiagram, setZoomedDiagram] = useState<ListeningDiagramAssetDto | null>(null);
  const [dragHelpOpenMap, setDragHelpOpenMap] = useState<Record<string, boolean>>({});
  const [selectedChipByGroup, setSelectedChipByGroup] = useState<Record<string, string | null>>({});

  const fontCls = getFontSizeClasses(fontSize);
  const themeCls = getContrastThemeClasses(contrastTheme);

  const renderHighlightedText = (text: string, targetId: string) => {
    const matched = highlights.filter(
      (h) =>
        h.targetId === targetId &&
        h.startOffset >= 0 &&
        h.endOffset > h.startOffset &&
        h.endOffset <= text.length
    );
    if (matched.length === 0) return text;

    const points = new Set<number>([0, text.length]);
    matched.forEach((h) => {
      points.add(h.startOffset);
      points.add(h.endOffset);
    });
    const sorted = Array.from(points).sort((a, b) => a - b);
    return sorted.slice(0, -1).map((s, i) => {
      const e = sorted[i + 1];
      const ann = matched.find((h) => h.startOffset <= s && h.endOffset >= e);
      const slice = text.slice(s, e);
      if (!ann) return <React.Fragment key={i}>{slice}</React.Fragment>;
      const colorCls = HIGHLIGHT_CLASSES[ann.color] ?? HIGHLIGHT_CLASSES.yellow;
      return (
        <React.Fragment key={i}>
          <mark
            className={colorCls}
            title={
              ann.noteText
                ? `Ghi chú: ${ann.noteText} (Click để xóa)`
                : "Click để xóa highlight"
            }
            onClick={(ev) => {
              ev.stopPropagation();
              onRemoveHighlight?.(ann.id);
            }}
          >
            {slice}
          </mark>
          {ann.noteText && s === ann.startOffset && (
            <sup className="ml-0.5 px-1 py-0 rounded bg-amber-500 text-white text-[9px] font-bold">
              N
            </sup>
          )}
        </React.Fragment>
      );
    });
  };

  const handleDoubleClickText = (contextText: string) => {
    if (!allowDictionary) return;
    const raw = window.getSelection()?.toString().trim() ?? "";
    const cleaned = raw.replace(/^[^a-zA-Z-]+|[^a-zA-Z-]+$/g, "");
    if (cleaned.length < 2) return;
    onDoubleClickWord({
      selectionText: cleaned,
      contextSentence: contextText,
      partTitle: part.title,
    });
  };

  const handleMouseUpText = (
    targetId: string,
    fullText: string,
    e: React.MouseEvent<HTMLElement>
  ) => {
    if (!onSelectText) return;
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed) return;
    const quote = sel.toString().trim();
    if (quote.length < 2 || quote.length > 500) return;
    const start = fullText.indexOf(quote);
    if (start === -1) return;
    const range = sel.rangeCount > 0 ? sel.getRangeAt(0) : null;
    const rect = range?.getBoundingClientRect();
    onSelectText({
      targetType: "QUESTION",
      targetId,
      startOffset: start,
      endOffset: start + quote.length,
      quote,
      contextSentence: fullText,
      rect: {
        top: rect?.top || e.clientY,
        left: rect ? rect.left + rect.width / 2 : e.clientX,
      },
    });
  };

  const getUsedOptionKeysInGroup = (group: ListeningQuestionGroupDto): Set<string> => {
    const used = new Set<string>();
    if (group.allowOptionReuse) return used;
    group.questions.forEach((q) => {
      const val = (userAnswers[String(q.questionNumber)] ?? "").trim().toUpperCase();
      if (val) used.add(val);
    });
    return used;
  };

  const findOptionLabel = (group: ListeningQuestionGroupDto, key: string): string => {
    const found = group.sharedOptions.find(
      (o) => o.key.toUpperCase() === key.trim().toUpperCase()
    );
    return found ? `${found.key}. ${found.text}` : key;
  };

  const renderInlineSlot = (qNum: number, group: ListeningQuestionGroupDto) => {
    const val = userAnswers[String(qNum)] ?? "";
    const result = resultsByQuestion.get(qNum);
    const hasWordBank = group.sharedOptions && group.sharedOptions.length > 0;
    const isActive = activeQuestion === qNum;

    const statusBorder =
      isSubmitted && result
        ? result.correct
          ? `border-emerald-500 bg-emerald-500/15 ${themeCls.text}`
          : `border-rose-500 bg-rose-500/15 ${themeCls.text}`
        : isActive
        ? `border-sky-500 ring-2 ring-sky-500/30 ${themeCls.input}`
        : themeCls.input;

    if (hasWordBank) {
      return (
        <span
          key={`slot-${qNum}`}
          id={`listening-question-${qNum}`}
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => {
            e.preventDefault();
            if (isSubmitted) return;
            const dropped = e.dataTransfer.getData("text/plain");
            if (dropped) onChangeAnswer(qNum, dropped);
          }}
          onClick={() => {
            onSelectQuestion(qNum);
            const picked = selectedChipByGroup[group.groupId];
            if (picked && !isSubmitted) {
              onChangeAnswer(qNum, picked);
              setSelectedChipByGroup((prev) => ({ ...prev, [group.groupId]: null }));
            }
          }}
          className="inline-flex items-center gap-1 mx-1 align-middle"
        >
          <span className="inline-flex items-center justify-center min-w-[20px] h-5 px-1 rounded-full bg-slate-900 dark:bg-emerald-600 text-white text-[10px] font-extrabold">
            {qNum}
          </span>
          <span
            className={`inline-flex items-center gap-1 min-w-[120px] px-2 py-0.5 rounded-lg border-2 border-dashed text-xs font-bold ${statusBorder}`}
          >
            <select
              aria-label={`Question ${qNum}`}
              disabled={isSubmitted}
              value={val}
              onFocus={() => onSelectQuestion(qNum)}
              onChange={(e) => onChangeAnswer(qNum, e.target.value)}
              className="bg-transparent outline-none max-w-[160px]"
            >
              <option value="">{qNum} — chọn / thả</option>
              {group.sharedOptions.map((opt) => (
                <option key={opt.key} value={opt.key}>
                  {opt.key}. {opt.text}
                </option>
              ))}
            </select>
            {val && !isSubmitted && (
              <button
                type="button"
                aria-label={`Xóa đáp án câu ${qNum}`}
                onClick={(ev) => {
                  ev.stopPropagation();
                  onChangeAnswer(qNum, "");
                }}
                className="text-slate-400 hover:text-rose-500"
              >
                <X className="w-3 h-3" />
              </button>
            )}
          </span>
        </span>
      );
    }

    return (
      <span
        key={`slot-${qNum}`}
        id={`listening-question-${qNum}`}
        className="inline-flex items-center gap-1 mx-1 align-baseline"
      >
        <input
          type="text"
          aria-label={`Question ${qNum}`}
          disabled={isSubmitted}
          value={val}
          onFocus={() => onSelectQuestion(qNum)}
          onChange={(e) => onChangeAnswer(qNum, e.target.value)}
          placeholder={String(qNum)}
          className={`w-36 sm:w-44 px-2.5 py-0.5 rounded-lg border text-xs font-bold text-center placeholder:font-extrabold focus:outline-none ${statusBorder}`}
        />
      </span>
    );
  };

  const renderTextWithInlineSlots = (
    text: string,
    group: ListeningQuestionGroupDto,
    targetPrefix = `${group.groupId}:tpl`
  ) => {
    const parts = text.split(BLANK_TOKEN_REGEX);
    return parts.map((segment, idx) => {
      const m = segment.match(/^\{\{(\d+)\}\}$/);
      if (m) return renderInlineSlot(Number(m[1]), group);
      if (!segment) return null;
      const segTargetId = `${targetPrefix}:${idx}`;
      return (
        <span
          key={idx}
          onMouseUp={(e) => handleMouseUpText(segTargetId, segment, e)}
          onDoubleClick={(e) => {
            e.stopPropagation();
            handleDoubleClickText(segment);
          }}
        >
          {renderHighlightedText(segment, segTargetId)}
        </span>
      );
    });
  };

  const renderChipPool = (group: ListeningQuestionGroupDto) => {
    if (!group.sharedOptions || group.sharedOptions.length === 0) return null;
    const usedKeys = getUsedOptionKeysInGroup(group);
    const activeChip = selectedChipByGroup[group.groupId] ?? null;
    const helpOpen = Boolean(dragHelpOpenMap[group.groupId]);

    return (
      <div className={`p-3.5 rounded-2xl border ${themeCls.border} ${themeCls.mutedSurface} space-y-2.5`}>
        <div className="flex items-center justify-between gap-2">
          <p className="text-[11px] font-extrabold uppercase tracking-wider opacity-75">
            Options Pool (kéo thả vào ô trống hoặc click chọn)
          </p>
          <button
            type="button"
            onClick={() =>
              setDragHelpOpenMap((prev) => ({
                ...prev,
                [group.groupId]: !prev[group.groupId],
              }))
            }
            className="inline-flex items-center gap-1 text-[11px] font-bold text-sky-600 dark:text-sky-400 hover:underline"
          >
            <HelpCircle className="w-3.5 h-3.5" /> Help
          </button>
        </div>

        {helpOpen && (
          <p className="text-[11px] p-2.5 rounded-xl bg-sky-50 dark:bg-sky-950/50 border border-sky-200 dark:border-sky-800 text-sky-900 dark:text-sky-200 leading-relaxed">
            Use TAB to navigate between draggable elements, or click an option chip then click an empty gap to place it. Your answers are saved continuously.
          </p>
        )}

        <div className="flex flex-wrap gap-2">
          {group.sharedOptions.map((opt) => {
            const isUsed = !group.allowOptionReuse && usedKeys.has(opt.key.toUpperCase());
            if (isUsed) return null;
            const isPicked = activeChip === opt.key;
            return (
              <div
                key={opt.key}
                role="button"
                tabIndex={0}
                draggable={!isSubmitted}
                onDragStart={(e) => {
                  e.dataTransfer.setData("text/plain", opt.key);
                }}
                onClick={() => {
                  if (isSubmitted) return;
                  setSelectedChipByGroup((prev) => ({
                    ...prev,
                    [group.groupId]: isPicked ? null : opt.key,
                  }));
                }}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") {
                    e.preventDefault();
                    setSelectedChipByGroup((prev) => ({
                      ...prev,
                      [group.groupId]: isPicked ? null : opt.key,
                    }));
                  }
                }}
                className={`px-3 py-1.5 rounded-xl border text-xs font-semibold flex items-center gap-1.5 select-none transition-all ${
                  isSubmitted ? "opacity-60" : "cursor-grab active:cursor-grabbing"
                } ${
                  isPicked
                    ? "border-sky-500 bg-sky-100 text-sky-950 ring-2 ring-sky-400"
                    : `${themeCls.surface} ${themeCls.border} hover:border-sky-400`
                }`}
              >
                <span className="font-extrabold text-brand-700 dark:text-emerald-300">
                  {opt.key}
                </span>
                <span>{opt.text}</span>
              </div>
            );
          })}
          {group.sharedOptions.every(
            (opt) => !group.allowOptionReuse && usedKeys.has(opt.key.toUpperCase())
          ) && (
            <span className="text-xs italic opacity-60">Tất cả lựa chọn đã được điền.</span>
          )}
        </div>
      </div>
    );
  };

  const renderDropzoneBox = (
    qNum: number,
    group: ListeningQuestionGroupDto,
    compact = false
  ) => {
    const val = (userAnswers[String(qNum)] ?? "").trim();
    const isActive = activeQuestion === qNum;
    const result = resultsByQuestion.get(qNum);
    const hasOptions = group.sharedOptions && group.sharedOptions.length > 0;

    const borderClass =
      isSubmitted && result
        ? result.correct
          ? "border-emerald-500 bg-emerald-100/95 text-emerald-950"
          : "border-rose-500 bg-rose-100/95 text-rose-950"
        : val
        ? "border-sky-500 bg-white dark:bg-slate-900 text-slate-900 dark:text-white border-solid shadow-sm"
        : isActive
        ? "border-sky-500 bg-sky-50/90 text-sky-900 border-dashed"
        : "border-slate-400 bg-white/95 text-slate-700 border-dashed";

    if (!hasOptions) {
      return (
        <input
          type="text"
          aria-label={`Question ${qNum}`}
          disabled={isSubmitted}
          value={val}
          onFocus={() => onSelectQuestion(qNum)}
          onChange={(e) => onChangeAnswer(qNum, e.target.value)}
          placeholder={String(qNum)}
          className={`w-full px-2 py-1 rounded-lg border-2 text-xs font-bold text-center ${borderClass}`}
        />
      );
    }

    return (
      <div
        id={`listening-question-${qNum}`}
        data-testid={`dropzone-${qNum}`}
        onDragOver={(e) => e.preventDefault()}
        onDrop={(e) => {
          e.preventDefault();
          if (isSubmitted) return;
          const dropped = e.dataTransfer.getData("text/plain");
          if (dropped) onChangeAnswer(qNum, dropped);
        }}
        onClick={() => {
          onSelectQuestion(qNum);
          const picked = selectedChipByGroup[group.groupId];
          if (picked && !isSubmitted) {
            onChangeAnswer(qNum, picked);
            setSelectedChipByGroup((prev) => ({ ...prev, [group.groupId]: null }));
          }
        }}
        className={`rounded-xl border-2 px-2 py-1 flex items-center justify-between gap-1 text-xs font-bold transition-all cursor-pointer ${
          compact ? "min-h-[30px]" : "min-w-[180px] min-h-[38px]"
        } ${borderClass}`}
      >
        <span className="truncate">
          {val ? findOptionLabel(group, val) : String(qNum)}
        </span>
        {val && !isSubmitted && (
          <button
            type="button"
            aria-label={`Xóa đáp án câu ${qNum}`}
            onClick={(ev) => {
              ev.stopPropagation();
              onChangeAnswer(qNum, "");
            }}
            className="p-0.5 text-slate-400 hover:text-rose-500 shrink-0"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        )}
      </div>
    );
  };

  const renderReviewBadgeButton = (qNum: number) => {
    const flagged = reviewFlags.includes(qNum);
    return (
      <button
        type="button"
        onClick={() => onToggleReviewFlag(qNum)}
        title="Đánh dấu Review"
        className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-lg text-[10px] font-bold border transition-colors ${
          flagged
            ? "bg-amber-100 border-amber-400 text-amber-900"
            : `${themeCls.border} opacity-65 hover:opacity-100`
        }`}
      >
        <Flag className="w-3 h-3" /> Review
      </button>
    );
  };

  return (
    <div className={`p-5 sm:p-7 space-y-6 min-h-full ${themeCls.surface} ${themeCls.text}`}>
      {/* Inspera-style Part Banner */}
      <div className={`p-4 rounded-2xl border ${themeCls.border} ${themeCls.mutedSurface}`}>
        <p className="text-xs font-extrabold uppercase tracking-wider text-brand-700 dark:text-emerald-300">
          Part {part.partNumber}
        </p>
        <h2 className="text-lg font-extrabold mt-0.5">{part.title}</h2>
        {part.subtitle && <p className="text-xs opacity-75 mt-0.5">{part.subtitle}</p>}
      </div>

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

        const isInlineTextGroup =
          (group.questionType === "FORM_COMPLETION" ||
            group.questionType === "NOTE_COMPLETION" ||
            group.questionType === "SUMMARY_COMPLETION" ||
            group.questionType === "SENTENCE_COMPLETION") &&
          Boolean(group.contentTemplate);
        const isTableGroup =
          group.questionType === "TABLE_COMPLETION" && Boolean(group.tableData);
        const isMcqMultiple = group.questionType === "MULTIPLE_CHOICE_MULTIPLE";
        const isMatching = group.questionType === "MATCHING";
        const isMapDiagram = group.questionType === "MAP_PLAN_DIAGRAM_LABELLING";
        const isFlowChart = group.questionType === "FLOW_CHART_COMPLETION";

        const diagramAsset =
          isMapDiagram || isFlowChart
            ? part.diagrams.find((d) => d.id === group.diagramAssetId) ?? part.diagrams[0]
            : undefined;
        const hasOverlayHotspots = Boolean(
          diagramAsset && diagramAsset.hotspots && diagramAsset.hotspots.length > 0
        );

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
                <span
                  className={`px-2.5 py-0.5 rounded-full text-[11px] font-bold ${themeCls.mutedSurface} border ${themeCls.border}`}
                >
                  {formatListeningQuestionTypeLabel(group.questionType)}
                </span>
              </div>
              <p
                onMouseUp={(e) => handleMouseUpText(`${group.groupId}:ins`, group.instruction, e)}
                onDoubleClick={() => handleDoubleClickText(group.instruction)}
                className="text-xs sm:text-sm font-semibold leading-relaxed select-text"
              >
                {renderHighlightedText(group.instruction, `${group.groupId}:ins`)}
              </p>
              {group.wordLimitInstruction && (
                <p className="inline-block px-2.5 py-1 rounded-lg bg-amber-100/90 text-amber-900 dark:bg-amber-950/60 dark:text-amber-200 text-xs font-extrabold uppercase">
                  {group.wordLimitInstruction}
                </p>
              )}
            </div>

            {/* Inline Template (Form / Note / Summary / Sentence) */}
            {isInlineTextGroup && group.contentTemplate && (
              <div
                className={`p-4 sm:p-5 rounded-2xl border ${themeCls.border} ${themeCls.mutedSurface} whitespace-pre-line ${fontCls.questionText} leading-[2.3] select-text`}
              >
                {renderTextWithInlineSlots(group.contentTemplate, group)}
              </div>
            )}

            {/* Table Completion */}
            {isTableGroup && group.tableData && (
              <div className={`overflow-x-auto rounded-2xl border ${themeCls.border}`}>
                <table className="w-full text-left border-collapse text-xs sm:text-sm">
                  {group.tableData.headers.length > 0 && (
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
                            {renderTextWithInlineSlots(cell, group, `${group.groupId}:tbl:${rIdx}:${cIdx}`)}
                          </td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            {/* Matching (Inspera 2-column drag-and-drop list + chip pool) */}
            {isMatching && (
              <div className="space-y-4">
                {renderChipPool(group)}
                <div className="space-y-2.5">
                  {visibleQuestions.map((q) => {
                    const qNum = q.questionNumber;
                    const res = resultsByQuestion.get(qNum);
                    return (
                      <div key={qNum} className="space-y-1.5">
                        <div className="flex flex-wrap items-center justify-between gap-3 p-3 rounded-2xl border border-inherit">
                          <div className="flex items-center gap-2.5 min-w-0 flex-1">
                            <span className="inline-flex items-center justify-center w-6 h-6 rounded-full bg-slate-900 dark:bg-emerald-600 text-white text-xs font-extrabold shrink-0">
                              {qNum}
                            </span>
                            <span
                              onMouseUp={(e) =>
                                handleMouseUpText(`${group.groupId}:q:${qNum}`, q.prompt, e)
                              }
                              onDoubleClick={() => handleDoubleClickText(q.prompt)}
                              className={`${fontCls.questionText} font-semibold select-text`}
                            >
                              {renderHighlightedText(q.prompt, `${group.groupId}:q:${qNum}`)}
                            </span>
                          </div>
                          <div className="flex items-center gap-2">
                            {renderDropzoneBox(qNum, group)}
                            {!isSubmitted && renderReviewBadgeButton(qNum)}
                          </div>
                        </div>
                        {isSubmitted && res && (
                          <ListeningQuestionReviewCard
                            testId={testId}
                            partNumber={part.partNumber}
                            result={res}
                            isAuthenticated={isAuthenticated}
                            onLocateEvidence={onLocateEvidence}
                            onExplanationUpdated={onExplanationUpdated}
                          />
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            {/* Map / Plan / Diagram Labelling (Hybrid: Overlay Hotspots OR Side Fallback) */}
            {isMapDiagram && (
              <div className="space-y-4">
                {renderChipPool(group)}
                {diagramAsset && (
                  <div className="p-3 rounded-2xl border border-slate-200 bg-white text-slate-900 space-y-2">
                    <div className="flex items-center justify-between gap-2">
                      <p className="text-xs font-bold text-slate-700">
                        {diagramAsset.caption || "Map / Plan"}
                      </p>
                      <button
                        type="button"
                        onClick={() => setZoomedDiagram(diagramAsset)}
                        className="inline-flex items-center gap-1 text-xs font-bold text-brand-700 hover:underline"
                      >
                        <ZoomIn className="w-3.5 h-3.5" /> Phóng to
                      </button>
                    </div>
                    <div className="relative inline-block w-full max-w-3xl mx-auto">
                      {/* eslint-disable-next-line @next/next/no-img-element */}
                      <img
                        src={diagramAsset.imageDataUrl}
                        alt={diagramAsset.caption || "IELTS Listening Map"}
                        className="w-full h-auto rounded-xl border border-slate-100 block"
                      />
                      {hasOverlayHotspots &&
                        diagramAsset.hotspots.map((hs) => (
                          <div
                            key={hs.questionNumber}
                            style={{
                              left: `${hs.xPercent}%`,
                              top: `${hs.yPercent}%`,
                              width: `${hs.widthPercent ?? 18}%`,
                            }}
                            className="absolute -translate-x-1/2 -translate-y-1/2 z-10"
                          >
                            {renderDropzoneBox(hs.questionNumber, group, true)}
                          </div>
                        ))}
                    </div>
                  </div>
                )}

                {/* Accessible side list (always rendered when no hotspots OR for review/select fallback) */}
                {(!hasOverlayHotspots || isSubmitted) && (
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    {visibleQuestions.map((q) => {
                      const val = userAnswers[String(q.questionNumber)] ?? "";
                      const res = resultsByQuestion.get(q.questionNumber);
                      return (
                        <div key={q.questionNumber} className="space-y-1.5">
                          <div
                            id={!hasOverlayHotspots ? `listening-question-${q.questionNumber}` : undefined}
                            className={`p-2.5 rounded-xl border ${themeCls.border} flex items-center justify-between gap-2`}
                          >
                            <span className="text-xs font-bold">
                              Q{q.questionNumber}. {q.prompt}
                            </span>
                            {group.sharedOptions.length > 0 ? (
                              <select
                                aria-label={`Question ${q.questionNumber}`}
                                disabled={isSubmitted}
                                value={val}
                                onChange={(e) => onChangeAnswer(q.questionNumber, e.target.value)}
                                className={`px-2 py-1 rounded-lg border text-xs font-bold ${themeCls.input}`}
                              >
                                <option value="">-- Chọn --</option>
                                {group.sharedOptions.map((o) => (
                                  <option key={o.key} value={o.key}>
                                    {o.key}. {o.text}
                                  </option>
                                ))}
                              </select>
                            ) : (
                              <input
                                type="text"
                                aria-label={`Question ${q.questionNumber}`}
                                disabled={isSubmitted}
                                value={val}
                                onChange={(e) => onChangeAnswer(q.questionNumber, e.target.value)}
                                placeholder={`Q${q.questionNumber}`}
                                className={`w-28 px-2 py-1 rounded-lg border text-xs font-bold ${themeCls.input}`}
                              />
                            )}
                          </div>
                          {isSubmitted && res && (
                            <ListeningQuestionReviewCard
                              testId={testId}
                              partNumber={part.partNumber}
                              result={res}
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
              </div>
            )}

            {/* Flow-chart Completion (HTML Step Cards + Arrows OR Image Hotspots) */}
            {isFlowChart && (
              <div className="space-y-4">
                {renderChipPool(group)}
                {group.flowChartSteps && group.flowChartSteps.length > 0 ? (
                  <div className="flex flex-col items-center gap-1 max-w-2xl mx-auto">
                    {group.flowChartSteps.map((step, idx) => (
                      <React.Fragment key={step.id}>
                        <div
                          className={`w-full p-4 rounded-2xl border-2 ${themeCls.border} ${themeCls.mutedSurface} space-y-1`}
                        >
                          {step.title && (
                            <p className="text-xs font-extrabold uppercase tracking-wider text-brand-700 dark:text-emerald-300">
                              {step.title}
                            </p>
                          )}
                          <div className={`${fontCls.questionText} leading-[2.1]`}>
                            {renderTextWithInlineSlots(step.content, group, `${group.groupId}:fc:${step.id}`)}
                          </div>
                        </div>
                        {idx < group.flowChartSteps.length - 1 && (
                          <ArrowDown className="w-5 h-5 text-slate-400 my-0.5" />
                        )}
                      </React.Fragment>
                    ))}
                  </div>
                ) : hasOverlayHotspots && diagramAsset ? (
                  <div className="relative inline-block w-full max-w-3xl mx-auto bg-white p-2 rounded-2xl border">
                    {/* eslint-disable-next-line @next/next/no-img-element */}
                    <img
                      src={diagramAsset.imageDataUrl}
                      alt={diagramAsset.caption || "Flow-chart"}
                      className="w-full h-auto block rounded-xl"
                    />
                    {diagramAsset.hotspots.map((hs) => (
                      <div
                        key={hs.questionNumber}
                        style={{
                          left: `${hs.xPercent}%`,
                          top: `${hs.yPercent}%`,
                          width: `${hs.widthPercent ?? 18}%`,
                        }}
                        className="absolute -translate-x-1/2 -translate-y-1/2 z-10"
                      >
                        {renderDropzoneBox(hs.questionNumber, group, true)}
                      </div>
                    ))}
                  </div>
                ) : group.contentTemplate ? (
                  <div
                    className={`p-4 rounded-2xl border ${themeCls.border} ${themeCls.mutedSurface} whitespace-pre-line ${fontCls.questionText} leading-[2.2]`}
                  >
                    {renderTextWithInlineSlots(group.contentTemplate, group, `${group.groupId}:fctpl`)}
                  </div>
                ) : null}
              </div>
            )}

            {/* MCQ Multiple Cluster */}
            {isMcqMultiple &&
              partitionMcqMultipleClusters(group.questions).map((cluster, cIdx) => {
                const primaryItem =
                  cluster.find((q) => q.options && q.options.length > 0) ?? cluster[0];
                const linkedNums =
                  primaryItem?.linkedQuestionNumbers && primaryItem.linkedQuestionNumbers.length > 0
                    ? primaryItem.linkedQuestionNumbers
                    : cluster.map((q) => q.questionNumber);
                const maxSel = primaryItem?.maxSelections ?? linkedNums.length;
                const selectedSet = new Set(
                  linkedNums
                    .map((n) => (userAnswers[String(n)] || "").trim().toUpperCase())
                    .filter(Boolean)
                );

                const toggleMulti = (letter: string) => {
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
                  linkedNums.forEach((n, idx) => onChangeAnswer(n, sorted[idx] ?? ""));
                };

                return (
                  <div key={linkedNums.join("-") || cIdx} className="space-y-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-xs font-bold opacity-80">
                        Q{linkedNums[0]}–{linkedNums[linkedNums.length - 1]} · Chọn {maxSel} đáp án ({selectedSet.size}/{maxSel})
                      </span>
                      <div className="flex gap-1.5">
                        {linkedNums.map((n) => (
                          <span key={n} id={`listening-question-${n}`}>
                            {!isSubmitted && renderReviewBadgeButton(n)}
                          </span>
                        ))}
                      </div>
                    </div>
                    {primaryItem?.prompt && (
                      <p
                        onMouseUp={(e) =>
                          handleMouseUpText(
                            `${group.groupId}:mcqm:${linkedNums[0]}`,
                            primaryItem.prompt,
                            e
                          )
                        }
                        onDoubleClick={() => handleDoubleClickText(primaryItem.prompt)}
                        className={`${fontCls.questionText} font-semibold select-text`}
                      >
                        {renderHighlightedText(
                          primaryItem.prompt,
                          `${group.groupId}:mcqm:${linkedNums[0]}`
                        )}
                      </p>
                    )}
                    <div className="space-y-2">
                      {(primaryItem?.options ?? []).map((opt) => {
                        const checked = selectedSet.has(opt.key.toUpperCase());
                        return (
                          <label
                            key={opt.key}
                            className={`flex items-start gap-3 p-3 rounded-xl border cursor-pointer ${
                              checked
                                ? themeCls.selectedOption
                                : `${themeCls.border} hover:border-brand-400`
                            }`}
                          >
                            <input
                              type="checkbox"
                              disabled={isSubmitted}
                              checked={checked}
                              onChange={() => toggleMulti(opt.key.toUpperCase())}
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
                      cluster.map((q) => {
                        const r = resultsByQuestion.get(q.questionNumber);
                        return r ? (
                          <ListeningQuestionReviewCard
                            key={q.questionNumber}
                            testId={testId}
                            partNumber={part.partNumber}
                            result={r}
                            isAuthenticated={isAuthenticated}
                            onLocateEvidence={onLocateEvidence}
                            onExplanationUpdated={onExplanationUpdated}
                          />
                        ) : null;
                      })}
                  </div>
                );
              })}

            {/* Standard Per-Question Items (MCQ Single, Short Answer, Fallback Completion) */}
            {!isInlineTextGroup &&
              !isTableGroup &&
              !isMcqMultiple &&
              !isMatching &&
              !isMapDiagram &&
              !isFlowChart && (
                <div className="space-y-3.5">
                  {visibleQuestions.map((q) => {
                    const qNum = q.questionNumber;
                    const val = userAnswers[String(qNum)] ?? "";
                    const isActive = activeQuestion === qNum;
                    const res = resultsByQuestion.get(qNum);
                    return (
                      <div
                        key={qNum}
                        id={`listening-question-${qNum}`}
                        onClick={() => onSelectQuestion(qNum)}
                        className={`p-3.5 rounded-2xl border space-y-2.5 ${
                          isActive
                            ? "border-brand-500 ring-1 ring-brand-500/40"
                            : themeCls.border
                        }`}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <p
                            onDoubleClick={() => handleDoubleClickText(q.prompt)}
                            className={`${fontCls.questionText} font-semibold`}
                          >
                            <span className="inline-flex items-center justify-center w-6 h-6 mr-2 rounded-full bg-slate-900 dark:bg-emerald-600 text-white text-xs font-extrabold">
                              {qNum}
                            </span>
                            <span
                              onMouseUp={(e) =>
                                handleMouseUpText(`${group.groupId}:q:${qNum}`, q.prompt, e)
                              }
                              className="select-text"
                            >
                              {renderHighlightedText(q.prompt, `${group.groupId}:q:${qNum}`)}
                            </span>
                          </p>
                          {!isSubmitted && renderReviewBadgeButton(qNum)}
                        </div>

                        {group.questionType === "MULTIPLE_CHOICE_SINGLE" ? (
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
                                  name={`lq-${qNum}`}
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
                        ) : (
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

                        {isSubmitted && res && (
                          <ListeningQuestionReviewCard
                            testId={testId}
                            partNumber={part.partNumber}
                            result={res}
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

            {/* Review cards for Inline / Table / Flow-chart groups after submit */}
            {(isInlineTextGroup || isTableGroup || isFlowChart) && isSubmitted && (
              <div className="space-y-2 pt-2">
                {visibleQuestions.map((q) => {
                  const res = resultsByQuestion.get(q.questionNumber);
                  if (!res) return null;
                  return (
                    <ListeningQuestionReviewCard
                      key={q.questionNumber}
                      testId={testId}
                      partNumber={part.partNumber}
                      result={res}
                      isAuthenticated={isAuthenticated}
                      onLocateEvidence={onLocateEvidence}
                      onExplanationUpdated={onExplanationUpdated}
                    />
                  );
                })}
              </div>
            )}
          </section>
        );
      })}

      {/* Zoomed Map / Diagram Modal */}
      {zoomedDiagram && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/80 flex items-center justify-center p-4"
          onClick={() => setZoomedDiagram(null)}
        >
          <div className="bg-white rounded-3xl p-4 max-w-4xl w-full max-h-[90vh] overflow-auto">
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img
              src={zoomedDiagram.imageDataUrl}
              alt={zoomedDiagram.caption || "Zoomed Map"}
              className="w-full h-auto object-contain"
            />
          </div>
        </div>
      )}
    </div>
  );
}
