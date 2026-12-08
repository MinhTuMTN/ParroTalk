"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useParams, useSearchParams } from "next/navigation";
import Link from "next/link";
import {
  ArrowLeft,
  CheckCircle2,
  Clock,
  Flame,
  RefreshCw,
  RotateCcw,
  Sparkles,
} from "lucide-react";
import type {
  CustomListPracticeCardResponse,
  CustomListPracticeMode,
  CustomListPracticeSessionResponse,
  Sm2Rating,
  SubmitCustomListAnswerResponse,
} from "@/features/vocabulary/types/customList";
import {
  completeCustomListPracticeSession,
  fetchCustomListPracticeSession,
  submitCustomListAnswer,
} from "@/features/vocabulary/services/customVocabularyListService";
import {
  formatPracticeModeLabel,
  formatQuestionCategoryLabel,
} from "@/features/vocabulary/components/custom-lists/customListUtils";
import {
  CustomFillBlankView,
  CustomFlashcardView,
  CustomListenTypeView,
  CustomMcqView,
  CustomTypeWordView,
} from "@/features/vocabulary/components/custom-lists/practice";

const PRACTICE_MODES: CustomListPracticeMode[] = [
  "SMART_MIX",
  "FLASHCARD",
  "MULTIPLE_CHOICE",
  "FILL_BLANK",
  "TYPE_WORD",
  "LISTEN_TYPE",
];

function parseInitialMode(raw: string | null): CustomListPracticeMode {
  const upper = (raw || "SMART_MIX").toUpperCase();
  if (PRACTICE_MODES.includes(upper as CustomListPracticeMode)) {
    return upper as CustomListPracticeMode;
  }
  return "SMART_MIX";
}

export default function CustomListHybridPracticePage() {
  const params = useParams<{ id: string }>();
  const searchParams = useSearchParams();
  const listId = params.id;
  const shareToken = searchParams.get("shareToken") || undefined;

  const [mode, setMode] = useState<CustomListPracticeMode>(() =>
    parseInitialMode(searchParams.get("mode"))
  );
  const [dueOnly, setDueOnly] = useState<boolean>(
    () => searchParams.get("dueOnly") === "true"
  );
  const [category, setCategory] = useState<string>("ALL");
  const [sessionNonce, setSessionNonce] = useState(0);

  const [session, setSession] =
    useState<CustomListPracticeSessionResponse | null>(null);
  const [queue, setQueue] = useState<CustomListPracticeCardResponse[]>([]);
  const [retryQueue, setRetryQueue] = useState<CustomListPracticeCardResponse[]>(
    []
  );
  const [isRetryPass, setIsRetryPass] = useState(false);

  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const [index, setIndex] = useState(0);
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] =
    useState<SubmitCustomListAnswerResponse | null>(null);

  const [mainAnswered, setMainAnswered] = useState(0);
  const [mainCorrect, setMainCorrect] = useState(0);
  const [completed, setCompleted] = useState(false);
  const [streakUpdated, setStreakUpdated] = useState(false);

  const startedAtRef = useRef<number>(Date.now());
  const completionSentRef = useRef<boolean>(false);

  const detailHref = useMemo(() => {
    return `/vocabulary/lists/${listId}${
      shareToken ? `?shareToken=${encodeURIComponent(shareToken)}` : ""
    }`;
  }, [listId, shareToken]);

  useEffect(() => {
    const controller = new AbortController();
    let cancelled = false;

    setLoading(true);
    setLoadError(null);
    setSubmitError(null);
    setFeedback(null);
    setIndex(0);
    setMainAnswered(0);
    setMainCorrect(0);
    setRetryQueue([]);
    setIsRetryPass(false);
    setCompleted(false);
    setStreakUpdated(false);
    startedAtRef.current = Date.now();
    completionSentRef.current = false;

    fetchCustomListPracticeSession(
      listId,
      {
        shareToken,
        mode,
        category: mode === "MULTIPLE_CHOICE" ? category : undefined,
        dueOnly,
        limit: 15,
      },
      controller.signal
    )
      .then((res) => {
        if (cancelled) return;
        setSession(res);
        setQueue(res.cards ?? []);
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        const code = (err as { code?: string; name?: string })?.code;
        const name = (err as { name?: string })?.name;
        if (code === "ERR_CANCELED" || name === "CanceledError" || name === "AbortError") {
          return;
        }
        const msg = (
          err as { response?: { data?: { message?: string } } }
        )?.response?.data?.message;
        setLoadError(msg || "Không thể tải phiên luyện tập.");
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
      controller.abort();
    };
  }, [listId, shareToken, mode, category, dueOnly, sessionNonce]);

  const finishSession = useCallback(
    (finalAnswered: number, finalCorrect: number) => {
      setCompleted(true);
      if (completionSentRef.current || finalAnswered <= 0) {
        return;
      }
      completionSentRef.current = true;
      const durationSeconds = Math.max(
        1,
        Math.round((Date.now() - startedAtRef.current) / 1000)
      );
      completeCustomListPracticeSession(
        listId,
        {
          totalAnswered: finalAnswered,
          correctCount: finalCorrect,
          durationSeconds,
        },
        shareToken
      )
        .then((res) => {
          setStreakUpdated(Boolean(res?.streakUpdated));
        })
        .catch(() => {
          // Non-blocking streak sync
        });
    },
    [listId, shareToken]
  );

  const currentCard = queue[index] ?? null;
  const isLastInQueue = index + 1 >= queue.length;

  const advanceCard = useCallback(
    (
      nextRetryQueue: CustomListPracticeCardResponse[] = retryQueue,
      finalAnswered: number = mainAnswered,
      finalCorrect: number = mainCorrect
    ) => {
      setFeedback(null);
      setSubmitError(null);
      if (index + 1 < queue.length) {
        setIndex((i) => i + 1);
        return;
      }
      if (!isRetryPass && nextRetryQueue.length > 0) {
        setQueue(nextRetryQueue);
        setRetryQueue([]);
        setIsRetryPass(true);
        setIndex(0);
        return;
      }
      finishSession(finalAnswered, finalCorrect);
    },
    [
      index,
      queue.length,
      isRetryPass,
      retryQueue,
      mainAnswered,
      mainCorrect,
      finishSession,
    ]
  );

  const handleSubmitCardAnswer = useCallback(
    async (opts: {
      userAnswer?: string;
      selfRating?: Sm2Rating;
      usedHint?: boolean;
    }) => {
      if (!currentCard || submitting) return;
      setSubmitting(true);
      setSubmitError(null);
      try {
        const res = await submitCustomListAnswer(
          listId,
          {
            listItemId: currentCard.listItemId,
            questionId: currentCard.mcqQuestionId,
            senseId: currentCard.senseId,
            idiomId: currentCard.idiomId,
            phrasalVerbId: currentCard.phrasalVerbId,
            cardType: currentCard.cardType,
            source: currentCard.source,
            deterministicSubtype: currentCard.deterministicSubtype ?? undefined,
            userAnswer: opts.userAnswer,
            selfRating: opts.selfRating,
            usedHint: opts.usedHint ?? false,
            retryAttempt: isRetryPass,
          },
          shareToken
        );

        let updatedRetry = retryQueue;
        let nextAnswered = mainAnswered;
        let nextCorrect = mainCorrect;

        if (!isRetryPass) {
          nextAnswered = mainAnswered + 1;
          setMainAnswered(nextAnswered);
          if (res.isCorrect) {
            nextCorrect = mainCorrect + 1;
            setMainCorrect(nextCorrect);
          } else {
            updatedRetry = [...retryQueue, currentCard];
            setRetryQueue(updatedRetry);
          }
        }

        if (currentCard.cardType === "FLASHCARD") {
          advanceCard(updatedRetry, nextAnswered, nextCorrect);
        } else {
          setFeedback(res);
        }
      } catch (err: unknown) {
        const msg = (
          err as { response?: { data?: { message?: string } } }
        )?.response?.data?.message;
        setSubmitError(msg || "Không thể chấm câu trả lời. Vui lòng thử lại.");
      } finally {
        setSubmitting(false);
      }
    },
    [
      currentCard,
      submitting,
      listId,
      shareToken,
      isRetryPass,
      retryQueue,
      mainAnswered,
      mainCorrect,
      advanceCard,
    ]
  );

  if (loading) {
    return (
      <div className="mx-auto max-w-3xl p-8 text-center text-sm text-ink-500">
        Đang chuẩn bị phiên ôn tập thông minh...
      </div>
    );
  }

  if (loadError) {
    return (
      <div className="mx-auto max-w-2xl space-y-4 p-8 text-center">
        <p className="text-base font-bold text-rose-600">{loadError}</p>
        <Link
          href={detailHref}
          className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2 text-xs font-bold text-white"
        >
          <ArrowLeft className="h-4 w-4" /> Quay lại danh sách
        </Link>
      </div>
    );
  }

  // Empty due-only or empty list state
  if (queue.length === 0 && !completed) {
    return (
      <div className="min-h-full bg-ink-50 py-10 px-4">
        <div className="mx-auto max-w-2xl space-y-5 rounded-2xl border border-ink-200 bg-white p-8 text-center shadow-card">
          {dueOnly && (session?.totalItems ?? 0) > 0 ? (
            <>
              <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600">
                <CheckCircle2 className="h-6 w-6" />
              </div>
              <h1 className="text-xl font-extrabold text-ink-900">
                Tuyệt vời! Hôm nay bạn không còn từ nào đến hạn ôn
              </h1>
              <p className="text-xs text-ink-500">
                Danh sách <strong>{session?.listTitle}</strong> hiện có{" "}
                {session?.totalItems} từ vựng và tất cả đã được lên lịch ôn lại
                trong các ngày tới.
              </p>
              <div className="flex flex-wrap justify-center gap-3 pt-2">
                <button
                  type="button"
                  onClick={() => setDueOnly(false)}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2.5 text-xs font-bold text-white hover:bg-brand-700"
                >
                  <RefreshCw className="h-4 w-4" /> Ôn tự do toàn bộ từ (
                  {session?.totalItems})
                </button>
                <Link
                  href={detailHref}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 px-4 py-2.5 text-xs font-bold text-ink-700 hover:bg-ink-50"
                >
                  <ArrowLeft className="h-4 w-4" /> Về chi tiết danh sách
                </Link>
              </div>
            </>
          ) : (
            <>
              <p className="text-base font-bold text-ink-900">
                Chưa có từ vựng khả dụng để luyện tập trong chế độ này.
              </p>
              <p className="text-xs text-ink-500">
                Hãy thêm từ vựng vào danh sách hoặc chuyển sang chế độ Smart Mix
                / bỏ bộ lọc chuyên đề.
              </p>
              <div className="flex flex-wrap justify-center gap-3">
                {category !== "ALL" && (
                  <button
                    type="button"
                    onClick={() => setCategory("ALL")}
                    className="rounded-xl bg-ocean-600 px-4 py-2 text-xs font-bold text-white"
                  >
                    Bỏ lọc dạng câu hỏi
                  </button>
                )}
                {mode !== "SMART_MIX" && (
                  <button
                    type="button"
                    onClick={() => setMode("SMART_MIX")}
                    className="rounded-xl bg-brand-600 px-4 py-2 text-xs font-bold text-white"
                  >
                    Chuyển sang Smart Mix
                  </button>
                )}
                <Link
                  href={detailHref}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 px-4 py-2 text-xs font-bold text-ink-700"
                >
                  <ArrowLeft className="h-4 w-4" /> Quay lại danh sách
                </Link>
              </div>
            </>
          )}
        </div>
      </div>
    );
  }

  if (completed) {
    const accuracy =
      mainAnswered > 0 ? Math.round((mainCorrect * 100) / mainAnswered) : 0;
    return (
      <div className="min-h-full bg-ink-50 px-4 py-12">
        <div className="mx-auto max-w-xl rounded-2xl border border-ink-200 bg-white p-8 text-center shadow-card">
          <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-brand-50 text-brand-600">
            <Sparkles className="h-7 w-7" />
          </div>
          <h1 className="mt-4 text-2xl font-extrabold text-ink-900">
            Hoàn thành phiên ôn tập!
          </h1>
          <p className="mt-2 text-sm text-ink-600">
            Bạn trả lời đúng{" "}
            <strong className="text-brand-600">
              {mainCorrect} / {mainAnswered}
            </strong>{" "}
            từ ({accuracy}%) trong bộ{" "}
            <strong>{session?.listTitle || "Custom List"}</strong>.
          </p>

          {streakUpdated && (
            <div className="mt-4 inline-flex items-center gap-1.5 rounded-full border border-coral-200 bg-coral-50 px-3.5 py-1.5 text-xs font-bold text-coral-700">
              <Flame className="h-4 w-4" /> Đã ghi nhận chuỗi học hôm nay!
            </div>
          )}

          <div className="mt-6 flex flex-wrap justify-center gap-3">
            <button
              type="button"
              onClick={() => setSessionNonce((n) => n + 1)}
              className="inline-flex items-center gap-1.5 rounded-xl border border-brand-200 bg-brand-50 px-4 py-2.5 text-xs font-bold text-brand-700 hover:bg-brand-100"
            >
              <RotateCcw className="h-4 w-4" /> Ôn phiên mới
            </button>
            <Link
              href={detailHref}
              className="inline-flex items-center gap-1.5 rounded-xl bg-brand-600 px-4 py-2.5 text-xs font-bold text-white hover:bg-brand-700"
            >
              Về chi tiết danh sách
            </Link>
          </div>
        </div>
      </div>
    );
  }

  const progressPercent =
    queue.length > 0
      ? Math.round(((index + (feedback ? 1 : 0)) * 100) / queue.length)
      : 0;

  return (
    <div className="min-h-full bg-ink-50 py-8 px-4">
      <div className="mx-auto max-w-3xl space-y-5">
        {/* Top Navigation & Session Summary */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <Link
            href={detailHref}
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-ink-500 hover:text-brand-600"
          >
            <ArrowLeft className="h-4 w-4" /> Thoát luyện tập
          </Link>

          <div className="flex flex-wrap items-center gap-2 text-xs font-bold text-ink-600">
            {isRetryPass && (
              <span className="rounded-full bg-coral-100 px-2.5 py-0.5 text-[11px] font-bold text-coral-700">
                Ôn lại {queue.length} câu làm sai
              </span>
            )}
            <span>
              Thẻ {index + 1} / {queue.length} • Đúng: {mainCorrect}/
              {mainAnswered}
            </span>
          </div>
        </div>

        {/* Mode Switcher & Due Filter Bar */}
        <div className="space-y-3 rounded-2xl border border-ink-200/80 bg-white p-4 shadow-card">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1.5">
              {PRACTICE_MODES.map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setMode(m)}
                  className={`rounded-xl px-3 py-1.5 text-xs font-bold transition ${
                    mode === m
                      ? "bg-brand-600 text-white shadow-xs"
                      : "bg-ink-50 text-ink-600 hover:bg-ink-100"
                  }`}
                >
                  {formatPracticeModeLabel(m)}
                </button>
              ))}
            </div>

            <button
              type="button"
              onClick={() => setDueOnly((d) => !d)}
              className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-bold transition ${
                dueOnly
                  ? "border-coral-300 bg-coral-50 text-coral-700"
                  : "border-ink-200 bg-white text-ink-600 hover:bg-ink-50"
              }`}
            >
              <Clock className="h-3.5 w-3.5" />
              Chỉ từ đến hạn ({session?.dueCount ?? 0})
            </button>
          </div>

          {mode === "MULTIPLE_CHOICE" &&
            session &&
            session.availableCategories.length > 0 && (
              <div className="flex flex-wrap items-center gap-1.5 border-t border-ink-100 pt-2.5">
                <span className="text-[11px] font-semibold text-ink-500">
                  Dạng AI:
                </span>
                <button
                  type="button"
                  onClick={() => setCategory("ALL")}
                  className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold ${
                    category === "ALL"
                      ? "bg-ocean-600 text-white"
                      : "bg-ink-50 text-ink-600 hover:bg-ink-100"
                  }`}
                >
                  Tất cả
                </button>
                {session.availableCategories.map((cat) => (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => setCategory(cat)}
                    className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold ${
                      category === cat
                        ? "bg-ocean-600 text-white"
                        : "bg-ink-50 text-ink-600 hover:bg-ink-100"
                    }`}
                  >
                    {formatQuestionCategoryLabel(cat)}
                  </button>
                ))}
              </div>
            )}

          {/* Linear progress bar */}
          <div className="h-2 w-full overflow-hidden rounded-full bg-ink-100">
            <div
              className="h-full rounded-full bg-brand-500 transition-all duration-300"
              style={{ width: `${progressPercent}%` }}
            />
          </div>
        </div>

        {submitError && (
          <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-2.5 text-xs font-medium text-rose-700">
            {submitError}
          </div>
        )}

        {/* Active Practice Card View */}
        {currentCard && (() => {
          const cardKey = `${currentCard.cardId}-${isRetryPass ? "retry" : "main"}-${index}`;
          return (
          <>
            {currentCard.cardType === "FLASHCARD" && (
              <CustomFlashcardView
                key={cardKey}
                card={currentCard}
                submitting={submitting}
                onRate={(rating) =>
                  handleSubmitCardAnswer({ selfRating: rating })
                }
              />
            )}
            {currentCard.cardType === "MULTIPLE_CHOICE" && (
              <CustomMcqView
                key={cardKey}
                card={currentCard}
                submitting={submitting}
                feedback={feedback}
                isLastCard={isLastInQueue && retryQueue.length === 0}
                retryAttempt={isRetryPass}
                onSubmitAnswer={(opt) =>
                  handleSubmitCardAnswer({ userAnswer: opt })
                }
                onNext={() => advanceCard()}
              />
            )}
            {currentCard.cardType === "FILL_BLANK" && (
              <CustomFillBlankView
                key={cardKey}
                card={currentCard}
                submitting={submitting}
                feedback={feedback}
                isLastCard={isLastInQueue && retryQueue.length === 0}
                retryAttempt={isRetryPass}
                onSubmitAnswer={(ans, usedHint) =>
                  handleSubmitCardAnswer({ userAnswer: ans, usedHint })
                }
                onNext={() => advanceCard()}
              />
            )}
            {currentCard.cardType === "TYPE_WORD" && (
              <CustomTypeWordView
                key={cardKey}
                card={currentCard}
                submitting={submitting}
                feedback={feedback}
                isLastCard={isLastInQueue && retryQueue.length === 0}
                retryAttempt={isRetryPass}
                onSubmitAnswer={(ans, usedHint) =>
                  handleSubmitCardAnswer({ userAnswer: ans, usedHint })
                }
                onNext={() => advanceCard()}
              />
            )}
            {currentCard.cardType === "LISTEN_TYPE" && (
              <CustomListenTypeView
                key={cardKey}
                card={currentCard}
                submitting={submitting}
                feedback={feedback}
                isLastCard={isLastInQueue && retryQueue.length === 0}
                retryAttempt={isRetryPass}
                onSubmitAnswer={(ans, usedHint) =>
                  handleSubmitCardAnswer({ userAnswer: ans, usedHint })
                }
                onNext={() => advanceCard()}
              />
            )}
          </>
          );
        })()}
      </div>
    </div>
  );
}
