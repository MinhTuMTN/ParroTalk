"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { AlertCircle, ArrowLeft, Award, Loader2 } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUserSettings } from "@/features/settings/hooks/useUserSettings";
import UserMenu from "@/components/common/UserMenu";
import { ieltsWritingService } from "@/features/ielts-writing/services/ieltsWritingService";
import { IeltsBandResultView } from "@/features/ielts-writing/components/IeltsBandResultView";
import type { IeltsTestResponse } from "@/features/ielts-writing/types";
import {
  formatBand,
  getBandBadgeTone,
  getModuleLabel,
} from "@/features/ielts-writing/utils/ieltsFormatting";

export default function IeltsFullTestResultPage() {
  const params = useParams<{ testId: string }>();
  const testId = params?.testId ?? "";
  const router = useRouter();
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { settings } = useUserSettings();
  const isEn = settings.uiLanguage === "en";

  const [test, setTest] = useState<IeltsTestResponse | null>(null);
  const [activeTask, setActiveTask] = useState<"TASK_1" | "TASK_2">("TASK_2");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!isAuthLoading && !isAuthenticated) {
      router.push("/login");
    }
  }, [isAuthenticated, isAuthLoading, router]);

  useEffect(() => {
    if (!isAuthenticated || !testId) return;
    let cancelled = false;
    setLoading(true);
    ieltsWritingService
      .getTest(testId)
      .then((res) => {
        if (!cancelled) setTest(res);
      })
      .catch(() => {
        if (!cancelled) setError(isEn ? "Could not load Full Test results." : "Không thể tải kết quả Full Test.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, isEn, testId]);

  const task1Sub = test?.submissions.find((s) => s.prompt.taskType === "TASK_1");
  const task2Sub = test?.submissions.find((s) => s.prompt.taskType === "TASK_2");
  const activeSub = activeTask === "TASK_1" ? task1Sub : task2Sub;
  const overallTone = getBandBadgeTone(test?.overallWritingBand);

  return (
    <div className="min-h-screen bg-ink-50 dark:bg-slate-950 text-ink-900 dark:text-slate-100 flex flex-col">
      <header className="sticky top-0 z-30 border-b border-ink-200 dark:border-slate-800 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md px-4 sm:px-8 py-3 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <Link
            href="/ielts-writing"
            className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 dark:border-slate-700 px-3 py-1.5 text-xs font-bold hover:bg-ink-50 dark:hover:bg-slate-800"
          >
            <ArrowLeft className="h-3.5 w-3.5" />
            <span>{isEn ? "IELTS Hub" : "Danh sách đề"}</span>
          </Link>
          <span className="text-sm font-extrabold">
            {isEn ? "Full Writing Test Report" : "Kết quả Full Test IELTS Writing"}
          </span>
        </div>
        <UserMenu />
      </header>

      <main className="mx-auto w-full max-w-[1260px] flex-1 px-4 py-6 sm:px-6 space-y-5">
        {loading && (
          <div className="flex items-center justify-center gap-2 py-16 text-sm font-semibold text-ink-500">
            <Loader2 className="h-5 w-5 animate-spin text-brand-600" />
            <span>{isEn ? "Loading Full Test report..." : "Đang tải kết quả Full Test..."}</span>
          </div>
        )}

        {!loading && (error || !test) && (
          <div className="rounded-2xl border border-rose-200 bg-rose-50 p-6 flex items-center gap-2 text-sm font-bold text-rose-700">
            <AlertCircle className="h-5 w-5" />
            <span>{error || (isEn ? "Test not found." : "Không tìm thấy bài thi.")}</span>
          </div>
        )}

        {!loading && test && (
          <>
            {/* Combined 1/3 + 2/3 Official Writing Band Card */}
            <div className="rounded-2xl border border-brand-200/80 dark:border-emerald-800/60 bg-white dark:bg-slate-900 p-5 sm:p-6 shadow-card flex flex-wrap items-center justify-between gap-4">
              <div className="space-y-1.5">
                <div className="inline-flex items-center gap-1.5 rounded-lg bg-brand-50 dark:bg-emerald-950/60 px-2.5 py-1 text-xs font-extrabold text-brand-700 dark:text-emerald-300">
                  <Award className="h-4 w-4" />
                  <span>{getModuleLabel(test.module, isEn)} · Full Writing Test</span>
                </div>
                <h1 className="text-lg sm:text-xl font-black text-ink-900 dark:text-white">
                  {isEn ? "Combined Official Writing Band Score" : "Tổng điểm IELTS Writing chính thức"}
                </h1>
                <p className="text-xs text-ink-600 dark:text-slate-300">
                  {isEn
                    ? `Official 12-criterion formula: (Task 1 [${formatBand(test.task1Band)}] × 1/3) + (Task 2 [${formatBand(test.task2Band)}] × 2/3) rounded down to nearest 0.5`
                    : `Công thức chuẩn IELTS (12 đơn vị tiêu chí): (Task 1 [${formatBand(test.task1Band)}] × 1/3) + (Task 2 [${formatBand(test.task2Band)}] × 2/3) làm tròn xuống 0.5`}
                </p>
              </div>

              <div className="flex items-center gap-3">
                <div className="rounded-xl border border-ink-200 dark:border-slate-700 px-4 py-2 text-center">
                  <div className="text-[10px] font-bold text-ink-500">Task 1 (1/3)</div>
                  <div className="text-xl font-black tabular-nums">{formatBand(test.task1Band)}</div>
                </div>
                <div className="rounded-xl border border-ink-200 dark:border-slate-700 px-4 py-2 text-center">
                  <div className="text-[10px] font-bold text-ink-500">Task 2 (2/3)</div>
                  <div className="text-xl font-black tabular-nums">{formatBand(test.task2Band)}</div>
                </div>
                <div className={`rounded-2xl border px-5 py-2.5 text-center ${overallTone.badge}`}>
                  <div className="text-[10px] font-extrabold uppercase">Overall Writing</div>
                  <div className="text-3xl font-black tabular-nums">{formatBand(test.overallWritingBand)}</div>
                </div>
              </div>
            </div>

            {/* Task Switcher */}
            <div className="inline-flex rounded-xl bg-ink-100 dark:bg-slate-800 p-1">
              <button
                type="button"
                onClick={() => setActiveTask("TASK_1")}
                className={`rounded-lg px-4 py-1.5 text-xs font-extrabold cursor-pointer ${
                  activeTask === "TASK_1"
                    ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-2xs"
                    : "text-ink-600 dark:text-slate-300"
                }`}
              >
                Task 1 Report ({formatBand(test.task1Band)})
              </button>
              <button
                type="button"
                onClick={() => setActiveTask("TASK_2")}
                className={`rounded-lg px-4 py-1.5 text-xs font-extrabold cursor-pointer ${
                  activeTask === "TASK_2"
                    ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-2xs"
                    : "text-ink-600 dark:text-slate-300"
                }`}
              >
                Task 2 Essay ({formatBand(test.task2Band)})
              </button>
            </div>

            {activeSub && <IeltsBandResultView key={activeSub.id} submission={activeSub} isEn={isEn} />}
          </>
        )}
      </main>
    </div>
  );
}
