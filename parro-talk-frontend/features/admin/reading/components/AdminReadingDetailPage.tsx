"use client";

import React, { useCallback, useEffect, useId, useMemo, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  BookOpen,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  ClipboardPaste,
  Clock,
  FileText,
  Globe,
  HelpCircle,
  KeyRound,
  Loader2,
  Lock,
  Plus,
  RotateCcw,
  Save,
  Settings2,
  Sparkles,
  Trash2,
  Users,
  X,
} from "lucide-react";
import Button from "@/components/ui/Button";
import ConfirmationModal from "@/components/ui/ConfirmationModal";
import FloatingToast from "@/components/ui/FloatingToast";
import type {
  PageResponse,
  ReadingAnswerSpecDto,
  ReadingOptionDto,
  ReadingPassageDto,
  ReadingQuestionGroupDto,
  ReadingQuestionType,
  ReadingSessionStatus,
  ReadingTestDetailDto,
  ReadingTestStatus,
  ReadingTestType,
  ReadingTestVisibility,
} from "@/features/reading/types/reading";
import {
  QUESTION_TYPE_LABELS,
  formatAnswerSourceLabel,
  formatClockSeconds,
  formatQuestionTypeLabel,
} from "@/features/reading/utils/questionLabels";
import { adminReadingService } from "../services/adminReadingService";
import {
  CEFR_LEVELS,
  type AdminReadingDetailTab,
  type AdminReadingSessionDto,
} from "../types";

interface AdminReadingDetailPageProps {
  testId: string;
}

const VALID_TABS: AdminReadingDetailTab[] = [
  "metadata",
  "passages",
  "questions",
  "answers",
  "sessions",
];

const QUESTION_TYPES = Object.keys(QUESTION_TYPE_LABELS) as ReadingQuestionType[];
const SESSIONS_PAGE_SIZE = 15;

type ToastState = {
  message: string;
  variant: "info" | "success" | "warning" | "error";
} | null;

function formatDateTimeVi(iso?: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function extractApiError(err: unknown, fallback: string): string {
  if (typeof err === "object" && err !== null) {
    const maybeAxios = err as {
      response?: { data?: { message?: string; error?: string } };
      message?: string;
    };
    const msg = maybeAxios.response?.data?.message || maybeAxios.response?.data?.error;
    if (msg) return msg;
    if (maybeAxios.message) return maybeAxios.message;
  }
  return fallback;
}

function getSessionStatusStyle(status: ReadingSessionStatus): {
  label: string;
  className: string;
} {
  switch (status) {
    case "SUBMITTED":
      return {
        label: "Đã nộp",
        className:
          "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-800/70 dark:bg-emerald-950/50 dark:text-emerald-300",
      };
    case "IN_PROGRESS":
      return {
        label: "Đang làm",
        className:
          "border-amber-200 bg-amber-50 text-amber-700 dark:border-amber-800/70 dark:bg-amber-950/50 dark:text-amber-300",
      };
    case "ABANDONED":
    default:
      return {
        label: "Đã bỏ dở",
        className:
          "border-slate-200 bg-slate-100 text-slate-600 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-400",
      };
  }
}

function parseAcceptableAnswers(raw: string): string[] {
  return raw
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
}

export default function AdminReadingDetailPage({ testId }: AdminReadingDetailPageProps) {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const categoryListId = useId();
  const parseModalTitleId = useId();

  const tabParam = searchParams.get("tab") as AdminReadingDetailTab | null;
  const activeTab: AdminReadingDetailTab =
    tabParam && VALID_TABS.includes(tabParam) ? tabParam : "metadata";

  const setActiveTab = (tab: AdminReadingDetailTab) => {
    const next = new URLSearchParams(searchParams.toString());
    next.set("tab", tab);
    router.replace(`${pathname}?${next.toString()}`, { scroll: false });
  };

  // Core data & form state
  const [detail, setDetail] = useState<ReadingTestDetailDto | null>(null);
  const [categories, setCategories] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [toast, setToast] = useState<ToastState>(null);

  // Editable form state
  const [title, setTitle] = useState("");
  const [testType, setTestType] = useState<ReadingTestType>("ACADEMIC");
  const [category, setCategory] = useState("");
  const [cefrLevel, setCefrLevel] = useState("");
  const [visibility, setVisibility] = useState<ReadingTestVisibility>("PUBLIC");
  const [status, setStatus] = useState<ReadingTestStatus>("READY");
  const [recommendedTimeMinutes, setRecommendedTimeMinutes] = useState(60);
  const [passages, setPassages] = useState<ReadingPassageDto[]>([]);
  const [questionGroups, setQuestionGroups] = useState<ReadingQuestionGroupDto[]>([]);
  const [answerKey, setAnswerKey] = useState<ReadingAnswerSpecDto[]>([]);
  const [acceptableDrafts, setAcceptableDrafts] = useState<Record<number, string>>({});
  const [isDirty, setIsDirty] = useState(false);
  const [leaveConfirmOpen, setLeaveConfirmOpen] = useState(false);

  const [saving, setSaving] = useState(false);
  const [quickBusy, setQuickBusy] = useState(false);

  // Sub-navigation inside Passages tab
  const [activePassageIdx, setActivePassageIdx] = useState(0);

  // Answer Key AI helpers state
  const [parseModalOpen, setParseModalOpen] = useState(false);
  const [rawAnswerPaste, setRawAnswerPaste] = useState("");
  const [parsingAnswers, setParsingAnswers] = useState(false);
  const [generatingAnswers, setGeneratingAnswers] = useState(false);
  const [generateConfirmOpen, setGenerateConfirmOpen] = useState(false);

  // Sessions tab state
  const [sessionsPage, setSessionsPage] = useState<PageResponse<AdminReadingSessionDto> | null>(
    null
  );
  const [sessionsLoading, setSessionsLoading] = useState(false);
  const [sessionStatusFilter, setSessionStatusFilter] = useState<ReadingSessionStatus | "">("");
  const [sessionPageNum, setSessionPageNum] = useState(0);
  const [sessionToDelete, setSessionToDelete] = useState<AdminReadingSessionDto | null>(null);
  const [deletingSession, setDeletingSession] = useState(false);

  const showToast = useCallback(
    (message: string, variant: "info" | "success" | "warning" | "error" = "success") => {
      setToast({ message, variant });
    },
    []
  );

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 4000);
    return () => clearTimeout(t);
  }, [toast]);

  // Warn before unloading page with unsaved changes
  useEffect(() => {
    if (!isDirty) return;
    const handleBeforeUnload = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      e.returnValue = "";
    };
    window.addEventListener("beforeunload", handleBeforeUnload);
    return () => window.removeEventListener("beforeunload", handleBeforeUnload);
  }, [isDirty]);

  // Escape key for Parse Answers modal
  useEffect(() => {
    if (!parseModalOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !parsingAnswers) {
        setParseModalOpen(false);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [parseModalOpen, parsingAnswers]);

  const hydrateFromDetail = useCallback((data: ReadingTestDetailDto) => {
    const nextPassages = structuredClone(data.passages ?? []);
    setDetail(data);
    setTitle(data.title || "");
    setTestType(data.testType || "ACADEMIC");
    setCategory(data.category || "");
    setCefrLevel(data.cefrLevel || "");
    setVisibility(data.visibility || "PUBLIC");
    setStatus(data.status || "READY");
    setRecommendedTimeMinutes(data.recommendedTimeMinutes || 60);
    setPassages(nextPassages);
    setActivePassageIdx((prev) =>
      nextPassages.length === 0 ? 0 : Math.min(prev, nextPassages.length - 1)
    );
    setQuestionGroups(structuredClone(data.questionGroups ?? []));
    setAnswerKey(
      structuredClone(data.answerKey ?? []).sort((a, b) => a.questionNumber - b.questionNumber)
    );
    setAcceptableDrafts({});
    setIsDirty(false);
  }, []);

  const fetchTestDetail = useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      const [detailRes, catsRes] = await Promise.all([
        adminReadingService.getTestDetail(testId),
        adminReadingService.listCategories().catch(() => [] as string[]),
      ]);
      hydrateFromDetail(detailRes);
      setCategories(catsRes);
    } catch (err) {
      console.error("Failed to fetch admin reading test detail", err);
      setLoadError(extractApiError(err, "Không thể tải chi tiết đề IELTS Reading."));
    } finally {
      setLoading(false);
    }
  }, [testId, hydrateFromDetail]);

  useEffect(() => {
    fetchTestDetail();
  }, [fetchTestDetail]);

  const fetchSessions = useCallback(async () => {
    setSessionsLoading(true);
    try {
      const res = await adminReadingService.listTestSessions(testId, {
        status: sessionStatusFilter || undefined,
        page: sessionPageNum,
        size: SESSIONS_PAGE_SIZE,
      });
      if (res.totalPages > 0 && sessionPageNum >= res.totalPages) {
        setSessionPageNum(res.totalPages - 1);
        return;
      }
      setSessionsPage(res);
    } catch (err) {
      console.error("Failed to load test sessions", err);
      showToast("Không thể tải danh sách lượt làm bài.", "error");
    } finally {
      setSessionsLoading(false);
    }
  }, [testId, sessionStatusFilter, sessionPageNum, showToast]);

  useEffect(() => {
    if (activeTab === "sessions") {
      fetchSessions();
    }
  }, [activeTab, fetchSessions]);

  const handleSave = async () => {
    if (!title.trim()) {
      showToast("Tiêu đề đề thi không được để trống.", "warning");
      return;
    }
    setSaving(true);
    try {
      const normalizedAnswerKey = answerKey
        .map((ans, idx) =>
          acceptableDrafts[idx] !== undefined
            ? { ...ans, acceptableAnswers: parseAcceptableAnswers(acceptableDrafts[idx]) }
            : ans
        )
        .sort((a, b) => a.questionNumber - b.questionNumber);
      await adminReadingService.updateTest(testId, {
        title: title.trim(),
        testType,
        category: category.trim(),
        cefrLevel,
        visibility,
        status,
        recommendedTimeMinutes: Math.max(1, Number(recommendedTimeMinutes) || 60),
        passages,
        questionGroups,
        answerKey: normalizedAnswerKey,
      });
      await fetchTestDetail();
      showToast("Đã lưu toàn bộ thay đổi của đề thi.", "success");
    } catch (err) {
      console.error(err);
      showToast(extractApiError(err, "Lưu thay đổi thất bại."), "error");
    } finally {
      setSaving(false);
    }
  };

  const handleQuickVisibilityToggle = async () => {
    const nextVis: ReadingTestVisibility = visibility === "PUBLIC" ? "PRIVATE" : "PUBLIC";
    setQuickBusy(true);
    try {
      await adminReadingService.updateVisibility(testId, nextVis);
      setVisibility(nextVis);
      setDetail((prev) => (prev ? { ...prev, visibility: nextVis } : prev));
      showToast(`Đã chuyển hiển thị sang ${nextVis}.`, "success");
    } catch (err) {
      console.error(err);
      showToast("Không thể đổi chế độ hiển thị.", "error");
    } finally {
      setQuickBusy(false);
    }
  };

  const handleQuickStatusToggle = async () => {
    const nextStatus: ReadingTestStatus = status === "READY" ? "PENDING_REVIEW" : "READY";
    setQuickBusy(true);
    try {
      await adminReadingService.updateStatus(testId, nextStatus);
      setStatus(nextStatus);
      setDetail((prev) => (prev ? { ...prev, status: nextStatus } : prev));
      showToast(`Đã chuyển trạng thái sang ${nextStatus}.`, "success");
    } catch (err) {
      console.error(err);
      showToast("Không thể đổi trạng thái đề.", "error");
    } finally {
      setQuickBusy(false);
    }
  };

  // --- Passage Editor Helpers ---
  const updatePassageField = <K extends keyof ReadingPassageDto>(
    idx: number,
    field: K,
    value: ReadingPassageDto[K]
  ) => {
    setPassages((prev) => prev.map((p, i) => (i === idx ? { ...p, [field]: value } : p)));
    setIsDirty(true);
  };

  const updateParagraph = (
    passageIdx: number,
    paraIdx: number,
    field: "label" | "text",
    value: string
  ) => {
    setPassages((prev) =>
      prev.map((p, i) => {
        if (i !== passageIdx) return p;
        return {
          ...p,
          paragraphs: p.paragraphs.map((para, j) =>
            j === paraIdx ? { ...para, [field]: value } : para
          ),
        };
      })
    );
    setIsDirty(true);
  };

  const addParagraph = (passageIdx: number) => {
    setPassages((prev) =>
      prev.map((p, i) => {
        if (i !== passageIdx) return p;
        const nextNum = p.paragraphs.length + 1;
        const nextLabel =
          nextNum <= 26 ? String.fromCharCode(64 + nextNum) : `P${nextNum}`;
        return {
          ...p,
          paragraphs: [
            ...p.paragraphs,
            {
              id: `p${p.passageNumber}-${Date.now()}`,
              label: nextLabel,
              text: "",
            },
          ],
        };
      })
    );
    setIsDirty(true);
  };

  const removeParagraph = (passageIdx: number, paraIdx: number) => {
    setPassages((prev) =>
      prev.map((p, i) => {
        if (i !== passageIdx) return p;
        return {
          ...p,
          paragraphs: p.paragraphs.filter((_, j) => j !== paraIdx),
        };
      })
    );
    setIsDirty(true);
  };

  // --- Question Group Editor Helpers ---
  const updateGroupField = <K extends keyof ReadingQuestionGroupDto>(
    gIdx: number,
    field: K,
    value: ReadingQuestionGroupDto[K]
  ) => {
    setQuestionGroups((prev) => prev.map((g, i) => (i === gIdx ? { ...g, [field]: value } : g)));
    setIsDirty(true);
  };

  const updateQuestionField = (
    gIdx: number,
    qIdx: number,
    field: "questionNumber" | "prompt",
    value: string | number
  ) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        return {
          ...g,
          questions: g.questions.map((q, j) =>
            j === qIdx ? { ...q, [field]: value } : q
          ),
        };
      })
    );
    setIsDirty(true);
  };

  const updateQuestionOption = (
    gIdx: number,
    qIdx: number,
    optIdx: number,
    field: keyof ReadingOptionDto,
    value: string
  ) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        return {
          ...g,
          questions: g.questions.map((q, j) => {
            if (j !== qIdx) return q;
            return {
              ...q,
              options: (q.options ?? []).map((opt, k) =>
                k === optIdx ? { ...opt, [field]: value } : opt
              ),
            };
          }),
        };
      })
    );
    setIsDirty(true);
  };

  const addQuestionOption = (gIdx: number, qIdx: number) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        return {
          ...g,
          questions: g.questions.map((q, j) => {
            if (j !== qIdx) return q;
            const nextKey = String.fromCharCode(65 + (q.options?.length ?? 0));
            return {
              ...q,
              options: [...(q.options ?? []), { key: nextKey, text: "" }],
            };
          }),
        };
      })
    );
    setIsDirty(true);
  };

  const removeQuestionOption = (gIdx: number, qIdx: number, optIdx: number) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        return {
          ...g,
          questions: g.questions.map((q, j) => {
            if (j !== qIdx) return q;
            return {
              ...q,
              options: (q.options ?? []).filter((_, k) => k !== optIdx),
            };
          }),
        };
      })
    );
    setIsDirty(true);
  };

  const updateSharedOption = (
    gIdx: number,
    optIdx: number,
    field: keyof ReadingOptionDto,
    value: string
  ) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        return {
          ...g,
          sharedOptions: (g.sharedOptions ?? []).map((opt, k) =>
            k === optIdx ? { ...opt, [field]: value } : opt
          ),
        };
      })
    );
    setIsDirty(true);
  };

  const addSharedOption = (gIdx: number) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        const nextKey = String.fromCharCode(65 + (g.sharedOptions?.length ?? 0));
        return {
          ...g,
          sharedOptions: [...(g.sharedOptions ?? []), { key: nextKey, text: "" }],
        };
      })
    );
    setIsDirty(true);
  };

  const removeSharedOption = (gIdx: number, optIdx: number) => {
    setQuestionGroups((prev) =>
      prev.map((g, i) => {
        if (i !== gIdx) return g;
        return {
          ...g,
          sharedOptions: (g.sharedOptions ?? []).filter((_, k) => k !== optIdx),
        };
      })
    );
    setIsDirty(true);
  };

  // --- Answer Key Editor Helpers ---
  const updateAnswerItem = <K extends keyof ReadingAnswerSpecDto>(
    idx: number,
    field: K,
    value: ReadingAnswerSpecDto[K]
  ) => {
    setAnswerKey((prev) => prev.map((a, i) => (i === idx ? { ...a, [field]: value } : a)));
    setIsDirty(true);
  };

  const addAnswerItem = () => {
    const maxQ = answerKey.reduce((max, a) => Math.max(max, a.questionNumber), 0);
    setAnswerKey((prev) => [
      ...prev,
      {
        questionNumber: maxQ + 1,
        correctAnswer: "",
        acceptableAnswers: [],
        evidenceQuote: "",
        evidenceParagraphId: "",
        explanationVn: "",
        aiGenerated: false,
      },
    ]);
    setIsDirty(true);
  };

  const removeAnswerItem = (idx: number) => {
    setAnswerKey((prev) => prev.filter((_, i) => i !== idx));
    setAcceptableDrafts((prev) => {
      const next: Record<number, string> = {};
      for (const [k, v] of Object.entries(prev)) {
        const numKey = Number(k);
        if (numKey < idx) next[numKey] = v;
        else if (numKey > idx) next[numKey - 1] = v;
      }
      return next;
    });
    setIsDirty(true);
  };

  const refreshAnswerKeyOnly = useCallback(async () => {
    const updatedDetail = await adminReadingService.getTestDetail(testId);
    setAnswerKey(
      structuredClone(updatedDetail.answerKey ?? []).sort(
        (a, b) => a.questionNumber - b.questionNumber
      )
    );
    setAcceptableDrafts({});
    setDetail((prev) =>
      prev
        ? {
            ...prev,
            answerSource: updatedDetail.answerSource,
            answerKey: updatedDetail.answerKey,
          }
        : updatedDetail
    );
  }, [testId]);

  const handleParseAnswers = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!rawAnswerPaste.trim()) {
      showToast("Vui lòng dán danh sách đáp án trước khi tách.", "warning");
      return;
    }
    setParsingAnswers(true);
    try {
      await adminReadingService.parseAnswers(testId, rawAnswerPaste.trim());
      setParseModalOpen(false);
      setRawAnswerPaste("");
      await refreshAnswerKeyOnly();
      showToast("AI đã tách và cập nhật Answer Key thành công!", "success");
    } catch (err) {
      console.error(err);
      showToast(extractApiError(err, "Tách đáp án bằng AI thất bại."), "error");
    } finally {
      setParsingAnswers(false);
    }
  };

  const handleGenerateAnswersWithAi = async () => {
    setGeneratingAnswers(true);
    try {
      await adminReadingService.generateAnswersWithAi(testId);
      setGenerateConfirmOpen(false);
      await refreshAnswerKeyOnly();
      showToast("AI đã giải đáp án kèm trích dẫn & giải thích tiếng Việt!", "success");
    } catch (err) {
      console.error(err);
      showToast(extractApiError(err, "Nhờ AI giải đáp án thất bại."), "error");
    } finally {
      setGeneratingAnswers(false);
    }
  };

  // --- Sessions Helpers ---
  const handleConfirmDeleteSession = async () => {
    if (!sessionToDelete) return;
    setDeletingSession(true);
    try {
      await adminReadingService.deleteSession(sessionToDelete.sessionId);
      setSessionToDelete(null);
      showToast("Đã xóa phiên làm bài.", "success");
      fetchSessions();
    } catch (err) {
      console.error(err);
      showToast("Không thể xóa phiên làm bài.", "error");
    } finally {
      setDeletingSession(false);
    }
  };

  const currentPassage = passages[activePassageIdx] ?? null;
  const answerBadge = detail ? formatAnswerSourceLabel(detail.answerSource) : null;

  const tabs: {
    id: AdminReadingDetailTab;
    label: string;
    icon: typeof Settings2;
    count?: number;
  }[] = useMemo(
    () => [
      { id: "metadata", label: "Metadata", icon: Settings2 },
      { id: "passages", label: "Passages", icon: BookOpen, count: passages.length },
      { id: "questions", label: "Question Groups", icon: HelpCircle, count: questionGroups.length },
      { id: "answers", label: "Answer Key", icon: KeyRound, count: answerKey.length },
      {
        id: "sessions",
        label: "Sessions",
        icon: Users,
        count: sessionsPage?.totalElements,
      },
    ],
    [passages.length, questionGroups.length, answerKey.length, sessionsPage?.totalElements]
  );

  if (loading) {
    return (
      <div className="space-y-4">
        <div className="h-6 w-40 animate-pulse rounded bg-slate-200 dark:bg-slate-800" />
        <div className="h-24 animate-pulse rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900" />
        <div className="h-96 animate-pulse rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900" />
      </div>
    );
  }

  if (loadError || !detail) {
    return (
      <div className="rounded-2xl border border-rose-200 bg-white p-8 text-center dark:border-rose-900/70 dark:bg-slate-900">
        <AlertCircle className="mx-auto mb-3 h-10 w-10 text-rose-500" aria-hidden="true" />
        <h2 className="text-lg font-bold text-slate-900 dark:text-white">
          Không thể tải đề IELTS Reading
        </h2>
        <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
          {loadError || "Đề thi không tồn tại hoặc đã bị xóa."}
        </p>
        <div className="mt-5 flex items-center justify-center gap-3">
          <Link href="/admin/reading">
            <Button variant="outline">Quay lại danh sách</Button>
          </Link>
          <Button variant="primary" onClick={fetchTestDetail}>
            Thử lại
          </Button>
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-5">
      {toast && (
        <FloatingToast
          message={toast.message}
          variant={toast.variant}
          onClose={() => setToast(null)}
        />
      )}

      {/* Breadcrumb & Header */}
      <div className="space-y-3">
        <nav aria-label="Breadcrumb" className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
          <Link
            href="/admin/reading"
            onClick={(e) => {
              if (isDirty) {
                e.preventDefault();
                setLeaveConfirmOpen(true);
              }
            }}
            className="inline-flex items-center gap-1 font-semibold text-emerald-700 transition-colors hover:underline dark:text-emerald-400"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
            Quản lý đề Reading
          </Link>
          <span>/</span>
          <span className="truncate text-slate-700 dark:text-slate-300">{detail.title}</span>
        </nav>

        <div className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-xs lg:flex-row lg:items-center lg:justify-between dark:border-slate-800 dark:bg-slate-900">
          <div className="min-w-0 space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="truncate text-xl font-bold tracking-tight text-slate-900 dark:text-white">
                {title || detail.title}
              </h1>
              {isDirty && (
                <span className="inline-flex items-center rounded-full border border-amber-200 bg-amber-50 px-2.5 py-0.5 text-[11px] font-semibold text-amber-700 dark:border-amber-800 dark:bg-amber-950/50 dark:text-amber-300">
                  Chưa lưu thay đổi
                </span>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
              <span>{passages.length} passages</span>
              <span>•</span>
              <span>{detail.totalQuestions} câu hỏi</span>
              <span>•</span>
              <span>{recommendedTimeMinutes} phút</span>
              {answerBadge && (
                <>
                  <span>•</span>
                  <span className="font-semibold text-slate-700 dark:text-slate-300">
                    Đáp án: {answerBadge.label}
                  </span>
                </>
              )}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {/* Quick Visibility Pill */}
            <button
              type="button"
              disabled={saving || quickBusy}
              onClick={handleQuickVisibilityToggle}
              title="Nhấn để chuyển nhanh giữa PUBLIC và PRIVATE"
              className={`inline-flex cursor-pointer items-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:opacity-50 ${
                visibility === "PUBLIC"
                  ? "border-emerald-200 bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:border-emerald-800 dark:bg-emerald-950/50 dark:text-emerald-300"
                  : "border-slate-300 bg-slate-100 text-slate-700 hover:bg-slate-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
              }`}
            >
              {visibility === "PUBLIC" ? (
                <Globe className="h-3.5 w-3.5" aria-hidden="true" />
              ) : (
                <Lock className="h-3.5 w-3.5" aria-hidden="true" />
              )}
              {visibility}
            </button>

            {/* Quick Status Pill */}
            <button
              type="button"
              disabled={saving || quickBusy}
              onClick={handleQuickStatusToggle}
              title="Nhấn để chuyển nhanh giữa READY và PENDING_REVIEW"
              className={`inline-flex cursor-pointer items-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:opacity-50 ${
                status === "READY"
                  ? "border-emerald-200 bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:border-emerald-800 dark:bg-emerald-950/50 dark:text-emerald-300"
                  : "border-amber-200 bg-amber-50 text-amber-700 hover:bg-amber-100 dark:border-amber-800 dark:bg-amber-950/50 dark:text-amber-300"
              }`}
            >
              {status === "READY" ? (
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
              ) : (
                <Clock className="h-3.5 w-3.5" aria-hidden="true" />
              )}
              {status === "READY" ? "READY" : "PENDING_REVIEW"}
            </button>

            {/* Save Button */}
            <Button
              variant="primary"
              onClick={handleSave}
              isLoading={saving}
              disabled={!isDirty || saving || quickBusy}
              leftIcon={<Save className="h-4 w-4" aria-hidden="true" />}
            >
              Lưu thay đổi
            </Button>
          </div>
        </div>
      </div>

      {/* 5 Tabs Bar */}
      <div
        role="tablist"
        aria-label="Các mục chỉnh sửa đề Reading"
        className="flex gap-1.5 overflow-x-auto rounded-2xl border border-slate-200 bg-white p-1.5 shadow-xs dark:border-slate-800 dark:bg-slate-900"
      >
        {tabs.map((tab) => {
          const Icon = tab.icon;
          const isActive = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={isActive}
              onClick={() => setActiveTab(tab.id)}
              className={`inline-flex shrink-0 cursor-pointer items-center gap-2 rounded-xl px-4 py-2 text-sm font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
                isActive
                  ? "bg-emerald-600 text-white shadow-xs"
                  : "text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-200"
              }`}
            >
              <Icon className="h-4 w-4" aria-hidden="true" />
              <span>{tab.label}</span>
              {typeof tab.count === "number" && (
                <span
                  className={`rounded-full px-1.5 py-0.5 text-[11px] font-bold tabular-nums ${
                    isActive
                      ? "bg-white/20 text-white"
                      : "bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300"
                  }`}
                >
                  {tab.count}
                </span>
              )}
            </button>
          );
        })}
      </div>

      {/* TAB 1: METADATA */}
      {activeTab === "metadata" && (
        <div className="grid grid-cols-1 gap-5 lg:grid-cols-3">
          <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs lg:col-span-2 dark:border-slate-800 dark:bg-slate-900">
            <h2 className="text-base font-bold text-slate-900 dark:text-white">
              Thông tin chung & Phân loại
            </h2>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div className="sm:col-span-2">
                <label
                  htmlFor="meta-title"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Tiêu đề đề thi <span className="text-rose-500">*</span>
                </label>
                <input
                  id="meta-title"
                  type="text"
                  value={title}
                  onChange={(e) => {
                    setTitle(e.target.value);
                    setIsDirty(true);
                  }}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                />
              </div>

              <div>
                <label
                  htmlFor="meta-category"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Danh mục (Category)
                </label>
                <input
                  id="meta-category"
                  type="text"
                  list={categoryListId}
                  value={category}
                  onChange={(e) => {
                    setCategory(e.target.value);
                    setIsDirty(true);
                  }}
                  placeholder="VD: Cambridge 19, Environment..."
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                />
                <datalist id={categoryListId}>
                  {categories.map((cat) => (
                    <option key={cat} value={cat} />
                  ))}
                </datalist>
              </div>

              <div>
                <label
                  htmlFor="meta-cefr"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Trình độ CEFR
                </label>
                <select
                  id="meta-cefr"
                  value={cefrLevel}
                  onChange={(e) => {
                    setCefrLevel(e.target.value);
                    setIsDirty(true);
                  }}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                >
                  <option value="">-- Chưa gắn --</option>
                  {CEFR_LEVELS.map((lvl) => (
                    <option key={lvl} value={lvl}>
                      {lvl}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label
                  htmlFor="meta-type"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Loại đề
                </label>
                <select
                  id="meta-type"
                  value={testType}
                  onChange={(e) => {
                    setTestType(e.target.value as ReadingTestType);
                    setIsDirty(true);
                  }}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                >
                  <option value="ACADEMIC">IELTS Academic</option>
                  <option value="GENERAL_TRAINING">IELTS General Training</option>
                </select>
              </div>

              <div>
                <label
                  htmlFor="meta-time"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Thời gian khuyến nghị (phút)
                </label>
                <input
                  id="meta-time"
                  type="number"
                  min={5}
                  max={180}
                  value={recommendedTimeMinutes}
                  onChange={(e) => {
                    setRecommendedTimeMinutes(Number(e.target.value));
                    setIsDirty(true);
                  }}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                />
              </div>

              <div>
                <label
                  htmlFor="meta-visibility"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Hiển thị (Visibility)
                </label>
                <select
                  id="meta-visibility"
                  value={visibility}
                  onChange={(e) => {
                    setVisibility(e.target.value as ReadingTestVisibility);
                    setIsDirty(true);
                  }}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                >
                  <option value="PUBLIC">PUBLIC (Công khai trên Reading Hub)</option>
                  <option value="PRIVATE">PRIVATE (Chỉ nội bộ / chủ sở hữu)</option>
                </select>
              </div>

              <div>
                <label
                  htmlFor="meta-status"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Trạng thái duyệt (Status)
                </label>
                <select
                  id="meta-status"
                  value={status}
                  onChange={(e) => {
                    setStatus(e.target.value as ReadingTestStatus);
                    setIsDirty(true);
                  }}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                >
                  <option value="READY">READY (Sẵn sàng làm bài)</option>
                  <option value="PENDING_REVIEW">PENDING_REVIEW (Chờ kiểm duyệt)</option>
                </select>
              </div>
            </div>
          </div>

          {/* System Info Card */}
          <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs dark:border-slate-800 dark:bg-slate-900">
            <h2 className="text-base font-bold text-slate-900 dark:text-white">
              Thông tin kỹ thuật
            </h2>
            <dl className="space-y-3 text-xs">
              <div className="flex items-center justify-between border-b border-slate-100 pb-2 dark:border-slate-800">
                <dt className="text-slate-500 dark:text-slate-400">Test ID</dt>
                <dd className="max-w-[180px] truncate font-mono text-slate-800 dark:text-slate-200">
                  {detail.id}
                </dd>
              </div>
              <div className="flex items-center justify-between border-b border-slate-100 pb-2 dark:border-slate-800">
                <dt className="text-slate-500 dark:text-slate-400">Nguồn tạo</dt>
                <dd className="font-semibold text-slate-800 dark:text-slate-200">
                  {detail.sourceType}
                </dd>
              </div>
              {detail.sourceFileName && (
                <div className="flex items-center justify-between border-b border-slate-100 pb-2 dark:border-slate-800">
                  <dt className="text-slate-500 dark:text-slate-400">File gốc</dt>
                  <dd className="max-w-[180px] truncate font-medium text-slate-800 dark:text-slate-200">
                    {detail.sourceFileName}
                  </dd>
                </div>
              )}
              <div className="flex items-center justify-between border-b border-slate-100 pb-2 dark:border-slate-800">
                <dt className="text-slate-500 dark:text-slate-400">Số đoạn đọc (Passages)</dt>
                <dd className="font-semibold text-slate-800 dark:text-slate-200">
                  {passages.length}
                </dd>
              </div>
              <div className="flex items-center justify-between border-b border-slate-100 pb-2 dark:border-slate-800">
                <dt className="text-slate-500 dark:text-slate-400">Số nhóm câu hỏi</dt>
                <dd className="font-semibold text-slate-800 dark:text-slate-200">
                  {questionGroups.length}
                </dd>
              </div>
              <div className="flex items-center justify-between border-b border-slate-100 pb-2 dark:border-slate-800">
                <dt className="text-slate-500 dark:text-slate-400">Nguồn đáp án</dt>
                <dd className="font-semibold text-slate-800 dark:text-slate-200">
                  {answerBadge?.label ?? detail.answerSource}
                </dd>
              </div>
              <div className="flex items-center justify-between">
                <dt className="text-slate-500 dark:text-slate-400">Ngày tạo</dt>
                <dd className="font-medium text-slate-800 dark:text-slate-200">
                  {formatDateTimeVi(detail.createdAt)}
                </dd>
              </div>
            </dl>
          </div>
        </div>
      )}

      {/* TAB 2: PASSAGES */}
      {activeTab === "passages" && (
        <div className="space-y-4">
          {/* Passage Switcher */}
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs dark:border-slate-800 dark:bg-slate-900">
            <div className="flex flex-wrap items-center gap-2">
              {passages.map((p, idx) => (
                <button
                  key={`${p.passageNumber}-${idx}`}
                  type="button"
                  onClick={() => setActivePassageIdx(idx)}
                  className={`cursor-pointer rounded-xl px-3.5 py-2 text-xs font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
                    activePassageIdx === idx
                      ? "bg-emerald-600 text-white shadow-xs"
                      : "border border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-300"
                  }`}
                >
                  Passage {p.passageNumber} ({p.paragraphs.length} đoạn)
                </button>
              ))}
            </div>
          </div>

          {currentPassage ? (
            <div className="space-y-5 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs dark:border-slate-800 dark:bg-slate-900">
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <div>
                  <label
                    htmlFor="passage-title"
                    className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                  >
                    Tiêu đề Passage {currentPassage.passageNumber}
                  </label>
                  <input
                    id="passage-title"
                    type="text"
                    value={currentPassage.title}
                    onChange={(e) => updatePassageField(activePassageIdx, "title", e.target.value)}
                    className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                  />
                </div>
                <div>
                  <label
                    htmlFor="passage-subtitle"
                    className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                  >
                    Phụ đề (Subtitle)
                  </label>
                  <input
                    id="passage-subtitle"
                    type="text"
                    value={currentPassage.subtitle ?? ""}
                    onChange={(e) =>
                      updatePassageField(activePassageIdx, "subtitle", e.target.value)
                    }
                    placeholder="Tùy chọn..."
                    className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                  />
                </div>
              </div>

              <div className="space-y-3">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    Các đoạn văn ({currentPassage.paragraphs.length})
                  </h3>
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => addParagraph(activePassageIdx)}
                    leftIcon={<Plus className="h-3.5 w-3.5" aria-hidden="true" />}
                    className="dark:border-slate-700 dark:text-slate-200"
                  >
                    Thêm đoạn văn
                  </Button>
                </div>

                {currentPassage.paragraphs.map((para, pIdx) => (
                  <div
                    key={para.id || pIdx}
                    className="rounded-xl border border-slate-200 bg-slate-50/50 p-4 dark:border-slate-800 dark:bg-slate-800/40"
                  >
                    <div className="mb-2 flex items-center justify-between gap-3">
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                          Nhãn đoạn:
                        </span>
                        <input
                          type="text"
                          value={para.label ?? ""}
                          onChange={(e) =>
                            updateParagraph(activePassageIdx, pIdx, "label", e.target.value)
                          }
                          placeholder="A, B..."
                          aria-label={`Nhãn đoạn ${pIdx + 1}`}
                          className="w-20 rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs font-semibold text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                        />
                        <span className="font-mono text-[11px] text-slate-400">ID: {para.id}</span>
                      </div>

                      <button
                        type="button"
                        onClick={() => removeParagraph(activePassageIdx, pIdx)}
                        aria-label={`Xóa đoạn ${para.label || pIdx + 1}`}
                        className="cursor-pointer rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-rose-50 hover:text-rose-600 dark:hover:bg-rose-950/50 dark:hover:text-rose-400"
                      >
                        <Trash2 className="h-4 w-4" aria-hidden="true" />
                      </button>
                    </div>

                    <textarea
                      rows={4}
                      value={para.text}
                      onChange={(e) =>
                        updateParagraph(activePassageIdx, pIdx, "text", e.target.value)
                      }
                      aria-label={`Nội dung đoạn ${para.label || pIdx + 1}`}
                      className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm leading-relaxed text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                    />
                  </div>
                ))}
              </div>
            </div>
          ) : (
            <div className="rounded-2xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
              Chưa có Passage nào trong đề này.
            </div>
          )}
        </div>
      )}

      {/* TAB 3: QUESTION GROUPS */}
      {activeTab === "questions" && (
        <div className="space-y-4">
          {questionGroups.length === 0 ? (
            <div className="rounded-2xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
              Chưa có nhóm câu hỏi nào trong đề này.
            </div>
          ) : (
            questionGroups.map((group, gIdx) => (
              <div
                key={group.groupId || gIdx}
                className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-xs dark:border-slate-800 dark:bg-slate-900"
              >
                <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3 dark:border-slate-800">
                  <div className="flex items-center gap-2">
                    <span className="inline-flex items-center rounded-lg bg-emerald-50 px-2.5 py-1 text-xs font-bold text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
                      Câu {group.startQuestion} – {group.endQuestion}
                    </span>
                    <span className="text-sm font-semibold text-slate-900 dark:text-white">
                      {formatQuestionTypeLabel(group.questionType)}
                    </span>
                  </div>
                  <span className="text-xs text-slate-500 dark:text-slate-400">
                    Passage {group.passageNumber} • {group.questions.length} câu
                  </span>
                </div>

                {/* Group Settings */}
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
                  <div className="sm:col-span-2">
                    <label
                      htmlFor={`group-${gIdx}-type`}
                      className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                    >
                      Loại câu hỏi
                    </label>
                    <select
                      id={`group-${gIdx}-type`}
                      value={group.questionType}
                      onChange={(e) =>
                        updateGroupField(
                          gIdx,
                          "questionType",
                          e.target.value as ReadingQuestionType
                        )
                      }
                      className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs font-medium text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                    >
                      {QUESTION_TYPES.map((qt) => (
                        <option key={qt} value={qt}>
                          {QUESTION_TYPE_LABELS[qt]} ({qt})
                        </option>
                      ))}
                    </select>
                  </div>

                  <div>
                    <label
                      htmlFor={`group-${gIdx}-passage`}
                      className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                    >
                      Passage số
                    </label>
                    <input
                      id={`group-${gIdx}-passage`}
                      type="number"
                      min={1}
                      value={group.passageNumber}
                      onChange={(e) =>
                        updateGroupField(gIdx, "passageNumber", Number(e.target.value) || 1)
                      }
                      className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                    />
                  </div>

                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <label
                        htmlFor={`group-${gIdx}-start`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Từ câu
                      </label>
                      <input
                        id={`group-${gIdx}-start`}
                        type="number"
                        min={1}
                        value={group.startQuestion}
                        onChange={(e) =>
                          updateGroupField(gIdx, "startQuestion", Number(e.target.value) || 1)
                        }
                        className="w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900 focus:border-emerald-500 focus:outline-none dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                      />
                    </div>
                    <div>
                      <label
                        htmlFor={`group-${gIdx}-end`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Đến câu
                      </label>
                      <input
                        id={`group-${gIdx}-end`}
                        type="number"
                        min={1}
                        value={group.endQuestion}
                        onChange={(e) =>
                          updateGroupField(gIdx, "endQuestion", Number(e.target.value) || 1)
                        }
                        className="w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-900 focus:border-emerald-500 focus:outline-none dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                      />
                    </div>
                  </div>
                </div>

                <div>
                  <label
                    htmlFor={`group-${gIdx}-instruction`}
                    className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                  >
                    Hướng dẫn nhóm câu hỏi (Instruction)
                  </label>
                  <textarea
                    id={`group-${gIdx}-instruction`}
                    rows={2}
                    value={group.instruction}
                    onChange={(e) => updateGroupField(gIdx, "instruction", e.target.value)}
                    className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                  />
                </div>

                {/* Shared Options (if present or for Matching / Word Bank) */}
                {(group.sharedOptions?.length > 0 ||
                  group.questionType.startsWith("MATCHING_") ||
                  group.questionType === "SUMMARY_COMPLETION_WORD_BANK") && (
                  <div className="space-y-2 rounded-xl border border-slate-200 bg-slate-50/70 p-3.5 dark:border-slate-800 dark:bg-slate-800/40">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                        Lựa chọn dùng chung (Shared Options / Word Bank)
                      </span>
                      <button
                        type="button"
                        onClick={() => addSharedOption(gIdx)}
                        className="inline-flex cursor-pointer items-center gap-1 rounded-lg px-2 py-1 text-xs font-semibold text-emerald-700 hover:bg-emerald-50 dark:text-emerald-400 dark:hover:bg-emerald-950/40"
                      >
                        <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                        Thêm lựa chọn
                      </button>
                    </div>
                    <div className="space-y-1.5">
                      {(group.sharedOptions ?? []).map((opt, optIdx) => (
                        <div key={optIdx} className="flex items-center gap-2">
                          <input
                            type="text"
                            value={opt.key}
                            onChange={(e) =>
                              updateSharedOption(gIdx, optIdx, "key", e.target.value)
                            }
                            aria-label="Mã lựa chọn"
                            className="w-16 rounded-lg border border-slate-300 bg-white px-2 py-1.5 text-xs font-bold text-slate-900 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                          />
                          <input
                            type="text"
                            value={opt.text}
                            onChange={(e) =>
                              updateSharedOption(gIdx, optIdx, "text", e.target.value)
                            }
                            aria-label="Nội dung lựa chọn"
                            className="flex-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                          />
                          <button
                            type="button"
                            onClick={() => removeSharedOption(gIdx, optIdx)}
                            aria-label="Xóa lựa chọn"
                            className="cursor-pointer rounded-lg p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-600 dark:hover:bg-rose-950/40"
                          >
                            <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                          </button>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                {/* Individual Questions */}
                <div className="space-y-2.5">
                  <h4 className="text-xs font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400">
                    Danh sách câu hỏi ({group.questions.length})
                  </h4>
                  {group.questions.map((q, qIdx) => (
                    <div
                      key={qIdx}
                      className="rounded-xl border border-slate-200 bg-slate-50/40 p-3.5 dark:border-slate-800 dark:bg-slate-800/30"
                    >
                      <div className="flex flex-col gap-2 sm:flex-row sm:items-start">
                        <div className="flex items-center gap-1.5">
                          <span className="text-xs font-semibold text-slate-500">Q</span>
                          <input
                            type="number"
                            min={1}
                            value={q.questionNumber}
                            onChange={(e) =>
                              updateQuestionField(
                                gIdx,
                                qIdx,
                                "questionNumber",
                                Number(e.target.value) || 1
                              )
                            }
                            aria-label="Số thứ tự câu hỏi"
                            className="w-16 rounded-lg border border-slate-300 bg-white px-2 py-1.5 text-xs font-bold text-slate-900 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                          />
                        </div>
                        <textarea
                          rows={2}
                          value={q.prompt}
                          onChange={(e) =>
                            updateQuestionField(gIdx, qIdx, "prompt", e.target.value)
                          }
                          aria-label={`Nội dung câu hỏi ${q.questionNumber}`}
                          className="flex-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                        />
                      </div>

                      {/* Options if any */}
                      {(q.options?.length > 0 ||
                        group.questionType.startsWith("MULTIPLE_CHOICE")) && (
                        <div className="mt-2.5 space-y-1.5 pl-0 sm:pl-20">
                          {(q.options ?? []).map((opt, optIdx) => (
                            <div key={optIdx} className="flex items-center gap-2">
                              <input
                                type="text"
                                value={opt.key}
                                onChange={(e) =>
                                  updateQuestionOption(gIdx, qIdx, optIdx, "key", e.target.value)
                                }
                                aria-label="Ký hiệu phương án"
                                className="w-14 rounded-lg border border-slate-300 bg-white px-2 py-1 text-xs font-bold text-slate-900 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                              />
                              <input
                                type="text"
                                value={opt.text}
                                onChange={(e) =>
                                  updateQuestionOption(gIdx, qIdx, optIdx, "text", e.target.value)
                                }
                                aria-label="Nội dung phương án"
                                className="flex-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs text-slate-900 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
                              />
                              <button
                                type="button"
                                onClick={() => removeQuestionOption(gIdx, qIdx, optIdx)}
                                aria-label="Xóa phương án"
                                className="cursor-pointer rounded-md p-1 text-slate-400 hover:bg-rose-50 hover:text-rose-600 dark:hover:bg-rose-950/40"
                              >
                                <X className="h-3.5 w-3.5" aria-hidden="true" />
                              </button>
                            </div>
                          ))}
                          <button
                            type="button"
                            onClick={() => addQuestionOption(gIdx, qIdx)}
                            className="inline-flex cursor-pointer items-center gap-1 text-xs font-semibold text-emerald-700 hover:underline dark:text-emerald-400"
                          >
                            <Plus className="h-3 w-3" aria-hidden="true" /> Thêm phương án
                          </button>
                        </div>
                      )}
                    </div>
                  ))}
                </div>
              </div>
            ))
          )}
        </div>
      )}

      {/* TAB 4: ANSWER KEY */}
      {activeTab === "answers" && (
        <div className="space-y-4">
          {/* AI Helper Bar */}
          <div className="flex flex-col gap-3 rounded-2xl border border-emerald-200 bg-emerald-50/60 p-4 sm:flex-row sm:items-center sm:justify-between dark:border-emerald-900/60 dark:bg-emerald-950/30">
            <div>
              <h2 className="text-sm font-bold text-emerald-950 dark:text-emerald-200">
                Công cụ AI hỗ trợ Answer Key
              </h2>
              <p className="mt-0.5 text-xs text-emerald-800/80 dark:text-emerald-300/80">
                Dán bảng đáp án thô để AI tự tách vào từng câu, hoặc nhờ AI đọc bài và giải toàn bộ đáp án kèm giải thích tiếng Việt.
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <Button
                size="sm"
                variant="outline"
                onClick={() => setParseModalOpen(true)}
                disabled={parsingAnswers || generatingAnswers}
                className="border-emerald-300 bg-white text-emerald-800 hover:bg-emerald-50 dark:border-emerald-700 dark:bg-slate-900 dark:text-emerald-300"
                leftIcon={<ClipboardPaste className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Dán đáp án để AI tách
              </Button>
              <Button
                size="sm"
                variant="primary"
                isLoading={generatingAnswers}
                disabled={parsingAnswers || generatingAnswers}
                onClick={() => setGenerateConfirmOpen(true)}
                leftIcon={<Sparkles className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Nhờ AI giải đáp án
              </Button>
              <Button
                size="sm"
                variant="outline"
                onClick={addAnswerItem}
                className="bg-white dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                leftIcon={<Plus className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                Thêm câu
              </Button>
            </div>
          </div>

          {/* Answer Key List */}
          {answerKey.length === 0 ? (
            <div className="rounded-2xl border border-slate-200 bg-white p-10 text-center dark:border-slate-800 dark:bg-slate-900">
              <KeyRound
                className="mx-auto mb-3 h-10 w-10 text-slate-300 dark:text-slate-600"
                aria-hidden="true"
              />
              <p className="text-sm font-semibold text-slate-800 dark:text-slate-200">
                Đề thi này chưa có Answer Key
              </p>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                Hãy dán bảng đáp án để AI tách, nhờ AI giải tự động, hoặc thêm từng câu thủ công.
              </p>
            </div>
          ) : (
            <div className="space-y-3">
              {answerKey.map((ans, idx) => (
                <div
                  key={`${ans.questionNumber}-${idx}`}
                  className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs dark:border-slate-800 dark:bg-slate-900"
                >
                  <div className="mb-3 flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className="inline-flex items-center rounded-lg bg-slate-900 px-2.5 py-1 text-xs font-bold text-white dark:bg-slate-700">
                        Câu {ans.questionNumber}
                      </span>
                      {ans.aiGenerated && (
                        <span className="inline-flex items-center gap-1 rounded-full border border-amber-200 bg-amber-50 px-2 py-0.5 text-[11px] font-semibold text-amber-700 dark:border-amber-800/70 dark:bg-amber-950/50 dark:text-amber-300">
                          <Sparkles className="h-3 w-3" aria-hidden="true" />
                          AI gợi ý
                        </span>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => removeAnswerItem(idx)}
                      aria-label={`Xóa đáp án câu ${ans.questionNumber}`}
                      className="cursor-pointer rounded-lg p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-600 dark:hover:bg-rose-950/40"
                    >
                      <Trash2 className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </div>

                  <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
                    <div>
                      <label
                        htmlFor={`answer-${idx}-correct`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Đáp án chính xác
                      </label>
                      <input
                        id={`answer-${idx}-correct`}
                        type="text"
                        value={ans.correctAnswer}
                        onChange={(e) => updateAnswerItem(idx, "correctAnswer", e.target.value)}
                        className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-emerald-700 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-emerald-300"
                      />
                    </div>

                    <div>
                      <label
                        htmlFor={`answer-${idx}-acceptable`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Biến thể chấp nhận (phân cách bằng dấu phẩy)
                      </label>
                      <input
                        id={`answer-${idx}-acceptable`}
                        type="text"
                        value={
                          acceptableDrafts[idx] ?? (ans.acceptableAnswers ?? []).join(", ")
                        }
                        onChange={(e) => {
                          const raw = e.target.value;
                          setAcceptableDrafts((prev) => ({ ...prev, [idx]: raw }));
                          setIsDirty(true);
                        }}
                        onBlur={() => {
                          const raw = acceptableDrafts[idx];
                          if (raw !== undefined) {
                            updateAnswerItem(idx, "acceptableAnswers", parseAcceptableAnswers(raw));
                            setAcceptableDrafts((prev) => {
                              const next = { ...prev };
                              delete next[idx];
                              return next;
                            });
                          }
                        }}
                        placeholder="VD: T, true"
                        className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                      />
                    </div>

                    <div>
                      <label
                        htmlFor={`answer-${idx}-paragraph`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Đoạn chứa dẫn chứng (Paragraph ID)
                      </label>
                      <input
                        id={`answer-${idx}-paragraph`}
                        type="text"
                        value={ans.evidenceParagraphId ?? ""}
                        onChange={(e) =>
                          updateAnswerItem(idx, "evidenceParagraphId", e.target.value)
                        }
                        placeholder="VD: p1-b"
                        className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                      />
                    </div>

                    <div className="md:col-span-3">
                      <label
                        htmlFor={`answer-${idx}-quote`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Trích dẫn dẫn chứng (Evidence Quote)
                      </label>
                      <input
                        id={`answer-${idx}-quote`}
                        type="text"
                        value={ans.evidenceQuote ?? ""}
                        onChange={(e) => updateAnswerItem(idx, "evidenceQuote", e.target.value)}
                        placeholder="Câu trích nguyên văn từ bài đọc..."
                        className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                      />
                    </div>

                    <div className="md:col-span-3">
                      <label
                        htmlFor={`answer-${idx}-explanation`}
                        className="mb-1 block text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400"
                      >
                        Giải thích tiếng Việt
                      </label>
                      <textarea
                        id={`answer-${idx}-explanation`}
                        rows={2}
                        value={ans.explanationVn ?? ""}
                        onChange={(e) => updateAnswerItem(idx, "explanationVn", e.target.value)}
                        placeholder="Giải thích chi tiết vì sao chọn đáp án này..."
                        className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                      />
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* TAB 5: SESSIONS */}
      {activeTab === "sessions" && (
        <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs dark:border-slate-800 dark:bg-slate-900">
          {/* Toolbar */}
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 p-4 dark:border-slate-800">
            <div className="flex flex-wrap items-center gap-1.5">
              {(
                [
                  { value: "", label: "Tất cả" },
                  { value: "IN_PROGRESS", label: "Đang làm (IN_PROGRESS)" },
                  { value: "SUBMITTED", label: "Đã nộp (SUBMITTED)" },
                  { value: "ABANDONED", label: "Bỏ dở" },
                ] as { value: ReadingSessionStatus | ""; label: string }[]
              ).map((opt) => (
                <button
                  key={opt.label}
                  type="button"
                  aria-pressed={sessionStatusFilter === opt.value}
                  onClick={() => {
                    setSessionStatusFilter(opt.value);
                    setSessionPageNum(0);
                  }}
                  className={`cursor-pointer rounded-xl px-3 py-1.5 text-xs font-semibold transition-colors ${
                    sessionStatusFilter === opt.value
                      ? "bg-emerald-600 text-white shadow-xs"
                      : "border border-slate-200 bg-slate-50 text-slate-600 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-300"
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>

            <Button
              size="sm"
              variant="outline"
              onClick={fetchSessions}
              disabled={sessionsLoading}
              className="dark:border-slate-700 dark:text-slate-200"
            >
              <RotateCcw
                className={`h-3.5 w-3.5 ${sessionsLoading ? "animate-spin" : ""}`}
                aria-hidden="true"
              />
              Làm mới
            </Button>
          </div>

          {/* Sessions Table */}
          <div
            className="overflow-x-auto"
            tabIndex={0}
            role="region"
            aria-label="Danh sách lượt làm bài"
          >
            <table className="w-full min-w-[860px] border-collapse text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-slate-800/60 dark:text-slate-400">
                <tr>
                  <th scope="col" className="px-4 py-3">
                    Học viên
                  </th>
                  <th scope="col" className="px-3 py-3">
                    Chế độ
                  </th>
                  <th scope="col" className="px-3 py-3">
                    Trạng thái
                  </th>
                  <th scope="col" className="px-3 py-3">
                    Tiến độ / Điểm số
                  </th>
                  <th scope="col" className="px-3 py-3">
                    Thời gian làm
                  </th>
                  <th scope="col" className="px-3 py-3">
                    Thời điểm
                  </th>
                  <th scope="col" className="px-4 py-3 text-right">
                    Thao tác
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800/80">
                {sessionsLoading ? (
                  <tr>
                    <td colSpan={7} className="px-4 py-12 text-center text-sm text-slate-500">
                      <Loader2
                        className="mx-auto mb-2 h-5 w-5 animate-spin text-emerald-600"
                        aria-hidden="true"
                      />
                      Đang tải lượt làm bài...
                    </td>
                  </tr>
                ) : !sessionsPage?.content?.length ? (
                  <tr>
                    <td colSpan={7} className="px-4 py-12 text-center text-sm text-slate-500 dark:text-slate-400">
                      Chưa có lượt làm bài nào cho đề này.
                    </td>
                  </tr>
                ) : (
                  sessionsPage.content.map((sess) => {
                    const statusStyle = getSessionStatusStyle(sess.status);
                    return (
                      <tr
                        key={sess.sessionId}
                        className="hover:bg-slate-50/80 dark:hover:bg-slate-800/40"
                      >
                        <td className="px-4 py-3">
                          <p className="font-semibold text-slate-900 dark:text-white">
                            {sess.userName || "Khách (Guest)"}
                          </p>
                          {sess.userEmail && (
                            <p className="text-xs text-slate-500 dark:text-slate-400">
                              {sess.userEmail}
                            </p>
                          )}
                        </td>

                        <td className="whitespace-nowrap px-3 py-3 text-xs">
                          <span className="font-semibold text-slate-700 dark:text-slate-300">
                            {sess.mode}
                          </span>
                          <p className="text-[11px] text-slate-500 dark:text-slate-400">
                            {sess.timerMode}
                          </p>
                        </td>

                        <td className="whitespace-nowrap px-3 py-3">
                          <span
                            className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-[11px] font-semibold ${statusStyle.className}`}
                          >
                            {statusStyle.label}
                          </span>
                        </td>

                        <td className="whitespace-nowrap px-3 py-3 text-xs">
                          {sess.status === "SUBMITTED" ? (
                            <div>
                              <span className="font-bold text-emerald-700 dark:text-emerald-400">
                                {sess.correctCount ?? 0}/{sess.totalQuestions ?? 0} câu
                              </span>
                              {typeof sess.accuracyPercent === "number" && (
                                <span className="ml-1.5 text-slate-500 dark:text-slate-400">
                                  ({Math.round(sess.accuracyPercent)}%)
                                </span>
                              )}
                              {typeof sess.estimatedBand === "number" && (
                                <p className="mt-0.5 text-[11px] font-semibold text-indigo-600 dark:text-indigo-400">
                                  Band {sess.estimatedBand.toFixed(1)}
                                </p>
                              )}
                            </div>
                          ) : (
                            <span className="font-medium text-slate-700 dark:text-slate-300">
                              Đã điền {sess.answeredCount}/{sess.totalQuestions ?? detail.totalQuestions} câu
                            </span>
                          )}
                        </td>

                        <td className="whitespace-nowrap px-3 py-3 font-mono text-xs text-slate-700 dark:text-slate-300">
                          {formatClockSeconds(sess.elapsedSeconds ?? 0)}
                        </td>

                        <td className="whitespace-nowrap px-3 py-3 text-xs text-slate-500 dark:text-slate-400">
                          <p>Tạo: {formatDateTimeVi(sess.createdAt)}</p>
                          {sess.submittedAt ? (
                            <p className="text-[11px] text-emerald-600 dark:text-emerald-400">
                              Nộp: {formatDateTimeVi(sess.submittedAt)}
                            </p>
                          ) : sess.updatedAt ? (
                            <p className="text-[11px]">
                              Cập nhật: {formatDateTimeVi(sess.updatedAt)}
                            </p>
                          ) : null}
                        </td>

                        <td className="whitespace-nowrap px-4 py-3 text-right">
                          <button
                            type="button"
                            onClick={() => setSessionToDelete(sess)}
                            aria-label="Xóa phiên làm bài"
                            className="inline-flex cursor-pointer items-center gap-1 rounded-lg px-2 py-1.5 text-xs font-semibold text-rose-600 transition-colors hover:bg-rose-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 dark:text-rose-400 dark:hover:bg-rose-950/50"
                          >
                            <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                            Xóa
                          </button>
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>

          {/* Sessions Pagination */}
          {sessionsPage && sessionsPage.totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600 dark:border-slate-800 dark:text-slate-400">
              <span>
                Trang {sessionPageNum + 1} / {sessionsPage.totalPages} ({sessionsPage.totalElements}{" "}
                phiên)
              </span>
              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  disabled={sessionPageNum === 0 || sessionsLoading}
                  onClick={() => setSessionPageNum((p) => Math.max(0, p - 1))}
                  className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 font-medium text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
                >
                  <ChevronLeft className="h-3.5 w-3.5" aria-hidden="true" />
                  Trước
                </button>
                <button
                  type="button"
                  disabled={sessionPageNum >= sessionsPage.totalPages - 1 || sessionsLoading}
                  onClick={() =>
                    setSessionPageNum((p) => Math.min(sessionsPage.totalPages - 1, p + 1))
                  }
                  className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 font-medium text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
                >
                  Sau
                  <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Parse Answers Modal */}
      {parseModalOpen && (
        <div
          className="fixed inset-0 z-[90] flex items-center justify-center p-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby={parseModalTitleId}
        >
          <div
            className="absolute inset-0 bg-slate-950/60 backdrop-blur-xs"
            onClick={() => !parsingAnswers && setParseModalOpen(false)}
          />
          <form
            onSubmit={handleParseAnswers}
            className="relative z-10 w-full max-w-xl rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl dark:border-slate-800 dark:bg-slate-900"
          >
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
                  <FileText className="h-5 w-5" aria-hidden="true" />
                </div>
                <div>
                  <h2
                    id={parseModalTitleId}
                    className="text-base font-bold text-slate-900 dark:text-white"
                  >
                    Dán đáp án để AI tách tự động
                  </h2>
                  <p className="text-xs text-slate-500 dark:text-slate-400">
                    Dán bảng đáp án bất kỳ định dạng nào (VD: 1. TRUE, 2. B, 3. solar energy...).
                  </p>
                </div>
              </div>
              <button
                type="button"
                disabled={parsingAnswers}
                onClick={() => setParseModalOpen(false)}
                aria-label="Đóng"
                className="cursor-pointer rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>

            <div className="mt-4">
              <label htmlFor="raw-answer-paste" className="sr-only">
                Nội dung đáp án thô
              </label>
              <textarea
                id="raw-answer-paste"
                rows={8}
                value={rawAnswerPaste}
                onChange={(e) => setRawAnswerPaste(e.target.value)}
                disabled={parsingAnswers}
                placeholder={"1. TRUE\n2. FALSE\n3. NOT GIVEN\n4. B\n5. climate change..."}
                className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
              />
            </div>

            <div className="mt-5 flex items-center justify-end gap-2">
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={parsingAnswers}
                onClick={() => setParseModalOpen(false)}
                className="dark:border-slate-700 dark:text-slate-300"
              >
                Hủy
              </Button>
              <Button
                type="submit"
                variant="primary"
                size="sm"
                isLoading={parsingAnswers}
                leftIcon={<Sparkles className="h-3.5 w-3.5" aria-hidden="true" />}
              >
                {parsingAnswers ? "Đang tách đáp án..." : "Tách đáp án bằng AI"}
              </Button>
            </div>
          </form>
        </div>
      )}

      {/* Confirm AI Generate Answers */}
      <ConfirmationModal
        isOpen={generateConfirmOpen}
        onClose={() => !generatingAnswers && setGenerateConfirmOpen(false)}
        onConfirm={handleGenerateAnswersWithAi}
        title="Nhờ AI giải toàn bộ đáp án?"
        message="AI sẽ đọc toàn bộ bài đọc và câu hỏi để tạo đáp án, trích dẫn dẫn chứng và giải thích tiếng Việt. Đáp án hiện tại (nếu có) sẽ được cập nhật theo kết quả mới."
        confirmText="Bắt đầu giải bằng AI"
        cancelText="Hủy"
        confirmVariant="primary"
        isLoading={generatingAnswers}
      />

      {/* Confirm Delete Session */}
      <ConfirmationModal
        isOpen={Boolean(sessionToDelete)}
        onClose={() => !deletingSession && setSessionToDelete(null)}
        onConfirm={handleConfirmDeleteSession}
        title="Xóa phiên làm bài?"
        message={
          sessionToDelete
            ? `Bạn có chắc muốn xóa vĩnh viễn phiên làm bài của "${
                sessionToDelete.userName || sessionToDelete.userEmail || "học viên này"
              }"? Hành động này không thể hoàn tác.`
            : ""
        }
        confirmText="Xóa phiên"
        cancelText="Hủy"
        confirmVariant="danger"
        isLoading={deletingSession}
      />

      {/* Confirm Leave Unsaved Changes */}
      <ConfirmationModal
        isOpen={leaveConfirmOpen}
        onClose={() => setLeaveConfirmOpen(false)}
        onConfirm={() => {
          setLeaveConfirmOpen(false);
          router.push("/admin/reading");
        }}
        title="Rời trang khi chưa lưu thay đổi?"
        message="Bạn có các thay đổi chưa được lưu. Nếu rời khỏi trang này, toàn bộ chỉnh sửa chưa lưu sẽ bị mất."
        confirmText="Rời trang"
        cancelText="Ở lại"
        confirmVariant="danger"
      />
    </div>
  );
}
