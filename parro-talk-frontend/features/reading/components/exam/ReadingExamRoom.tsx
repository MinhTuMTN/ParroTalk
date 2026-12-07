"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Loader2 } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { readingService } from "../../services/readingService";
import type {
  HighlightColor,
  ReadingAnnotationDto,
  ReadingAnswerSpecDto,
  ReadingQuestionResultDto,
  ReadingSessionResponseDto,
  ReadingUiPreferencesDto,
} from "../../types/reading";
import { getContrastThemeClasses } from "../../utils/questionLabels";
import { StartReadingModal, type StartReadingTarget } from "../hub/StartReadingModal";
import { ExamBottomPalette } from "./ExamBottomPalette";
import { ExamTopBar } from "./ExamTopBar";
import { PassagePane, type EvidenceHighlightTarget } from "./PassagePane";
import { QuestionPane } from "./QuestionPane";
import {
  ReadingDictionaryPopover,
  type DictionaryQueryTarget,
} from "./ReadingDictionaryPopover";
import { ReadingResultBanner } from "./ReadingResultBanner";
import { ResizableSplitPane } from "./ResizableSplitPane";
import {
  SelectionToolbar,
  type TextSelectionAnchor,
} from "./SelectionToolbar";

interface ReadingExamRoomProps {
  sessionId: string;
}

export function ReadingExamRoom({ sessionId }: ReadingExamRoomProps) {
  const router = useRouter();
  const { isAuthenticated } = useAuth();

  const [session, setSession] = useState<ReadingSessionResponseDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [userAnswers, setUserAnswers] = useState<Record<string, string>>({});
  const [reviewFlags, setReviewFlags] = useState<number[]>([]);
  const [highlights, setHighlights] = useState<ReadingAnnotationDto[]>([]);
  const [uiPreferences, setUiPreferences] = useState<ReadingUiPreferencesDto>({
    fontSize: "standard",
    contrastTheme: "black-on-white",
    splitRatio: 0.5,
  });
  const [elapsedSeconds, setElapsedSeconds] = useState(0);

  const [activePassageNumber, setActivePassageNumber] = useState<number>(1);
  const [activeQuestion, setActiveQuestion] = useState<number>(1);
  const [savingState, setSavingState] = useState<"IDLE" | "SAVING" | "SAVED" | "ERROR">("IDLE");
  const [submitting, setSubmitting] = useState(false);

  const [selectionAnchor, setSelectionAnchor] = useState<TextSelectionAnchor | null>(null);
  const [dictionaryTarget, setDictionaryTarget] = useState<DictionaryQueryTarget | null>(null);
  const [activeEvidence, setActiveEvidence] = useState<EvidenceHighlightTarget | null>(null);
  const [filterWrongOnly, setFilterWrongOnly] = useState(false);
  const [retakeTarget, setRetakeTarget] = useState<StartReadingTarget | null>(null);
  const [mobilePane, setMobilePane] = useState<"PASSAGE" | "QUESTIONS">("PASSAGE");

  const dirtyRef = useRef(false);
  const autoSubmittedRef = useRef(false);
  const latestPayloadRef = useRef({
    userAnswers,
    reviewFlags,
    highlights,
    uiPreferences,
    elapsedSeconds,
  });

  latestPayloadRef.current = {
    userAnswers,
    reviewFlags,
    highlights,
    uiPreferences,
    elapsedSeconds,
  };

  useEffect(() => {
    setLoading(true);
    setLoadError(null);
    readingService
      .getSession(sessionId)
      .then((res) => {
        setSession(res);
        setUserAnswers(res.userAnswers ?? {});
        setReviewFlags(res.reviewFlags ?? []);
        setHighlights(res.highlights ?? []);
        setUiPreferences(
          res.uiPreferences ?? {
            fontSize: "standard",
            contrastTheme: "black-on-white",
            splitRatio: 0.5,
          }
        );
        setElapsedSeconds(res.elapsedSeconds ?? 0);
        const firstP = res.passages[0]?.passageNumber ?? 1;
        setActivePassageNumber(firstP);
        const firstQ = res.questionGroups[0]?.questions[0]?.questionNumber ?? 1;
        setActiveQuestion(firstQ);
      })
      .catch(() => setLoadError("Không tìm thấy phiên luyện đọc hoặc bạn không có quyền truy cập."))
      .finally(() => setLoading(false));
  }, [sessionId]);

  const handleSubmit = useCallback(async () => {
    if (!session || session.status === "SUBMITTED" || submitting) return;
    setSubmitting(true);
    try {
      const updated = await readingService.submitSession(session.sessionId, {
        ...latestPayloadRef.current,
      });
      dirtyRef.current = false;
      setSession(updated);
      setSelectionAnchor(null);
    } finally {
      setSubmitting(false);
    }
  }, [session, submitting]);

  // Timer tick every second while IN_PROGRESS
  useEffect(() => {
    if (!session || session.status !== "IN_PROGRESS") return;

    const timer = window.setInterval(() => {
      setElapsedSeconds((prev) => {
        const next = prev + 1;
        if (
          session.mode === "EXAM" &&
          session.timerMode === "COUNTDOWN" &&
          typeof session.timeLimitSeconds === "number" &&
          next >= session.timeLimitSeconds &&
          !autoSubmittedRef.current
        ) {
          autoSubmittedRef.current = true;
          handleSubmit();
        }
        return next;
      });
    }, 1000);

    return () => window.clearInterval(timer);
  }, [session, handleSubmit]);

  // Debounced auto-save every 4s while IN_PROGRESS & dirty
  useEffect(() => {
    if (!session || session.status !== "IN_PROGRESS") return;
    const interval = window.setInterval(() => {
      if (!dirtyRef.current) return;
      dirtyRef.current = false;
      setSavingState("SAVING");
      readingService
        .saveSessionProgress(session.sessionId, latestPayloadRef.current)
        .then(() => setSavingState("SAVED"))
        .catch(() => {
          dirtyRef.current = true;
          setSavingState("ERROR");
        });
    }, 4000);
    return () => window.clearInterval(interval);
  }, [session]);

  const markDirty = () => {
    dirtyRef.current = true;
    setSavingState("IDLE");
  };

  const handleAnswerChange = (qNum: number, value: string) => {
    setUserAnswers((prev) => ({ ...prev, [String(qNum)]: value }));
    markDirty();
  };

  const handleToggleReviewFlag = (qNum: number) => {
    setReviewFlags((prev) =>
      prev.includes(qNum) ? prev.filter((n) => n !== qNum) : [...prev, qNum]
    );
    markDirty();
  };

  const handleAddHighlight = (color: HighlightColor, noteText?: string) => {
    if (!selectionAnchor) return;
    const annotation: ReadingAnnotationDto = {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      targetType: selectionAnchor.targetType,
      targetId: selectionAnchor.targetId,
      startOffset: selectionAnchor.startOffset,
      endOffset: selectionAnchor.endOffset,
      quote: selectionAnchor.quote,
      color,
      noteText: noteText || null,
    };
    setHighlights((prev) => [...prev, annotation]);
    setSelectionAnchor(null);
    window.getSelection()?.removeAllRanges?.();
    markDirty();
  };

  const handleRemoveHighlight = (id: string) => {
    setHighlights((prev) => prev.filter((h) => h.id !== id));
    markDirty();
  };

  const handleUiPreferencesChange = (next: ReadingUiPreferencesDto) => {
    setUiPreferences(next);
    markDirty();
  };

  const handleLocateEvidence = (
    paragraphId?: string | null,
    quote?: string | null
  ) => {
    if (!session) return;
    if (paragraphId) {
      const targetPassage = session.passages.find((p) =>
        p.paragraphs.some((para) => para.id === paragraphId)
      );
      if (targetPassage) {
        setActivePassageNumber(targetPassage.passageNumber);
      }
    }
    setMobilePane("PASSAGE");
    setActiveEvidence({
      paragraphId,
      quote,
      nonce: Date.now(),
    });
  };

  const handleExplanationUpdated = (spec: ReadingAnswerSpecDto) => {
    setSession((prev) => {
      if (!prev || !prev.gradingResult) return prev;
      return {
        ...prev,
        gradingResult: {
          ...prev.gradingResult,
          questionResults: prev.gradingResult.questionResults.map((r) =>
            r.questionNumber === spec.questionNumber
              ? {
                  ...r,
                  evidenceParagraphId: spec.evidenceParagraphId ?? r.evidenceParagraphId,
                  evidenceQuote: spec.evidenceQuote ?? r.evidenceQuote,
                  explanationVn: spec.explanationVn ?? r.explanationVn,
                }
              : r
          ),
        },
      };
    });
  };

  const resultsByQuestion = useMemo(() => {
    const map = new Map<number, ReadingQuestionResultDto>();
    if (session?.gradingResult?.questionResults) {
      session.gradingResult.questionResults.forEach((r) => map.set(r.questionNumber, r));
    }
    return map;
  }, [session?.gradingResult]);

  if (loading) {
    return (
      <div className="h-screen flex items-center justify-center bg-[#F8FAF9] text-brand-600 font-bold gap-2">
        <Loader2 className="w-6 h-6 animate-spin" />
        Đang tải phòng thi IELTS Reading...
      </div>
    );
  }

  if (loadError || !session) {
    return (
      <div className="h-screen flex flex-col items-center justify-center bg-[#F8FAF9] p-6 text-center space-y-4">
        <p className="text-lg font-bold text-slate-800">{loadError || "Không tìm thấy phiên."}</p>
        <button
          type="button"
          onClick={() => router.push("/reading")}
          className="px-5 py-2.5 rounded-xl bg-brand-600 text-white font-bold text-sm"
        >
          Quay lại Kho Reading
        </button>
      </div>
    );
  }

  const isSubmitted = session.status === "SUBMITTED";
  // Mode 1 blocks dictionary completely while IN_PROGRESS; Mode 2 OR Submitted Review allows dictionary
  const allowDictionary = session.mode === "DICTIONARY" || isSubmitted;

  const activePassage =
    session.passages.find((p) => p.passageNumber === activePassageNumber) ??
    session.passages[0];
  const activePassageGroups = session.questionGroups.filter(
    (g) => g.passageNumber === activePassage.passageNumber
  );

  const totalQuestionCount = session.questionGroups.reduce(
    (acc, g) => acc + g.questions.length,
    0
  );
  const answeredCount = session.questionGroups
    .flatMap((g) => g.questions)
    .filter((q) => Boolean((userAnswers[String(q.questionNumber)] ?? "").trim())).length;
  const unansweredCount = Math.max(0, totalQuestionCount - answeredCount);

  const themeCls = getContrastThemeClasses(uiPreferences.contrastTheme);

  return (
    <div
      className={`h-[100dvh] flex flex-col overflow-hidden ${themeCls.shell}`}
      onMouseDown={() => setSelectionAnchor(null)}
    >
      <ExamTopBar
        testTitle={session.testTitle}
        mode={session.mode}
        timerMode={session.timerMode}
        status={session.status}
        timeLimitSeconds={session.timeLimitSeconds}
        elapsedSeconds={elapsedSeconds}
        uiPreferences={uiPreferences}
        onChangeUiPreferences={handleUiPreferencesChange}
        savingState={savingState}
        unansweredCount={unansweredCount}
        reviewFlagCount={reviewFlags.length}
        submitting={submitting}
        onExit={async () => {
          if (!isSubmitted && dirtyRef.current) {
            await readingService
              .saveSessionProgress(session.sessionId, latestPayloadRef.current)
              .catch(() => {});
          }
          router.push("/reading");
        }}
        onSubmit={handleSubmit}
      />

      {isSubmitted && session.gradingResult && (
        <ReadingResultBanner
          grading={session.gradingResult}
          elapsedSeconds={elapsedSeconds}
          filterWrongOnly={filterWrongOnly}
          onToggleFilterWrongOnly={() => setFilterWrongOnly((v) => !v)}
          onRetake={() =>
            setRetakeTarget({
              testId: session.testId,
              title: session.testTitle,
              testType: session.testType,
              passageCount: session.passages.length,
              totalQuestions: totalQuestionCount,
              recommendedTimeMinutes:
                session.passages.length >= 3 ? 60 : session.passages.length * 20,
              answerSource: session.answerSource,
            })
          }
        />
      )}

      <ResizableSplitPane
        splitRatio={uiPreferences.splitRatio}
        onChangeSplitRatio={(ratio) =>
          handleUiPreferencesChange({ ...uiPreferences, splitRatio: ratio })
        }
        borderClass={themeCls.border}
        mobilePane={mobilePane}
        onChangeMobilePane={setMobilePane}
        left={
          <PassagePane
            passage={activePassage}
            passageGroups={activePassageGroups}
            highlights={highlights}
            userAnswers={userAnswers}
            allowDictionary={allowDictionary}
            isSubmitted={isSubmitted}
            fontSize={uiPreferences.fontSize}
            contrastTheme={uiPreferences.contrastTheme}
            activeEvidence={activeEvidence}
            onSelectText={setSelectionAnchor}
            onRemoveHighlight={handleRemoveHighlight}
            onDoubleClickWord={(target) => setDictionaryTarget(target)}
            onAssignQuestionAnswer={handleAnswerChange}
          />
        }
        right={
          <QuestionPane
            testId={session.testId}
            passage={activePassage}
            groups={activePassageGroups}
            highlights={highlights}
            userAnswers={userAnswers}
            reviewFlags={reviewFlags}
            activeQuestion={activeQuestion}
            isSubmitted={isSubmitted}
            isAuthenticated={isAuthenticated}
            allowDictionary={allowDictionary}
            fontSize={uiPreferences.fontSize}
            contrastTheme={uiPreferences.contrastTheme}
            resultsByQuestion={resultsByQuestion}
            filterWrongOnly={filterWrongOnly}
            onSelectQuestion={setActiveQuestion}
            onChangeAnswer={handleAnswerChange}
            onToggleReviewFlag={handleToggleReviewFlag}
            onLocateEvidence={handleLocateEvidence}
            onExplanationUpdated={handleExplanationUpdated}
            onSelectText={setSelectionAnchor}
            onRemoveHighlight={handleRemoveHighlight}
            onDoubleClickWord={(target) => setDictionaryTarget(target)}
          />
        }
      />

      <ExamBottomPalette
        passages={session.passages}
        groups={session.questionGroups}
        activePassageNumber={activePassage.passageNumber}
        activeQuestion={activeQuestion}
        userAnswers={userAnswers}
        reviewFlags={reviewFlags}
        isSubmitted={isSubmitted}
        resultsByQuestion={resultsByQuestion}
        onSelectPassage={(pNum) => {
          setActivePassageNumber(pNum);
          const firstInP = session.questionGroups.find((g) => g.passageNumber === pNum)
            ?.questions[0]?.questionNumber;
          if (firstInP) setActiveQuestion(firstInP);
        }}
        onSelectQuestion={(qNum, pNum) => {
          setActivePassageNumber(pNum);
          setActiveQuestion(qNum);
          setMobilePane("QUESTIONS");
          window.setTimeout(() => {
            const el = document.getElementById(`reading-question-${qNum}`);
            if (el && typeof el.scrollIntoView === "function") {
              el.scrollIntoView({ behavior: "smooth", block: "center" });
            }
          }, 50);
        }}
        onToggleReviewFlag={handleToggleReviewFlag}
      />

      <SelectionToolbar
        selection={selectionAnchor}
        allowDictionary={allowDictionary}
        onHighlight={handleAddHighlight}
        onLookupDictionary={() => {
          if (!selectionAnchor) return;
          setDictionaryTarget({
            selectionText: selectionAnchor.quote,
            contextSentence: selectionAnchor.contextSentence,
            passageTitle: activePassage.title,
          });
          setSelectionAnchor(null);
        }}
        onClose={() => setSelectionAnchor(null)}
      />

      {allowDictionary && (
        <ReadingDictionaryPopover
          target={dictionaryTarget}
          onClose={() => setDictionaryTarget(null)}
        />
      )}

      <StartReadingModal target={retakeTarget} onClose={() => setRetakeTarget(null)} />
    </div>
  );
}
