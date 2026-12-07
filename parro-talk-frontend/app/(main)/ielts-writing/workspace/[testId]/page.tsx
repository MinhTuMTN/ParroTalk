"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { AlertCircle, ArrowLeft, Loader2 } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUserSettings } from "@/features/settings/hooks/useUserSettings";
import { ieltsWritingService } from "@/features/ielts-writing/services/ieltsWritingService";
import { IeltsWritingWorkspace } from "@/features/ielts-writing/components/IeltsWritingWorkspace";
import type { IeltsTestResponse } from "@/features/ielts-writing/types";

export default function IeltsWritingWorkspacePage() {
  const params = useParams<{ testId: string }>();
  const rawId = params?.testId ?? "";
  const router = useRouter();
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { settings } = useUserSettings();
  const isEn = settings.uiLanguage === "en";

  const [test, setTest] = useState<IeltsTestResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!isAuthLoading && !isAuthenticated) {
      router.push("/login");
    }
  }, [isAuthenticated, isAuthLoading, router]);

  useEffect(() => {
    if (!isAuthenticated || !rawId) return;
    let cancelled = false;
    setLoading(true);
    setError(null);

    const load = async () => {
      if (rawId.startsWith("submission-")) {
        const submissionId = rawId.replace("submission-", "");
        const sub = await ieltsWritingService.getSubmissionDetail(submissionId);
        if (cancelled) return;
        setTest({
          id: rawId,
          module: sub.prompt.module,
          testMode: "SINGLE_TASK",
          practiceMode: sub.practiceMode,
          status: sub.status === "GRADED" ? "GRADED" : "IN_PROGRESS",
          timeLimitSeconds: null,
          elapsedSeconds: sub.timeSpentSeconds || 0,
          submissions: [sub],
        });
      } else {
        const fetched = await ieltsWritingService.getTest(rawId);
        if (cancelled) return;
        setTest(fetched);
      }
    };

    load()
      .catch(() => {
        if (!cancelled) {
          setError(isEn ? "Could not load writing workspace." : "Không thể tải phòng viết IELTS.");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, isEn, rawId]);

  if (loading) {
    return (
      <div className="min-h-screen flex items-center justify-center gap-2 text-sm font-semibold text-ink-600 dark:text-slate-300">
        <Loader2 className="h-5 w-5 animate-spin text-brand-600" />
        <span>{isEn ? "Preparing IELTS Writing workspace..." : "Đang chuẩn bị phòng viết IELTS..."}</span>
      </div>
    );
  }

  if (error || !test) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center gap-3 p-6">
        <div className="flex items-center gap-2 text-sm font-bold text-rose-600">
          <AlertCircle className="h-5 w-5" />
          <span>{error || (isEn ? "Workspace not found." : "Không tìm thấy phiên viết.")}</span>
        </div>
        <Link
          href="/ielts-writing"
          className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2 text-xs font-bold text-white"
        >
          <ArrowLeft className="h-4 w-4" />
          <span>{isEn ? "Back to IELTS Hub" : "Quay lại IELTS Writing"}</span>
        </Link>
      </div>
    );
  }

  return <IeltsWritingWorkspace initialTest={test} isEn={isEn} />;
}
