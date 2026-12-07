"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { AlertCircle, ArrowLeft, Loader2 } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUserSettings } from "@/features/settings/hooks/useUserSettings";
import UserMenu from "@/components/common/UserMenu";
import { ieltsWritingService } from "@/features/ielts-writing/services/ieltsWritingService";
import { IeltsBandResultView } from "@/features/ielts-writing/components/IeltsBandResultView";
import type { IeltsSubmissionDetail } from "@/features/ielts-writing/types";

export default function IeltsSubmissionResultPage() {
  const params = useParams<{ submissionId: string }>();
  const submissionId = params?.submissionId ?? "";
  const router = useRouter();
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { settings } = useUserSettings();
  const isEn = settings.uiLanguage === "en";

  const [submission, setSubmission] = useState<IeltsSubmissionDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!isAuthLoading && !isAuthenticated) {
      router.push("/login");
    }
  }, [isAuthenticated, isAuthLoading, router]);

  useEffect(() => {
    if (!isAuthenticated || !submissionId) return;
    let cancelled = false;
    setLoading(true);
    ieltsWritingService
      .getSubmissionDetail(submissionId)
      .then((res) => {
        if (!cancelled) setSubmission(res);
      })
      .catch(() => {
        if (!cancelled) setError(isEn ? "Could not load grading report." : "Không thể tải báo cáo chấm điểm.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, isEn, submissionId]);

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
            {isEn ? "IELTS Band Assessment Report" : "Báo cáo chấm điểm IELTS Writing"}
          </span>
        </div>
        <UserMenu />
      </header>

      <main className="mx-auto w-full max-w-[1260px] flex-1 px-4 py-6 sm:px-6">
        {loading && (
          <div className="flex items-center justify-center gap-2 py-16 text-sm font-semibold text-ink-500">
            <Loader2 className="h-5 w-5 animate-spin text-brand-600" />
            <span>{isEn ? "Loading grading report..." : "Đang tải kết quả chấm..."}</span>
          </div>
        )}

        {!loading && (error || !submission) && (
          <div className="rounded-2xl border border-rose-200 bg-rose-50 p-6 flex items-center gap-2 text-sm font-bold text-rose-700">
            <AlertCircle className="h-5 w-5" />
            <span>{error || (isEn ? "Submission not found." : "Không tìm thấy bài nộp.")}</span>
          </div>
        )}

        {!loading && submission && (
          <IeltsBandResultView submission={submission} isEn={isEn} />
        )}
      </main>
    </div>
  );
}
