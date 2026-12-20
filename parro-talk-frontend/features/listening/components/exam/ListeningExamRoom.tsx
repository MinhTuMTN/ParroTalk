"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Loader2 } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { ResizableSplitPane } from "@/features/reading/components/exam/ResizableSplitPane";
import {
  SelectionToolbar,
  type TextSelectionAnchor,
} from "@/features/reading/components/exam/SelectionToolbar";
import { listeningService } from "../../services/listeningService";
import type {
  HighlightColor,
  ListeningAnnotationDto,
  ListeningAnswerSpecDto,
  ListeningFreeNoteDto,
  ListeningQuestionResultDto,
  ListeningSessionResponseDto,
  ListeningUiPreferencesDto,
} from "../../types/listening";
import { getContrastThemeClasses } from "../../utils/listeningLabels";
import { StartListeningModal, type StartListeningTarget } from "../hub/StartListeningModal";
import { ListeningBottomNav } from "./ListeningBottomNav";
import {
  ListeningDictionaryPopover,
  type ListeningDictionaryTarget,
} from "./ListeningDictionaryPopover";
import { ListeningNotesDrawer } from "./ListeningNotesDrawer";
import { ListeningPreTestGate } from "./ListeningPreTestGate";
import { ListeningQuestionPane } from "./ListeningQuestionPane";
import { ListeningResultBanner } from "./ListeningResultBanner";
import { ListeningTopBar } from "./ListeningTopBar";
import {
  ListeningTranscriptPane,
  type TranscriptEvidenceTarget,
} from "./ListeningTranscriptPane";

interface ListeningExamRoomProps {
  sessionId: string;
}

const POST_AUDIO_REVIEW_SECONDS = 120;

export function ListeningExamRoom({ sessionId }: ListeningExamRoomProps) {
  const router = useRouter();
  const { isAuthenticated } = useAuth();
  const audioRef = useRef<HTMLAudioElement | null>(null);

  const [session, setSession] = useState<ListeningSessionResponseDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [userAnswers, setUserAnswers] = useState<Record<string, string>>({});
  const [reviewFlags, setReviewFlags] = useState<number[]>([]);
  const [highlights, setHighlights] = useState<ListeningAnnotationDto[]>([]);
  const [freeNotes, setFreeNotes] = useState<ListeningFreeNoteDto[]>([]);
  const [uiPreferences, setUiPreferences] = useState<ListeningUiPreferencesDto>({
    fontSize: "standard",
    contrastTheme: "black-on-white",
    splitRatio: 0.45,
    volume: 0.9,
    playbackRate: 1.0,
  });

  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [activePartNumber, setActivePartNumber] = useState(1);
  const [activeQuestion, setActiveQuestion] = useState(1);
  const [savingState, setSavingState] = useState<"IDLE" | "SAVING" | "SAVED" | "ERROR">("IDLE");
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  // Audio playback state
  const [gateDismissed, setGateDismissed] = useState(false);
  const [isAudioPlaying, setIsAudioPlaying] = useState(false);
  const [audioCurrentTime, setAudioCurrentTime] = useState(0);
  const [audioDuration, setAudioDuration] = useState(0);
  const [audioCompleted, setAudioCompleted] = useState(false);
  const [playingPartNumber, setPlayingPartNumber] = useState(1);

  // Mode 1 post-audio 2-minute check phase
  const [inReviewCountdownPhase, setInReviewCountdownPhase] = useState(false);
  const [reviewRemainingSeconds, setReviewRemainingSeconds] = useState(POST_AUDIO_REVIEW_SECONDS);

  // UI Overlays & Panes
  const [notesOpen, setNotesOpen] = useState(false);
  const [showTranscript, setShowTranscript] = useState(false);
  const [mobilePane, setMobilePane] = useState<"PASSAGE" | "QUESTIONS">("QUESTIONS");
  const [selectionAnchor, setSelectionAnchor] = useState<TextSelectionAnchor | null>(null);
  const [dictionaryTarget, setDictionaryTarget] = useState<ListeningDictionaryTarget | null>(null);
  const [activeEvidence, setActiveEvidence] = useState<TranscriptEvidenceTarget | null>(null);
  const [filterWrongOnly, setFilterWrongOnly] = useState(false);
  const [retakeTarget, setRetakeTarget] = useState<StartListeningTarget | null>(null);

  const dirtyRef = useRef(false);
  const autoSubmittedRef = useRef(false);
  const pendingSeekRef = useRef<number | null>(null);
  const latestPayloadRef = useRef({
    userAnswers,
    reviewFlags,
    highlights,
    freeNotes,
    uiPreferences,
    elapsedSeconds,
    audioPositionSeconds: audioCurrentTime,
    activePartNumber,
    audioCompleted,
  });

  latestPayloadRef.current = {
    userAnswers,
    reviewFlags,
    highlights,
    freeNotes,
    uiPreferences,
    elapsedSeconds,
    audioPositionSeconds: audioCurrentTime,
    activePartNumber,
    audioCompleted,
  };

  useEffect(() => {
    setLoading(true);
    setLoadError(null);
    listeningService
      .getSession(sessionId)
      .then((res) => {
        setSession(res);
        setUserAnswers(res.userAnswers ?? {});
        setReviewFlags(res.reviewFlags ?? []);
        setHighlights(res.highlights ?? []);
        setFreeNotes(res.freeNotes ?? []);
        setUiPreferences(
          res.uiPreferences ?? {
            fontSize: "standard",
            contrastTheme: "black-on-white",
            splitRatio: 0.45,
            volume: 0.9,
            playbackRate: 1.0,
          }
        );
        setElapsedSeconds(res.elapsedSeconds ?? 0);
        setAudioCompleted(res.audioCompleted ?? false);
        const firstPart = res.parts[0]?.partNumber ?? 1;
        setActivePartNumber(res.activePartNumber || firstPart);
        setPlayingPartNumber(res.activePartNumber || firstPart);
        const firstQ = res.questionGroups[0]?.questions[0]?.questionNumber ?? 1;
        setActiveQuestion(firstQ);
        if (res.status === "SUBMITTED") {
          setShowTranscript(true);
          setGateDismissed(true);
        } else if (res.mode === "PRACTICE") {
          setGateDismissed(true);
        } else if (res.audioCompleted) {
          setGateDismissed(true);
          setInReviewCountdownPhase(true);
        }
      })
      .catch(() =>
        setLoadError("Không tìm thấy phiên luyện nghe hoặc bạn không có quyền truy cập.")
      )
      .finally(() => setLoading(false));
  }, [sessionId]);

  const markDirty = () => {
    dirtyRef.current = true;
    setSavingState("IDLE");
  };

  const handleSubmit = useCallback(async () => {
    if (!session || session.status === "SUBMITTED" || submitting) return;
    setSubmitting(true);
    setSubmitError(null);
    try {
      audioRef.current?.pause();
      setIsAudioPlaying(false);
      const updated = await listeningService.submitSession(session.sessionId, {
        ...latestPayloadRef.current,
      });
      dirtyRef.current = false;
      setSession(updated);
      setShowTranscript(true);
      setInReviewCountdownPhase(false);
      setSelectionAnchor(null);
    } catch {
      autoSubmittedRef.current = false;
      setSubmitError("Nộp bài thất bại. Vui lòng kiểm tra kết nối và thử lại.");
    } finally {
      setSubmitting(false);
    }
  }, [session, submitting]);

  // Apply volume & playbackRate to HTML5 <audio>
  useEffect(() => {
    const el = audioRef.current;
    if (!el) return;
    el.volume = Math.max(0, Math.min(1, uiPreferences.volume));
    const allowSpeed = session?.mode === "PRACTICE" || session?.status === "SUBMITTED";
    el.playbackRate = allowSpeed ? uiPreferences.playbackRate : 1.0;
  }, [uiPreferences.volume, uiPreferences.playbackRate, session?.mode, session?.status]);

  // Resolve current audio source URL based on audioMode and playingPartNumber
  const currentAudioSrc = useMemo(() => {
    if (!session) return "";
    const activePartObj =
      session.parts.find((p) => p.partNumber === playingPartNumber) ?? session.parts[0];
    return activePartObj?.audioUrl || session.audioUrl || "";
  }, [session, playingPartNumber]);

  const activePartObj = useMemo(() => {
    if (!session) return null;
    return session.parts.find((p) => p.partNumber === activePartNumber) ?? session.parts[0] ?? null;
  }, [session, activePartNumber]);

  // Elapsed timer & Mode 1 countdown / 2-minute post-audio check timer
  useEffect(() => {
    if (!session || session.status !== "IN_PROGRESS") return;
    if (session.mode === "EXAM" && !gateDismissed) return;

    const id = window.setInterval(() => {
      setElapsedSeconds((prev) => {
        const next = prev + 1;
        if (
          session.mode === "EXAM" &&
          !inReviewCountdownPhase &&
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

      if (inReviewCountdownPhase) {
        setReviewRemainingSeconds((prev) => {
          if (prev <= 1) {
            if (!autoSubmittedRef.current) {
              autoSubmittedRef.current = true;
              handleSubmit();
            }
            return 0;
          }
          return prev - 1;
        });
      }
    }, 1000);

    return () => window.clearInterval(id);
  }, [session, gateDismissed, inReviewCountdownPhase, handleSubmit]);

  // Debounced auto-save every 4s
  useEffect(() => {
    if (!session || session.status !== "IN_PROGRESS") return;
    const id = window.setInterval(() => {
      if (!dirtyRef.current) return;
      dirtyRef.current = false;
      setSavingState("SAVING");
      listeningService
        .saveSessionProgress(session.sessionId, latestPayloadRef.current)
        .then(() => setSavingState("SAVED"))
        .catch(() => {
          dirtyRef.current = true;
          setSavingState("ERROR");
        });
    }, 4000);
    return () => window.clearInterval(id);
  }, [session]);

  const handleStartExamFromGate = () => {
    setGateDismissed(true);
    const el = audioRef.current;
    if (el && currentAudioSrc) {
      el.volume = Math.max(0, Math.min(1, uiPreferences.volume));
      el.playbackRate = 1.0;
      let targetTime: number | null = null;
      if (session && session.audioPositionSeconds > 0 && !session.audioCompleted) {
        targetTime = session.audioPositionSeconds;
      } else {
        const startPart = session?.parts.find((p) => p.partNumber === playingPartNumber);
        if (session?.audioMode === "SINGLE_COMBINED" && typeof startPart?.audioStartSec === "number") {
          targetTime = startPart.audioStartSec;
        }
      }
      if (targetTime !== null) {
        if (el.readyState >= 1) {
          el.currentTime = Math.max(0, Number.isFinite(el.duration) ? Math.min(el.duration, targetTime) : targetTime);
          setAudioCurrentTime(el.currentTime);
        } else {
          pendingSeekRef.current = targetTime;
        }
      }
      el.play()
        .then(() => setIsAudioPlaying(true))
        .catch(() => setIsAudioPlaying(false));
    }
  };

  const handleAudioEnded = () => {
    if (!session) return;
    if (session.audioMode === "PER_PART") {
      const idx = session.parts.findIndex((p) => p.partNumber === playingPartNumber);
      if (idx >= 0 && idx < session.parts.length - 1) {
        const nextPart = session.parts[idx + 1];
        setPlayingPartNumber(nextPart.partNumber);
        setActivePartNumber(nextPart.partNumber);
        window.setTimeout(() => {
          audioRef.current?.play().then(() => setIsAudioPlaying(true)).catch(() => {});
        }, 120);
        return;
      }
    }
    setIsAudioPlaying(false);
    setAudioCompleted(true);
    markDirty();
    if (session.mode === "EXAM" && session.status === "IN_PROGRESS") {
      setInReviewCountdownPhase(true);
      setReviewRemainingSeconds(POST_AUDIO_REVIEW_SECONDS);
    }
  };

  const handleTimeUpdate = () => {
    const el = audioRef.current;
    if (!el || !session) return;
    setAudioCurrentTime(el.currentTime);

    // Handle SINGLE_COMBINED part boundary detection / stop
    if (session.audioMode === "SINGLE_COMBINED") {
      const activePlayPart = session.parts.find((p) => p.partNumber === playingPartNumber);
      if (activePlayPart && typeof activePlayPart.audioEndSec === "number") {
        if (el.currentTime >= activePlayPart.audioEndSec) {
          const idx = session.parts.findIndex((p) => p.partNumber === playingPartNumber);
          if (idx >= 0 && idx < session.parts.length - 1) {
            const nextPart = session.parts[idx + 1];
            setPlayingPartNumber(nextPart.partNumber);
            setActivePartNumber(nextPart.partNumber);
            if (typeof nextPart.audioStartSec === "number" && nextPart.audioStartSec > el.currentTime + 1) {
              el.currentTime = nextPart.audioStartSec;
            }
          } else {
            const shouldStop =
              session.mode === "EXAM" ||
              (session.status === "IN_PROGRESS" &&
                activePlayPart.audioEndSec < (Number.isFinite(el.duration) && el.duration > 0 ? el.duration : Infinity) - 1);
            if (shouldStop) {
              el.pause();
              handleAudioEnded();
            }
          }
        }
      }
    }
  };

  const handleTogglePlay = () => {
    const el = audioRef.current;
    if (!el) return;
    if (isAudioPlaying) {
      el.pause();
      setIsAudioPlaying(false);
    } else {
      el.play().then(() => setIsAudioPlaying(true)).catch(() => {});
    }
  };

  const handleSeekAbsolute = (sec: number) => {
    const el = audioRef.current;
    if (!el) return;
    el.currentTime = Math.max(0, Math.min(el.duration || sec, sec));
    setAudioCurrentTime(el.currentTime);
  };

  const handleSeekDelta = (delta: number) => {
    const el = audioRef.current;
    if (!el) return;
    handleSeekAbsolute(el.currentTime + delta);
  };

  const handleSeekToPartAndTime = (partNum: number, sec: number, autoPlay = true) => {
    if (!session) return;
    if (session.audioMode === "PER_PART" && playingPartNumber !== partNum) {
      pendingSeekRef.current = sec;
      setPlayingPartNumber(partNum);
      setActivePartNumber(partNum);
      window.setTimeout(() => {
        const el = audioRef.current;
        if (el) {
          el.currentTime = sec;
          if (autoPlay) el.play().then(() => setIsAudioPlaying(true)).catch(() => {});
        }
      }, 150);
      return;
    }
    setActivePartNumber(partNum);
    const el = audioRef.current;
    if (el) {
      el.currentTime = Math.max(0, sec);
      setAudioCurrentTime(Math.max(0, sec));
      if (autoPlay) el.play().then(() => setIsAudioPlaying(true)).catch(() => {});
    }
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
    const ann: ListeningAnnotationDto = {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      targetType: selectionAnchor.targetType === "PASSAGE" ? "TRANSCRIPT" : "QUESTION",
      targetId: selectionAnchor.targetId,
      startOffset: selectionAnchor.startOffset,
      endOffset: selectionAnchor.endOffset,
      quote: selectionAnchor.quote,
      color,
      noteText: noteText || null,
    };
    setHighlights((prev) => [...prev, ann]);
    setSelectionAnchor(null);
    window.getSelection()?.removeAllRanges?.();
    markDirty();
  };

  const handleAddFreeNote = (text: string) => {
    const note: ListeningFreeNoteDto = {
      id: `note-${Date.now()}`,
      partNumber: activePartNumber,
      text,
      createdAt: new Date().toISOString(),
    };
    setFreeNotes((prev) => [note, ...prev]);
    markDirty();
  };

  const handleLocateEvidence = (payload: {
    partNumber: number;
    segmentId?: string | null;
    timestampSec?: number | null;
    quote?: string | null;
  }) => {
    setShowTranscript(true);
    setMobilePane("PASSAGE");
    setActiveEvidence({ ...payload, nonce: Date.now() });
    if (typeof payload.timestampSec === "number") {
      handleSeekToPartAndTime(payload.partNumber, payload.timestampSec, true);
    } else {
      setActivePartNumber(payload.partNumber);
    }
  };

  const handleExplanationUpdated = (spec: ListeningAnswerSpecDto) => {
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
                  evidenceSegmentId: spec.evidenceSegmentId ?? r.evidenceSegmentId,
                  evidenceTimestampSec: spec.evidenceTimestampSec ?? r.evidenceTimestampSec,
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
    const map = new Map<number, ListeningQuestionResultDto>();
    session?.gradingResult?.questionResults?.forEach((r) => map.set(r.questionNumber, r));
    return map;
  }, [session?.gradingResult]);

  if (loading) {
    return (
      <div className="h-screen flex items-center justify-center bg-[#F8FAF9] text-brand-600 font-bold gap-2">
        <Loader2 className="w-6 h-6 animate-spin" />
        Đang tải phòng thi IELTS Listening...
      </div>
    );
  }

  if (loadError || !session || !activePartObj) {
    return (
      <div className="h-screen flex flex-col items-center justify-center bg-[#F8FAF9] p-6 text-center space-y-4">
        <p className="text-lg font-bold text-slate-800">{loadError || "Không tìm thấy phiên."}</p>
        <button
          type="button"
          onClick={() => router.push("/listening")}
          className="px-5 py-2.5 rounded-xl bg-brand-600 text-white font-bold text-sm"
        >
          Quay lại Kho Listening
        </button>
      </div>
    );
  }

  const isSubmitted = session.status === "SUBMITTED";
  const allowFullAudioControls = session.mode === "PRACTICE" || isSubmitted;
  const allowDictionary = session.mode === "PRACTICE" || isSubmitted;
  const canToggleTranscript = session.mode === "PRACTICE" || isSubmitted;
  const effectiveShowTranscript = canToggleTranscript && showTranscript;

  const activePartGroups = session.questionGroups.filter(
    (g) => g.partNumber === activePartObj.partNumber
  );
  const totalQuestionCount = session.questionGroups.reduce((a, g) => a + g.questions.length, 0);
  const answeredCount = session.questionGroups
    .flatMap((g) => g.questions)
    .filter((q) => Boolean((userAnswers[String(q.questionNumber)] ?? "").trim())).length;
  const unansweredCount = Math.max(0, totalQuestionCount - answeredCount);
  const themeCls = getContrastThemeClasses(uiPreferences.contrastTheme);

  const questionPaneNode = (
    <ListeningQuestionPane
      testId={session.testId}
      part={activePartObj}
      groups={activePartGroups}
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
      onRemoveHighlight={(id) => {
        setHighlights((prev) => prev.filter((h) => h.id !== id));
        markDirty();
      }}
      onDoubleClickWord={(target) => setDictionaryTarget(target)}
    />
  );

  return (
    <div
      className={`h-[100dvh] flex flex-col overflow-hidden ${themeCls.shell}`}
      onMouseDown={() => setSelectionAnchor(null)}
    >
      {/* Hidden shared HTML5 audio engine */}
      <audio
        ref={audioRef}
        src={currentAudioSrc || undefined}
        preload="auto"
        onLoadedMetadata={(e) => {
          const d = e.currentTarget.duration;
          if (Number.isFinite(d) && d > 0) setAudioDuration(d);
          if (pendingSeekRef.current !== null) {
            e.currentTarget.currentTime = pendingSeekRef.current;
            pendingSeekRef.current = null;
          }
        }}
        onTimeUpdate={handleTimeUpdate}
        onPlay={() => setIsAudioPlaying(true)}
        onPause={() => setIsAudioPlaying(false)}
        onEnded={handleAudioEnded}
      />

      <ListeningTopBar
        testTitle={session.testTitle}
        mode={session.mode}
        timerMode={session.timerMode}
        status={session.status}
        timeLimitSeconds={session.timeLimitSeconds}
        elapsedSeconds={elapsedSeconds}
        inReviewCountdownPhase={inReviewCountdownPhase}
        reviewRemainingSeconds={reviewRemainingSeconds}
        isAudioPlaying={isAudioPlaying}
        audioCurrentTime={audioCurrentTime}
        audioDuration={audioDuration || activePartObj.durationSeconds || 0}
        audioCompleted={audioCompleted}
        allowFullAudioControls={allowFullAudioControls}
        showTranscript={effectiveShowTranscript}
        canToggleTranscript={canToggleTranscript}
        notesOpen={notesOpen}
        notesCount={freeNotes.length + highlights.length}
        uiPreferences={uiPreferences}
        savingState={savingState}
        unansweredCount={unansweredCount}
        reviewFlagCount={reviewFlags.length}
        submitting={submitting}
        onChangeUiPreferences={(next) => {
          setUiPreferences(next);
          markDirty();
        }}
        onTogglePlay={handleTogglePlay}
        onSeekDelta={handleSeekDelta}
        onSeekAbsolute={handleSeekAbsolute}
        onToggleTranscript={() => setShowTranscript((v) => !v)}
        onToggleNotes={() => setNotesOpen((v) => !v)}
        onExit={async () => {
          if (!isSubmitted && dirtyRef.current) {
            await listeningService
              .saveSessionProgress(session.sessionId, latestPayloadRef.current)
              .catch(() => {});
          }
          router.push("/listening");
        }}
        onSubmit={handleSubmit}
      />

      {submitError && (
        <div
          role="alert"
          className="px-4 py-2.5 bg-rose-50 dark:bg-rose-950/60 border-b border-rose-200 dark:border-rose-800 flex items-center justify-between gap-3 text-xs font-bold text-rose-800 dark:text-rose-200"
        >
          <span>{submitError}</span>
          <button
            type="button"
            onClick={() => setSubmitError(null)}
            className="underline hover:opacity-80 shrink-0"
          >
            Đóng
          </button>
        </div>
      )}

      {isSubmitted && session.gradingResult && (
        <ListeningResultBanner
          grading={session.gradingResult}
          elapsedSeconds={elapsedSeconds}
          filterWrongOnly={filterWrongOnly}
          onToggleFilterWrongOnly={() => setFilterWrongOnly((v) => !v)}
          onRetake={() =>
            setRetakeTarget({
              testId: session.testId,
              title: session.testTitle,
              partCount: session.parts.length,
              totalQuestions: totalQuestionCount,
              audioDurationSeconds: session.audioDurationSeconds,
              answerSource: session.answerSource,
            })
          }
        />
      )}

      {/* Main Content Area: Single column during exam OR Split Pane when Transcript open / submitted + optional right Notes drawer */}
      <div className="flex-1 flex min-h-0 overflow-hidden">
        <div className="flex-1 flex min-w-0 min-h-0 overflow-hidden">
          {effectiveShowTranscript ? (
            <ResizableSplitPane
              splitRatio={uiPreferences.splitRatio}
              onChangeSplitRatio={(ratio) => {
                setUiPreferences({ ...uiPreferences, splitRatio: ratio });
                markDirty();
              }}
              borderClass={themeCls.border}
              mobilePane={mobilePane}
              onChangeMobilePane={setMobilePane}
              left={
                <ListeningTranscriptPane
                  part={activePartObj}
                  audioCurrentTime={audioCurrentTime}
                  isAudioPlaying={isAudioPlaying}
                  highlights={highlights}
                  allowDictionary={allowDictionary}
                  fontSize={uiPreferences.fontSize}
                  contrastTheme={uiPreferences.contrastTheme}
                  activeEvidence={activeEvidence}
                  onSeekToSegment={(sec) =>
                    handleSeekToPartAndTime(activePartObj.partNumber, sec, true)
                  }
                  onSelectText={setSelectionAnchor}
                  onRemoveHighlight={(id) => {
                    setHighlights((prev) => prev.filter((h) => h.id !== id));
                    markDirty();
                  }}
                  onDoubleClickWord={(target) => setDictionaryTarget(target)}
                />
              }
              right={questionPaneNode}
            />
          ) : (
            <div className="flex-1 overflow-y-auto">
              <div className="max-w-4xl mx-auto">{questionPaneNode}</div>
            </div>
          )}
        </div>

        <ListeningNotesDrawer
          open={notesOpen}
          activePartNumber={activePartObj.partNumber}
          highlights={highlights}
          freeNotes={freeNotes}
          contrastTheme={uiPreferences.contrastTheme}
          onAddFreeNote={handleAddFreeNote}
          onDeleteFreeNote={(id) => {
            setFreeNotes((prev) => prev.filter((n) => n.id !== id));
            markDirty();
          }}
          onDeleteHighlight={(id) => {
            setHighlights((prev) => prev.filter((h) => h.id !== id));
            markDirty();
          }}
          onClose={() => setNotesOpen(false)}
        />
      </div>

      <ListeningBottomNav
        parts={session.parts}
        groups={session.questionGroups}
        activePartNumber={activePartObj.partNumber}
        activeQuestion={activeQuestion}
        userAnswers={userAnswers}
        reviewFlags={reviewFlags}
        isSubmitted={isSubmitted}
        resultsByQuestion={resultsByQuestion}
        onSelectPart={(pNum) => {
          setActivePartNumber(pNum);
          const firstInP = session.questionGroups.find((g) => g.partNumber === pNum)
            ?.questions[0]?.questionNumber;
          if (firstInP) setActiveQuestion(firstInP);
          if (allowFullAudioControls) {
            if (session.audioMode === "PER_PART" && pNum !== playingPartNumber) {
              setPlayingPartNumber(pNum);
              setAudioCurrentTime(0);
            } else if (session.audioMode === "SINGLE_COMBINED") {
              setPlayingPartNumber(pNum);
              const targetPart = session.parts.find((p) => p.partNumber === pNum);
              if (targetPart && typeof targetPart.audioStartSec === "number") {
                handleSeekAbsolute(targetPart.audioStartSec);
              }
            }
          }
        }}
        onSelectQuestion={(qNum, pNum) => {
          setActivePartNumber(pNum);
          setActiveQuestion(qNum);
          setMobilePane("QUESTIONS");
          if (allowFullAudioControls && pNum !== playingPartNumber) {
            if (session.audioMode === "PER_PART") {
              setPlayingPartNumber(pNum);
              setAudioCurrentTime(0);
            } else if (session.audioMode === "SINGLE_COMBINED") {
              setPlayingPartNumber(pNum);
              const targetPart = session.parts.find((p) => p.partNumber === pNum);
              if (targetPart && typeof targetPart.audioStartSec === "number") {
                handleSeekAbsolute(targetPart.audioStartSec);
              }
            }
          }
          window.setTimeout(() => {
            const el = document.getElementById(`listening-question-${qNum}`);
            if (el && typeof el.scrollIntoView === "function") {
              el.scrollIntoView({ behavior: "smooth", block: "center" });
            }
          }, 50);
        }}
        onToggleReviewFlag={handleToggleReviewFlag}
      />

      {/* Mode 1 Pre-Test Sound & Headphone Gate */}
      {session.mode === "EXAM" && !isSubmitted && !gateDismissed && (
        <ListeningPreTestGate
          testTitle={session.testTitle}
          volume={uiPreferences.volume}
          onChangeVolume={(v) => setUiPreferences((prev) => ({ ...prev, volume: v }))}
          onStartExam={handleStartExamFromGate}
        />
      )}

      <SelectionToolbar
        selection={selectionAnchor}
        allowDictionary={allowDictionary}
        onHighlight={handleAddHighlight}
        onLookupDictionary={() => {
          if (!selectionAnchor) return;
          setDictionaryTarget({
            selectionText: selectionAnchor.quote,
            contextSentence: selectionAnchor.contextSentence,
            partTitle: activePartObj.title,
          });
          setSelectionAnchor(null);
        }}
        onClose={() => setSelectionAnchor(null)}
      />

      {allowDictionary && (
        <ListeningDictionaryPopover
          target={dictionaryTarget}
          onClose={() => setDictionaryTarget(null)}
        />
      )}

      <StartListeningModal target={retakeTarget} onClose={() => setRetakeTarget(null)} />
    </div>
  );
}
