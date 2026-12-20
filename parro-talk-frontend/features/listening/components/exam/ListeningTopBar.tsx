"use client";

import React, { useState } from "react";
import {
  ArrowLeft,
  Check,
  Clock,
  Eye,
  EyeOff,
  FileText,
  GraduationCap,
  Headphones,
  Loader2,
  Pause,
  Play,
  RotateCcw,
  RotateCw,
  Send,
  SlidersHorizontal,
  StickyNote,
  Volume2,
  VolumeX,
} from "lucide-react";
import type {
  ListeningContrastTheme,
  ListeningFontSize,
  ListeningPracticeMode,
  ListeningSessionStatus,
  ListeningTimerMode,
  ListeningUiPreferencesDto,
} from "../../types/listening";
import { formatClockSeconds } from "../../utils/listeningLabels";

interface ListeningTopBarProps {
  testTitle: string;
  mode: ListeningPracticeMode;
  timerMode: ListeningTimerMode;
  status: ListeningSessionStatus;
  timeLimitSeconds?: number | null;
  elapsedSeconds: number;
  inReviewCountdownPhase: boolean;
  reviewRemainingSeconds: number;
  isAudioPlaying: boolean;
  audioCurrentTime: number;
  audioDuration: number;
  audioCompleted: boolean;
  allowFullAudioControls: boolean;
  showTranscript: boolean;
  canToggleTranscript: boolean;
  notesOpen: boolean;
  notesCount: number;
  uiPreferences: ListeningUiPreferencesDto;
  savingState: "IDLE" | "SAVING" | "SAVED" | "ERROR";
  unansweredCount: number;
  reviewFlagCount: number;
  submitting: boolean;
  onChangeUiPreferences: (next: ListeningUiPreferencesDto) => void;
  onTogglePlay: () => void;
  onSeekDelta: (deltaSec: number) => void;
  onSeekAbsolute: (sec: number) => void;
  onToggleTranscript: () => void;
  onToggleNotes: () => void;
  onExit: () => void;
  onSubmit: () => void;
}

const SPEED_OPTIONS = [0.75, 1.0, 1.25, 1.5];

export function ListeningTopBar({
  testTitle,
  mode,
  timerMode,
  status,
  timeLimitSeconds,
  elapsedSeconds,
  inReviewCountdownPhase,
  reviewRemainingSeconds,
  isAudioPlaying,
  audioCurrentTime,
  audioDuration,
  audioCompleted,
  allowFullAudioControls,
  showTranscript,
  canToggleTranscript,
  notesOpen,
  notesCount,
  uiPreferences,
  savingState,
  unansweredCount,
  reviewFlagCount,
  submitting,
  onChangeUiPreferences,
  onTogglePlay,
  onSeekDelta,
  onSeekAbsolute,
  onToggleTranscript,
  onToggleNotes,
  onExit,
  onSubmit,
}: ListeningTopBarProps) {
  const [optionsOpen, setOptionsOpen] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [hideClock, setHideClock] = useState(false);

  const isCountdown = timerMode === "COUNTDOWN" && typeof timeLimitSeconds === "number";
  const displayedClockSec = inReviewCountdownPhase
    ? reviewRemainingSeconds
    : isCountdown
    ? Math.max(0, (timeLimitSeconds ?? 0) - elapsedSeconds)
    : elapsedSeconds;
  const isCriticalTime =
    (inReviewCountdownPhase || (isCountdown && displayedClockSec <= 120)) &&
    status === "IN_PROGRESS";

  return (
    <>
      <header className="shrink-0 bg-slate-900 text-white border-b border-slate-700 px-3 sm:px-5 py-2 flex flex-wrap items-center justify-between gap-2.5 z-40">
        {/* Left: Exit, IELTS badge, Audio status */}
        <div className="flex items-center gap-2.5 min-w-0">
          <button
            type="button"
            onClick={onExit}
            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-slate-800 hover:bg-slate-700 text-slate-200 shrink-0"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Thoát</span>
          </button>

          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-rose-600 text-white text-[11px] font-black tracking-wide shrink-0">
            IELTS
          </span>

          <span
            className={`hidden md:inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-extrabold shrink-0 ${
              mode === "EXAM"
                ? "bg-slate-700 text-slate-100"
                : "bg-emerald-600 text-white"
            }`}
          >
            {mode === "EXAM" ? (
              <>
                <GraduationCap className="w-3 h-3" /> Thi thật IDP
              </>
            ) : (
              <>
                <Headphones className="w-3 h-3" /> Luyện tập
              </>
            )}
          </span>

          {/* Inspera Audio Status */}
          <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-slate-800 border border-slate-700 text-[11px] font-bold shrink-0">
            <Volume2
              className={`w-3.5 h-3.5 ${
                isAudioPlaying ? "text-emerald-400 animate-pulse" : "text-slate-400"
              }`}
            />
            <span className="text-slate-200">
              {inReviewCountdownPhase
                ? "Kiểm tra đáp án (2 phút)"
                : audioCompleted
                ? "Audio ended"
                : isAudioPlaying
                ? "Audio is Playing"
                : "Audio paused"}
            </span>
          </div>

          <h1 className="hidden xl:block text-xs font-bold truncate text-slate-300 max-w-[200px]">
            {testTitle}
          </h1>
        </div>

        {/* Center: Audio Controls (Mode 2 / Post-Submit) OR Volume Only (Mode 1) + Timer */}
        <div className="flex items-center gap-2.5 flex-wrap">
          {allowFullAudioControls && (
            <div className="flex items-center gap-1.5 bg-slate-800 border border-slate-700 rounded-xl px-2 py-1">
              <button
                type="button"
                onClick={() => onSeekDelta(-5)}
                aria-label="Tua lùi 5 giây"
                className="p-1 rounded hover:bg-slate-700 text-slate-300 hover:text-white"
              >
                <RotateCcw className="w-3.5 h-3.5" />
              </button>
              <button
                type="button"
                onClick={onTogglePlay}
                aria-label={isAudioPlaying ? "Tạm dừng audio" : "Phát audio"}
                className="w-7 h-7 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white flex items-center justify-center"
              >
                {isAudioPlaying ? (
                  <Pause className="w-3.5 h-3.5 fill-current" />
                ) : (
                  <Play className="w-3.5 h-3.5 fill-current ml-0.5" />
                )}
              </button>
              <button
                type="button"
                onClick={() => onSeekDelta(5)}
                aria-label="Tua tới 5 giây"
                className="p-1 rounded hover:bg-slate-700 text-slate-300 hover:text-white"
              >
                <RotateCw className="w-3.5 h-3.5" />
              </button>

              <span className="text-[11px] font-mono text-slate-300 px-1 tabular-nums">
                {formatClockSeconds(audioCurrentTime)} / {formatClockSeconds(audioDuration || 0)}
              </span>

              <input
                type="range"
                min={0}
                max={Math.max(1, audioDuration)}
                step={0.5}
                value={Math.min(audioCurrentTime, Math.max(1, audioDuration))}
                aria-label="Thanh tiến trình audio"
                onChange={(e) => onSeekAbsolute(Number(e.target.value))}
                className="hidden sm:block w-24 md:w-32 accent-emerald-400"
              />

              <select
                aria-label="Tốc độ phát"
                value={uiPreferences.playbackRate}
                onChange={(e) =>
                  onChangeUiPreferences({
                    ...uiPreferences,
                    playbackRate: Number(e.target.value),
                  })
                }
                className="bg-slate-900 text-slate-100 text-[11px] font-bold px-1.5 py-0.5 rounded border border-slate-600"
              >
                {SPEED_OPTIONS.map((sp) => (
                  <option key={sp} value={sp}>
                    {sp}x
                  </option>
                ))}
              </select>
            </div>
          )}

          {/* Always-visible Volume slider (Inspera style) */}
          <div className="flex items-center gap-1.5 bg-slate-800 border border-slate-700 rounded-xl px-2.5 py-1">
            <button
              type="button"
              aria-label="Tắt hoặc bật âm thanh"
              onClick={() =>
                onChangeUiPreferences({
                  ...uiPreferences,
                  volume: uiPreferences.volume > 0 ? 0 : 0.9,
                })
              }
              className="text-slate-300 hover:text-white"
            >
              {uiPreferences.volume === 0 ? (
                <VolumeX className="w-3.5 h-3.5 text-rose-400" />
              ) : (
                <Volume2 className="w-3.5 h-3.5" />
              )}
            </button>
            <input
              type="range"
              min={0}
              max={1}
              step={0.05}
              value={uiPreferences.volume}
              aria-label="Âm lượng"
              onChange={(e) =>
                onChangeUiPreferences({
                  ...uiPreferences,
                  volume: Number(e.target.value),
                })
              }
              className="w-16 sm:w-20 accent-emerald-400"
            />
          </div>

          {timerMode !== "UNTIMED" && (
            <div
              className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-xl font-mono text-xs sm:text-sm font-extrabold border ${
                isCriticalTime
                  ? "bg-rose-600/25 border-rose-500 text-rose-200 animate-pulse"
                  : "bg-slate-800 border-slate-700 text-white"
              }`}
            >
              <Clock className="w-3.5 h-3.5" />
              <span>{hideClock ? "••:••" : formatClockSeconds(displayedClockSec)}</span>
              {mode === "PRACTICE" && (
                <button
                  type="button"
                  onClick={() => setHideClock((v) => !v)}
                  aria-label="Ẩn hoặc hiện đồng hồ"
                  className="text-slate-400 hover:text-white"
                >
                  {hideClock ? <Eye className="w-3.5 h-3.5" /> : <EyeOff className="w-3.5 h-3.5" />}
                </button>
              )}
            </div>
          )}
        </div>

        {/* Right: Saving, Transcript toggle (Mode 2), Notes, Options, Submit */}
        <div className="flex items-center gap-2 shrink-0 relative">
          {status === "IN_PROGRESS" && (
            <span className="hidden lg:inline-flex items-center gap-1 text-[11px] text-slate-400">
              {savingState === "SAVING" ? (
                <>
                  <Loader2 className="w-3 h-3 animate-spin" /> Đang lưu
                </>
              ) : savingState === "SAVED" ? (
                <>
                  <Check className="w-3 h-3 text-emerald-400" /> Đã lưu
                </>
              ) : null}
            </span>
          )}

          {canToggleTranscript && (
            <button
              type="button"
              onClick={onToggleTranscript}
              className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold border transition-colors ${
                showTranscript
                  ? "bg-emerald-600 border-emerald-500 text-white"
                  : "bg-slate-800 border-slate-700 text-slate-200 hover:bg-slate-700"
              }`}
            >
              <FileText className="w-3.5 h-3.5" />
              <span className="hidden sm:inline">Transcript</span>
            </button>
          )}

          <button
            type="button"
            onClick={onToggleNotes}
            className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold border transition-colors ${
              notesOpen
                ? "bg-amber-500 border-amber-400 text-slate-950"
                : "bg-slate-800 border-slate-700 text-slate-200 hover:bg-slate-700"
            }`}
          >
            <StickyNote className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">{notesOpen ? "Hide notes" : "Show notes"}</span>
            {notesCount > 0 && (
              <span className="px-1.5 py-0.2 rounded-full bg-black/20 text-[10px]">
                {notesCount}
              </span>
            )}
          </button>

          <button
            type="button"
            onClick={() => setOptionsOpen((v) => !v)}
            aria-label="Options"
            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700"
          >
            <SlidersHorizontal className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Options</span>
          </button>

          {optionsOpen && (
            <div className="absolute right-0 top-11 w-72 bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 rounded-2xl shadow-2xl border border-slate-200 dark:border-slate-700 p-4 space-y-4 z-50">
              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2">
                  Text size
                </p>
                <div className="grid grid-cols-3 gap-1.5">
                  {(
                    [
                      { value: "standard", label: "Regular" },
                      { value: "large", label: "Large" },
                      { value: "xlarge", label: "Extra large" },
                    ] as { value: ListeningFontSize; label: string }[]
                  ).map((opt) => (
                    <button
                      key={opt.value}
                      type="button"
                      onClick={() =>
                        onChangeUiPreferences({ ...uiPreferences, fontSize: opt.value })
                      }
                      className={`py-1.5 rounded-lg text-xs font-bold border ${
                        uiPreferences.fontSize === opt.value
                          ? "bg-brand-600 text-white border-brand-600"
                          : "border-slate-200 dark:border-slate-700"
                      }`}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2">
                  Contrast
                </p>
                <div className="space-y-1.5">
                  {(
                    [
                      { value: "black-on-white", label: "Black on white" },
                      { value: "white-on-black", label: "White on black" },
                      { value: "yellow-on-black", label: "Yellow on black" },
                    ] as { value: ListeningContrastTheme; label: string }[]
                  ).map((opt) => (
                    <button
                      key={opt.value}
                      type="button"
                      onClick={() =>
                        onChangeUiPreferences({
                          ...uiPreferences,
                          contrastTheme: opt.value,
                        })
                      }
                      className={`w-full text-left px-3 py-1.5 rounded-lg text-xs font-bold border ${
                        uiPreferences.contrastTheme === opt.value
                          ? "bg-brand-600 text-white border-brand-600"
                          : "border-slate-200 dark:border-slate-700"
                      }`}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          )}

          {status === "IN_PROGRESS" && (
            <button
              type="button"
              onClick={() => setConfirmOpen(true)}
              disabled={submitting}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-extrabold bg-emerald-600 hover:bg-emerald-500 text-white shadow-sm disabled:opacity-60"
            >
              <Send className="w-3.5 h-3.5" />
              Nộp bài
            </button>
          )}
        </div>
      </header>

      {confirmOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 backdrop-blur-sm p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-700 shadow-2xl max-w-md w-full p-6 space-y-4">
            <h2 className="text-lg font-extrabold text-slate-900 dark:text-slate-100">
              Xác nhận nộp bài Listening?
            </h2>
            <div className="space-y-2 text-sm text-slate-600 dark:text-slate-300">
              <p>
                Số câu chưa điền:{" "}
                <strong className={unansweredCount > 0 ? "text-amber-600" : "text-emerald-600"}>
                  {unansweredCount} câu
                </strong>
              </p>
              <p>
                Số câu đánh dấu Review:{" "}
                <strong className="text-slate-900 dark:text-slate-100">
                  {reviewFlagCount} câu
                </strong>
              </p>
              <p className="text-xs text-slate-500">
                Sau khi nộp bài, hệ thống sẽ chấm điểm, tính Band IELTS Listening và mở khóa Transcript đồng bộ + dẫn chứng âm thanh + giải thích AI.
              </p>
            </div>
            <div className="flex justify-end gap-2.5 pt-2">
              <button
                type="button"
                onClick={() => setConfirmOpen(false)}
                className="px-4 py-2 rounded-xl text-sm font-semibold text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
              >
                Làm tiếp
              </button>
              <button
                type="button"
                disabled={submitting}
                onClick={() => {
                  setConfirmOpen(false);
                  onSubmit();
                }}
                className="inline-flex items-center gap-2 px-5 py-2 rounded-xl text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white"
              >
                {submitting && <Loader2 className="w-4 h-4 animate-spin" />}
                Xác nhận nộp bài
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
