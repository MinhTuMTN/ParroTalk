"use client";

import React, { useState } from "react";
import { Headphones, Play, Volume2 } from "lucide-react";

interface ListeningPreTestGateProps {
  testTitle: string;
  volume: number;
  onChangeVolume: (v: number) => void;
  onStartExam: () => void;
}

export function ListeningPreTestGate({
  testTitle,
  volume,
  onChangeVolume,
  onStartExam,
}: ListeningPreTestGateProps) {
  const [testingSound, setTestingSound] = useState(false);

  const handleTestSound = () => {
    setTestingSound(true);
    try {
      const AudioCtx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext: typeof AudioContext })
          .webkitAudioContext;
      if (AudioCtx) {
        const ctx = new AudioCtx();
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = "sine";
        osc.frequency.setValueAtTime(523.25, ctx.currentTime);
        gain.gain.setValueAtTime(Math.max(0.05, volume * 0.25), ctx.currentTime);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start();
        osc.stop(ctx.currentTime + 0.55);
        osc.onended = () => {
          ctx.close().catch(() => {});
          setTestingSound(false);
        };
        return;
      }
    } catch {
      // ignore audio context errors in restricted environments
    }
    window.setTimeout(() => setTestingSound(false), 600);
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-slate-950/75 backdrop-blur-sm flex items-center justify-center p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="listening-gate-title"
    >
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-700 shadow-2xl max-w-lg w-full p-7 sm:p-8 text-center space-y-6">
        <div className="mx-auto w-16 h-16 rounded-2xl bg-slate-900 text-white flex items-center justify-center shadow-lg">
          <Headphones className="w-8 h-8" />
        </div>

        <div className="space-y-2">
          <p className="text-[11px] font-extrabold uppercase tracking-widest text-rose-600">
            IELTS Listening · Chế độ thi thật (IDP)
          </p>
          <h2
            id="listening-gate-title"
            className="text-xl font-extrabold text-slate-900 dark:text-slate-100"
          >
            {testTitle}
          </h2>
          <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
            You will be listening to an audio clip during this test. You will{" "}
            <strong>not be permitted to pause or rewind</strong> the audio while
            answering the questions. To continue, click <strong>Play</strong>.
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400">
            Sau khi kết thúc bài nghe, bạn có thêm <strong>2 phút</strong> để
            kiểm tra lại đáp án trước khi hệ thống tự động nộp bài.
          </p>
        </div>

        {/* Test Sound & Volume */}
        <div className="p-4 rounded-2xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-3">
          <div className="flex items-center justify-center gap-3">
            <Volume2 className="w-4 h-4 text-slate-600 dark:text-slate-300 shrink-0" />
            <input
              type="range"
              min={0}
              max={1}
              step={0.05}
              value={volume}
              aria-label="Âm lượng tai nghe"
              onChange={(e) => onChangeVolume(Number(e.target.value))}
              className="w-44 accent-slate-900 dark:accent-emerald-400"
            />
            <span className="text-xs font-mono font-bold text-slate-700 dark:text-slate-200 w-9 text-right">
              {Math.round(volume * 100)}%
            </span>
          </div>
          <button
            type="button"
            onClick={handleTestSound}
            className="inline-flex items-center gap-2 px-4 py-1.5 rounded-xl border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 text-xs font-bold text-slate-800 dark:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
          >
            <Volume2 className="w-3.5 h-3.5" />
            {testingSound ? "Đang phát âm thử..." : "Kiểm tra tai nghe (Test sound)"}
          </button>
        </div>

        <button
          type="button"
          onClick={onStartExam}
          className="w-full inline-flex items-center justify-center gap-2.5 px-6 py-3.5 rounded-2xl bg-slate-900 hover:bg-slate-800 dark:bg-emerald-600 dark:hover:bg-emerald-500 text-white text-sm font-extrabold shadow-md transition-all"
        >
          <Play className="w-4 h-4 fill-current" />
          Play
        </button>
      </div>
    </div>
  );
}
