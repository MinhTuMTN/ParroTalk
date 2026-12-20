"use client";

import React, { useState } from "react";
import {
  CheckCircle2,
  Edit3,
  Headphones,
  Loader2,
  Play,
  RefreshCw,
  RotateCcw,
  Sparkles,
} from "lucide-react";
import { listeningService } from "../../services/listeningService";
import type { ListeningStructureVerificationDto } from "../../types/listening";
import {
  formatClockSeconds,
  formatListeningAnswerSourceLabel,
  formatListeningQuestionTypeLabel,
  formatTranscriptStatusLabel,
} from "../../utils/listeningLabels";
import { StartListeningModal, type StartListeningTarget } from "../hub/StartListeningModal";
import { ListeningTestEditorModal } from "./ListeningTestEditorModal";

interface ListeningStructureConfirmCardProps {
  verification: ListeningStructureVerificationDto;
  onUpdated: (next: ListeningStructureVerificationDto) => void;
  onResetUpload: () => void;
}

export function ListeningStructureConfirmCard({
  verification,
  onUpdated,
  onResetUpload,
}: ListeningStructureConfirmCardProps) {
  const [rawAnswers, setRawAnswers] = useState("");
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editorOpen, setEditorOpen] = useState(false);
  const [startTarget, setStartTarget] = useState<StartListeningTarget | null>(null);

  const ansBadge = formatListeningAnswerSourceLabel(verification.answerSource);
  const trBadge = formatTranscriptStatusLabel(verification.transcriptStatus);

  const runAction = async (name: string, fn: () => Promise<ListeningStructureVerificationDto>) => {
    setBusyAction(name);
    setError(null);
    try {
      const updated = await fn();
      onUpdated(updated);
    } catch {
      setError("Thao tác thất bại. Vui lòng thử lại.");
    } finally {
      setBusyAction(null);
    }
  };

  return (
    <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-sm p-6 sm:p-8 space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-bold bg-emerald-100 text-emerald-800">
              <CheckCircle2 className="w-3.5 h-3.5" /> Đã tách cấu trúc (không lộ đáp án)
            </span>
            <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200">
              {ansBadge.label} ({verification.answeredCount}/{verification.totalQuestions})
            </span>
            <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-sky-100 text-sky-800">
              {trBadge.label}
            </span>
          </div>
          <h2 className="text-xl font-extrabold text-ink-900 dark:text-slate-100">
            {verification.title}
          </h2>
          <p className="text-xs text-ink-500">
            {verification.partCount} Parts · {verification.totalQuestions} câu hỏi · Audio{" "}
            {formatClockSeconds(verification.audioDurationSeconds)} ·{" "}
            {verification.audioMode === "PER_PART" ? "Audio từng Part" : "1 Audio gộp"}
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setEditorOpen(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-bold hover:border-brand-400"
          >
            <Edit3 className="w-3.5 h-3.5" /> Sửa &amp; đặt Hotspot
          </button>
          <button
            type="button"
            onClick={onResetUpload}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-bold"
          >
            <RotateCcw className="w-3.5 h-3.5" /> Upload đề khác
          </button>
        </div>
      </div>

      {/* Part Summaries */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        {verification.partSummaries.map((p) => (
          <div
            key={p.partNumber}
            className="p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 text-xs space-y-1"
          >
            <div className="flex items-center justify-between font-extrabold">
              <span className="inline-flex items-center gap-1.5">
                <Headphones className="w-3.5 h-3.5 text-brand-600" />
                Part {p.partNumber}: {p.title}
              </span>
              <span className={p.hasAudio ? "text-emerald-600" : "text-rose-500"}>
                {p.hasAudio ? "Có audio" : "Thiếu audio"}
              </span>
            </div>
            <p className="text-ink-500">
              {p.durationSeconds > 0 ? `${formatClockSeconds(p.durationSeconds)} · ` : ""}
              {p.transcriptSegmentCount} câu transcript
              {p.hasDiagrams ? " · Có bản đồ/sơ đồ" : ""}
            </p>
          </div>
        ))}
      </div>

      {/* Question Groups */}
      <div className="space-y-2">
        <p className="text-xs font-extrabold uppercase tracking-wider text-ink-500">
          Nhóm câu hỏi nhận diện được
        </p>
        <div className="space-y-1.5">
          {verification.questionGroupSummaries.map((g) => (
            <div
              key={g.groupId}
              className="px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 flex flex-wrap items-center justify-between gap-2 text-xs"
            >
              <span className="font-bold">
                Part {g.partNumber} · Q{g.startQuestion}–{g.endQuestion} ({g.questionCount} câu)
              </span>
              <span className="px-2.5 py-0.5 rounded-full bg-brand-50 dark:bg-emerald-950/60 text-brand-700 dark:text-emerald-300 font-bold">
                {formatListeningQuestionTypeLabel(g.questionType)}
              </span>
            </div>
          ))}
        </div>
      </div>

      {/* Transcript Controls */}
      <div className="flex flex-wrap items-center gap-2">
        <button
          type="button"
          disabled={Boolean(busyAction)}
          onClick={() =>
            runAction("refresh", () => listeningService.getVerificationSummary(verification.testId))
          }
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border text-xs font-bold"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${busyAction === "refresh" ? "animate-spin" : ""}`} />
          Cập nhật trạng thái Transcript
        </button>
        {verification.transcriptStatus !== "READY" && (
          <button
            type="button"
            disabled={Boolean(busyAction)}
            onClick={() =>
              runAction("transcribe", () => listeningService.triggerTranscription(verification.testId))
            }
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-sky-600 hover:bg-sky-700 text-white text-xs font-bold"
          >
            <Sparkles className="w-3.5 h-3.5" /> Tự động tách Transcript (Whisper)
          </button>
        )}
      </div>

      {/* Attach / Generate Answers */}
      <div className="p-4 rounded-2xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700 space-y-3">
        <p className="text-xs font-bold">Bổ sung hoặc giải Answer Key</p>
        <textarea
          value={rawAnswers}
          onChange={(e) => setRawAnswers(e.target.value)}
          rows={3}
          placeholder={"Dán đáp án tại đây, ví dụ:\n1. Bennett\n2. 14 July\n3. £45"}
          className="w-full px-3 py-2 rounded-xl border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-950 text-xs"
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={!rawAnswers.trim() || Boolean(busyAction)}
            onClick={() =>
              runAction("parse", async () => {
                const res = await listeningService.parseAnswers(verification.testId, rawAnswers);
                setRawAnswers("");
                return res;
              })
            }
            className="px-4 py-2 rounded-xl bg-slate-900 text-white text-xs font-bold disabled:opacity-50"
          >
            Gắn đáp án vừa dán
          </button>
          <button
            type="button"
            disabled={Boolean(busyAction)}
            onClick={() =>
              runAction("solve", () => listeningService.generateAnswers(verification.testId))
            }
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-amber-500 hover:bg-amber-600 text-white text-xs font-bold disabled:opacity-50"
          >
            {busyAction === "solve" ? (
              <Loader2 className="w-3.5 h-3.5 animate-spin" />
            ) : (
              <Sparkles className="w-3.5 h-3.5" />
            )}
            AI tự giải từ Transcript
          </button>
        </div>
      </div>

      {error && <p className="text-xs text-rose-600">{error}</p>}

      <div className="flex justify-end">
        <button
          type="button"
          disabled={Boolean(busyAction)}
          onClick={async () => {
            setBusyAction("confirm");
            try {
              const ready = await listeningService.confirmTest(verification.testId);
              onUpdated(ready);
              setStartTarget({
                testId: ready.testId,
                title: ready.title,
                partCount: ready.partCount,
                totalQuestions: ready.totalQuestions,
                audioDurationSeconds: ready.audioDurationSeconds,
                answerSource: ready.answerSource,
              });
            } finally {
              setBusyAction(null);
            }
          }}
          className="inline-flex items-center gap-2 px-6 py-3 rounded-2xl bg-brand-600 hover:bg-brand-700 text-white text-sm font-extrabold shadow-sm"
        >
          <Play className="w-4 h-4 fill-current" />
          Xác nhận &amp; Bắt đầu luyện nghe
        </button>
      </div>

      <ListeningTestEditorModal
        testId={editorOpen ? verification.testId : null}
        onClose={() => setEditorOpen(false)}
        onSaved={onUpdated}
      />

      <StartListeningModal target={startTarget} onClose={() => setStartTarget(null)} />
    </div>
  );
}
