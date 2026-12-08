"use client";

import React, { useState } from "react";
import {
  CheckCircle2,
  ClipboardPaste,
  Edit3,
  FileText,
  Layers,
  Loader2,
  Lock,
  Play,
  RotateCcw,
  Sparkles,
} from "lucide-react";
import { readingService } from "../../services/readingService";
import type { ReadingStructureVerificationDto } from "../../types/reading";
import {
  formatAnswerSourceLabel,
  formatQuestionTypeLabel,
  formatTestTypeLabel,
} from "../../utils/questionLabels";
import { StartReadingModal, type StartReadingTarget } from "../hub/StartReadingModal";
import { ReadingTestEditorModal } from "./ReadingTestEditorModal";

interface ReadingStructureConfirmCardProps {
  verification: ReadingStructureVerificationDto;
  onUpdated: (next: ReadingStructureVerificationDto) => void;
  onResetUpload: () => void;
}

export function ReadingStructureConfirmCard({
  verification,
  onUpdated,
  onResetUpload,
}: ReadingStructureConfirmCardProps) {
  const [showPasteBox, setShowPasteBox] = useState(false);
  const [rawAnswerText, setRawAnswerText] = useState("");
  const [parsingAnswers, setParsingAnswers] = useState(false);
  const [generatingAi, setGeneratingAi] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const [startTarget, setStartTarget] = useState<StartReadingTarget | null>(null);
  const [editingTestId, setEditingTestId] = useState<string | null>(null);

  const answerBadge = formatAnswerSourceLabel(verification.answerSource);

  const handleParseAnswers = async () => {
    if (!rawAnswerText.trim()) return;
    setParsingAnswers(true);
    setActionError(null);
    setActionSuccess(null);
    try {
      const updated = await readingService.parseAnswers(verification.testId, rawAnswerText);
      onUpdated(updated);
      setShowPasteBox(false);
      setRawAnswerText("");
      setActionSuccess(
        `Đã nạp thành công đáp án cho ${updated.answeredCount}/${updated.totalQuestions} câu (đang được ẩn để bạn tự làm bài).`
      );
    } catch (err: unknown) {
      setActionError(
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
          "Không nhận diện được đáp án từ đoạn văn bản vừa dán."
      );
    } finally {
      setParsingAnswers(false);
    }
  };

  const handleAiSolve = async () => {
    setGeneratingAi(true);
    setActionError(null);
    setActionSuccess(null);
    try {
      const updated = await readingService.generateAnswersWithAi(verification.testId);
      onUpdated(updated);
      setActionSuccess(
        `AI đã giải xong ${updated.answeredCount}/${updated.totalQuestions} câu kèm trích dẫn chứng (gắn nhãn "AI gợi ý" và đang ẩn để bạn làm bài).`
      );
    } catch (err: unknown) {
      setActionError(
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
          "AI chưa thể giải đáp án lúc này. Vui lòng thử lại hoặc tự dán Answer Key."
      );
    } finally {
      setGeneratingAi(false);
    }
  };

  const openStartModal = () => {
    setStartTarget({
      testId: verification.testId,
      title: verification.title,
      testType: verification.testType,
      passageCount: verification.passageCount,
      totalQuestions: verification.totalQuestions,
      recommendedTimeMinutes: verification.recommendedTimeMinutes,
      answerSource: verification.answerSource,
    });
  };

  return (
    <div className="space-y-6">
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-sm p-6 sm:p-8 space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-5">
          <div>
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 text-xs font-bold mb-2">
              <CheckCircle2 className="w-3.5 h-3.5" />
              Đã tách xong cấu trúc bài đọc &amp; câu hỏi
            </div>
            <h2 className="text-2xl font-extrabold text-ink-900 dark:text-slate-100">
              {verification.title}
            </h2>
            <p className="text-sm text-ink-500 dark:text-slate-400 mt-1">
              {formatTestTypeLabel(verification.testType)} · {verification.passageCount} Passage ·{" "}
              {verification.totalQuestions} câu hỏi · Gợi ý {verification.recommendedTimeMinutes} phút
            </p>
          </div>

          <button
            type="button"
            onClick={onResetUpload}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 text-ink-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 self-start"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            Tải đề khác
          </button>
        </div>

        {/* Passage & Question Summaries */}
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
          <div className="p-4 rounded-2xl bg-ink-50 dark:bg-slate-800/50 border border-ink-100 dark:border-slate-700 space-y-3">
            <div className="flex items-center gap-2 text-sm font-bold text-ink-900 dark:text-slate-100">
              <FileText className="w-4 h-4 text-brand-600" />
              Bài đọc nhận diện ({verification.passageCount})
            </div>
            <div className="space-y-2.5">
              {verification.passageSummaries.map((p) => (
                <div
                  key={p.passageNumber}
                  className="p-3 rounded-xl bg-white dark:bg-slate-900 border border-slate-200/80 dark:border-slate-700 flex items-center justify-between gap-3"
                >
                  <div>
                    <p className="text-xs font-bold text-brand-700 dark:text-emerald-300">
                      Passage {p.passageNumber}
                    </p>
                    <p className="text-sm font-semibold text-ink-900 dark:text-slate-100">
                      {p.title}
                    </p>
                  </div>
                  <div className="text-right shrink-0 text-xs text-ink-500 dark:text-slate-400">
                    <div>{p.paragraphCount} đoạn</div>
                    <div>~{p.wordCount} từ</div>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="p-4 rounded-2xl bg-ink-50 dark:bg-slate-800/50 border border-ink-100 dark:border-slate-700 space-y-3">
            <div className="flex items-center gap-2 text-sm font-bold text-ink-900 dark:text-slate-100">
              <Layers className="w-4 h-4 text-brand-600" />
              Nhóm câu hỏi &amp; Dạng bài ({verification.totalQuestions} câu)
            </div>
            <div className="space-y-2 max-h-64 overflow-y-auto pr-1">
              {verification.questionGroupSummaries.map((g) => (
                <div
                  key={g.groupId}
                  className="p-3 rounded-xl bg-white dark:bg-slate-900 border border-slate-200/80 dark:border-slate-700"
                >
                  <div className="flex items-center justify-between gap-2 mb-1">
                    <span className="text-xs font-extrabold text-brand-700 dark:text-emerald-300">
                      Q{g.startQuestion}–{g.endQuestion} (Passage {g.passageNumber})
                    </span>
                    <span className="px-2 py-0.5 rounded-full text-[11px] font-bold bg-slate-100 dark:bg-slate-800 text-ink-700 dark:text-slate-300">
                      {formatQuestionTypeLabel(g.questionType)}
                    </span>
                  </div>
                  {g.instructionPreview && (
                    <p className="text-xs text-ink-500 dark:text-slate-400 line-clamp-2">
                      {g.instructionPreview}
                    </p>
                  )}
                </div>
              ))}
            </div>
          </div>
        </div>

        {/* Spoiler-Free Answer Key Status & Actions */}
        <div className="p-5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-slate-50/80 dark:bg-slate-800/40 space-y-4">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div className="space-y-1">
              <div className="flex items-center gap-2">
                <Lock className="w-4 h-4 text-brand-600" />
                <h3 className="text-sm font-bold text-ink-900 dark:text-slate-100">
                  Trạng thái Đáp án (Answer Key)
                </h3>
                <span
                  className={`px-2.5 py-0.5 rounded-full text-xs font-bold ${
                    answerBadge.tone === "emerald"
                      ? "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300"
                      : answerBadge.tone === "amber"
                      ? "bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300"
                      : answerBadge.tone === "sky"
                      ? "bg-sky-100 text-sky-800 dark:bg-sky-950 dark:text-sky-300"
                      : "bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300"
                  }`}
                >
                  {answerBadge.label}
                </span>
              </div>
              <p className="text-xs text-ink-600 dark:text-slate-300">
                {verification.answeredCount > 0
                  ? `Đã sẵn sàng ${verification.answeredCount}/${verification.totalQuestions} đáp án (đang được che kín •••• để tránh lộ đề trước khi làm).`
                  : "File upload chưa có đáp án. Bạn có thể dán Answer Key hoặc để AI tự giải kèm dẫn chứng."}
              </p>
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => setShowPasteBox((v) => !v)}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 hover:border-brand-400"
              >
                <ClipboardPaste className="w-3.5 h-3.5" />
                Dán / Nhập Answer Key
              </button>
              <button
                type="button"
                disabled={generatingAi}
                onClick={handleAiSolve}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold bg-amber-500 hover:bg-amber-600 text-white disabled:opacity-60"
              >
                {generatingAi ? (
                  <>
                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    AI đang giải đề...
                  </>
                ) : (
                  <>
                    <Sparkles className="w-3.5 h-3.5" />
                    Để AI tự giải &amp; tìm dẫn chứng
                  </>
                )}
              </button>
            </div>
          </div>

          {showPasteBox && (
            <div className="pt-2 space-y-2.5">
              <textarea
                rows={5}
                value={rawAnswerText}
                onChange={(e) => setRawAnswerText(e.target.value)}
                placeholder={"Dán danh sách đáp án vào đây, ví dụ:\n1. TRUE\n2. FALSE\n3. (the) industrial revolution\n14-15. B, E"}
                className="w-full p-3 rounded-xl border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-950 text-sm"
              />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowPasteBox(false)}
                  className="px-3 py-1.5 rounded-xl text-xs font-semibold text-ink-600"
                >
                  Đóng
                </button>
                <button
                  type="button"
                  disabled={parsingAnswers || !rawAnswerText.trim()}
                  onClick={handleParseAnswers}
                  className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded-xl text-xs font-bold bg-brand-600 text-white disabled:opacity-60"
                >
                  {parsingAnswers && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
                  Lưu Answer Key
                </button>
              </div>
            </div>
          )}

          {actionSuccess && (
            <p className="text-xs font-semibold text-emerald-700 dark:text-emerald-300">
              {actionSuccess}
            </p>
          )}
          {actionError && (
            <p className="text-xs font-semibold text-rose-600 dark:text-rose-400">
              {actionError}
            </p>
          )}
        </div>

        {/* Footer CTA */}
        <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 pt-2">
          <button
            type="button"
            onClick={() => setEditingTestId(verification.testId)}
            className="inline-flex items-center justify-center gap-2 px-4 py-3 rounded-2xl text-sm font-bold border border-slate-200 dark:border-slate-700 text-ink-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800"
          >
            <Edit3 className="w-4 h-4" />
            Chỉnh sửa chi tiết đề
          </button>

          <button
            type="button"
            onClick={openStartModal}
            className="inline-flex items-center justify-center gap-2 px-7 py-3 rounded-2xl text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white shadow-md"
          >
            <Play className="w-4 h-4" />
            Làm bài ngay
          </button>
        </div>
      </div>

      <StartReadingModal target={startTarget} onClose={() => setStartTarget(null)} />
      <ReadingTestEditorModal
        testId={editingTestId}
        onClose={() => setEditingTestId(null)}
        onSaved={onUpdated}
      />
    </div>
  );
}
