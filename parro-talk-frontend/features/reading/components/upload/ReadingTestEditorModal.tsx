"use client";

import React, { useEffect, useState } from "react";
import { Eye, EyeOff, Loader2, Plus, Save, Trash2, X } from "lucide-react";
import { readingService } from "../../services/readingService";
import type {
  ReadingAnswerSpecDto,
  ReadingPassageDto,
  ReadingQuestionGroupDto,
  ReadingQuestionType,
  ReadingStructureVerificationDto,
  ReadingTestDetailDto,
  ReadingTestType,
} from "../../types/reading";
import { QUESTION_TYPE_LABELS } from "../../utils/questionLabels";

interface ReadingTestEditorModalProps {
  testId: string | null;
  onClose: () => void;
  onSaved: (updated: ReadingStructureVerificationDto) => void;
}

const ALL_QUESTION_TYPES = Object.keys(QUESTION_TYPE_LABELS) as ReadingQuestionType[];

export function ReadingTestEditorModal({
  testId,
  onClose,
  onSaved,
}: ReadingTestEditorModalProps) {
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [detail, setDetail] = useState<ReadingTestDetailDto | null>(null);

  const [title, setTitle] = useState("");
  const [testType, setTestType] = useState<ReadingTestType>("ACADEMIC");
  const [passages, setPassages] = useState<ReadingPassageDto[]>([]);
  const [groups, setGroups] = useState<ReadingQuestionGroupDto[]>([]);
  const [answerKey, setAnswerKey] = useState<ReadingAnswerSpecDto[]>([]);
  const [showAnswersEditor, setShowAnswersEditor] = useState(false);

  useEffect(() => {
    if (!testId) return;
    setLoading(true);
    setError(null);
    setShowAnswersEditor(false);
    readingService
      .getTestDetail(testId, true)
      .then((res) => {
        setDetail(res);
        setTitle(res.title);
        setTestType(res.testType);
        setPassages(res.passages ?? []);
        setGroups(res.questionGroups ?? []);
        setAnswerKey(res.answerKey ?? []);
      })
      .catch(() => setError("Không thể tải chi tiết đề để chỉnh sửa."))
      .finally(() => setLoading(false));
  }, [testId]);

  if (!testId) return null;

  const updateParagraphText = (pIdx: number, paraIdx: number, text: string) => {
    setPassages((prev) =>
      prev.map((p, idx) =>
        idx !== pIdx
          ? p
          : {
              ...p,
              paragraphs: p.paragraphs.map((para, pi) =>
                pi === paraIdx ? { ...para, text } : para
              ),
            }
      )
    );
  };

  const addParagraph = (pIdx: number) => {
    setPassages((prev) =>
      prev.map((p, idx) =>
        idx !== pIdx
          ? p
          : {
              ...p,
              paragraphs: [
                ...p.paragraphs,
                {
                  id: `p${p.passageNumber}-${p.paragraphs.length + 1}`,
                  label: null,
                  text: "",
                },
              ],
            }
      )
    );
  };

  const removeParagraph = (pIdx: number, paraIdx: number) => {
    setPassages((prev) =>
      prev.map((p, idx) =>
        idx !== pIdx || p.paragraphs.length <= 1
          ? p
          : { ...p, paragraphs: p.paragraphs.filter((_, pi) => pi !== paraIdx) }
      )
    );
  };

  const updateGroupField = <K extends keyof ReadingQuestionGroupDto>(
    gIdx: number,
    key: K,
    value: ReadingQuestionGroupDto[K]
  ) => {
    setGroups((prev) =>
      prev.map((g, idx) => (idx === gIdx ? { ...g, [key]: value } : g))
    );
  };

  const updateQuestionPrompt = (gIdx: number, qIdx: number, prompt: string) => {
    setGroups((prev) =>
      prev.map((g, idx) =>
        idx !== gIdx
          ? g
          : {
              ...g,
              questions: g.questions.map((q, qi) =>
                qi === qIdx ? { ...q, prompt } : q
              ),
            }
      )
    );
  };

  const updateAnswerSpec = (qNum: number, value: string) => {
    setAnswerKey((prev) => {
      const exists = prev.some((a) => a.questionNumber === qNum);
      if (exists) {
        return prev.map((a) =>
          a.questionNumber === qNum
            ? {
                ...a,
                correctAnswer: value,
                acceptableAnswers: value ? [value] : [],
                aiGenerated: false,
              }
            : a
        );
      }
      return [
        ...prev,
        {
          questionNumber: qNum,
          correctAnswer: value,
          acceptableAnswers: value ? [value] : [],
          aiGenerated: false,
        },
      ];
    });
  };

  const handleSave = async () => {
    if (!detail) return;
    setSaving(true);
    setError(null);
    try {
      const updated = await readingService.updateTest(detail.id, {
        title: title.trim() || detail.title,
        description: detail.description,
        testType,
        passages,
        questionGroups: groups,
        answerKey: showAnswersEditor
          ? answerKey.filter((a) => a.correctAnswer.trim().length > 0)
          : undefined,
      });
      onSaved(updated);
      onClose();
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Lưu chỉnh sửa thất bại. Kiểm tra lại các đoạn văn và câu hỏi.";
      setError(msg);
    } finally {
      setSaving(false);
    }
  };

  const allQuestionNumbers = groups.flatMap((g) => g.questions.map((q) => q.questionNumber));

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4"
      role="dialog"
      aria-modal="true"
    >
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-2xl w-full max-w-5xl max-h-[92vh] flex flex-col">
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h2 className="text-lg font-bold text-ink-900 dark:text-slate-100">
              Chỉnh sửa chi tiết cấu trúc đề Reading
            </h2>
            <p className="text-xs text-ink-500 dark:text-slate-400">
              Có thể sửa nội dung bài đọc, dạng câu hỏi hoặc dùng ký hiệu {"{{7}}"} cho ô điền khuyết.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-2 rounded-xl text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-6 space-y-6">
          {loading ? (
            <div className="py-16 flex items-center justify-center gap-2 text-brand-600 font-semibold">
              <Loader2 className="w-5 h-5 animate-spin" />
              Đang tải dữ liệu đề...
            </div>
          ) : (
            <>
              <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
                <div className="md:col-span-2">
                  <label className="block text-xs font-bold text-ink-600 dark:text-slate-300 mb-1">
                    Tên đề bài
                  </label>
                  <input
                    value={title}
                    onChange={(e) => setTitle(e.target.value)}
                    className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm font-semibold"
                  />
                </div>
                <div>
                  <label className="block text-xs font-bold text-ink-600 dark:text-slate-300 mb-1">
                    Loại đề IELTS
                  </label>
                  <select
                    value={testType}
                    onChange={(e) => setTestType(e.target.value as ReadingTestType)}
                    className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm font-semibold"
                  >
                    <option value="ACADEMIC">Academic</option>
                    <option value="GENERAL_TRAINING">General Training</option>
                  </select>
                </div>
              </div>

              {/* Passages */}
              <div className="space-y-4">
                <h3 className="text-sm font-bold text-ink-900 dark:text-slate-100">
                  Bài đọc (Passages)
                </h3>
                {passages.map((p, pIdx) => (
                  <div
                    key={p.passageNumber}
                    className="p-4 rounded-2xl border border-slate-200 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-800/40 space-y-3"
                  >
                    <div className="flex items-center justify-between gap-3">
                      <span className="text-xs font-bold uppercase tracking-wide text-brand-700 dark:text-emerald-300">
                        Passage {p.passageNumber}
                      </span>
                      <input
                        value={p.title}
                        onChange={(e) =>
                          setPassages((prev) =>
                            prev.map((item, i) =>
                              i === pIdx ? { ...item, title: e.target.value } : item
                            )
                          )
                        }
                        className="flex-1 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-sm font-semibold"
                      />
                      <button
                        type="button"
                        onClick={() => addParagraph(pIdx)}
                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 hover:border-brand-400"
                      >
                        <Plus className="w-3.5 h-3.5" /> Thêm đoạn
                      </button>
                    </div>
                    {p.paragraphs.map((para, paraIdx) => (
                      <div key={para.id + paraIdx} className="flex items-start gap-2">
                        <span className="mt-2 w-8 shrink-0 text-center text-xs font-bold text-ink-500">
                          {para.label || `#${paraIdx + 1}`}
                        </span>
                        <textarea
                          rows={3}
                          value={para.text}
                          onChange={(e) => updateParagraphText(pIdx, paraIdx, e.target.value)}
                          className="flex-1 px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs leading-relaxed"
                        />
                        {p.paragraphs.length > 1 && (
                          <button
                            type="button"
                            onClick={() => removeParagraph(pIdx, paraIdx)}
                            className="mt-1.5 p-1.5 rounded-lg text-rose-500 hover:bg-rose-50 dark:hover:bg-rose-950/40"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                ))}
              </div>

              {/* Question Groups */}
              <div className="space-y-4">
                <h3 className="text-sm font-bold text-ink-900 dark:text-slate-100">
                  Nhóm câu hỏi (Question Groups)
                </h3>
                {groups.map((g, gIdx) => (
                  <div
                    key={g.groupId + gIdx}
                    className="p-4 rounded-2xl border border-slate-200 dark:border-slate-700 space-y-3"
                  >
                    <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                      <div>
                        <label className="block text-[11px] font-bold text-ink-500 mb-1">
                          Dạng câu hỏi (Q{g.startQuestion}–{g.endQuestion})
                        </label>
                        <select
                          value={g.questionType}
                          onChange={(e) =>
                            updateGroupField(
                              gIdx,
                              "questionType",
                              e.target.value as ReadingQuestionType
                            )
                          }
                          className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs font-semibold"
                        >
                          {ALL_QUESTION_TYPES.map((t) => (
                            <option key={t} value={t}>
                              {QUESTION_TYPE_LABELS[t]}
                            </option>
                          ))}
                        </select>
                      </div>
                      <div className="md:col-span-2">
                        <label className="block text-[11px] font-bold text-ink-500 mb-1">
                          Hướng dẫn (Instruction)
                        </label>
                        <input
                          value={g.instruction}
                          onChange={(e) =>
                            updateGroupField(gIdx, "instruction", e.target.value)
                          }
                          className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
                        />
                      </div>
                    </div>

                    {g.contentTemplate !== null && g.contentTemplate !== undefined && (
                      <div>
                        <label className="block text-[11px] font-bold text-ink-500 mb-1">
                          Nội dung điền khuyết (dùng {"{{số câu}}"} tại vị trí trống)
                        </label>
                        <textarea
                          rows={4}
                          value={g.contentTemplate}
                          onChange={(e) =>
                            updateGroupField(gIdx, "contentTemplate", e.target.value)
                          }
                          className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs font-mono"
                        />
                      </div>
                    )}

                    <div className="space-y-2">
                      {g.questions.map((q, qIdx) => (
                        <div key={q.questionNumber} className="flex items-center gap-2">
                          <span className="w-9 text-xs font-bold text-brand-700 dark:text-emerald-300">
                            Q{q.questionNumber}
                          </span>
                          <input
                            value={q.prompt}
                            onChange={(e) =>
                              updateQuestionPrompt(gIdx, qIdx, e.target.value)
                            }
                            className="flex-1 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
                          />
                        </div>
                      ))}
                    </div>
                  </div>
                ))}
              </div>

              {/* Optional Spoiler-Guarded Answer Key Editor */}
              <div className="p-4 rounded-2xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800/40">
                <div className="flex items-center justify-between">
                  <div>
                    <h4 className="text-sm font-bold text-ink-900 dark:text-slate-100">
                      Chỉnh sửa Answer Key
                    </h4>
                    <p className="text-xs text-ink-500 dark:text-slate-400">
                      Mặc định ẩn để không làm lộ đáp án nếu bạn chuẩn bị tự làm đề này.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => setShowAnswersEditor((v) => !v)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900"
                  >
                    {showAnswersEditor ? (
                      <>
                        <EyeOff className="w-3.5 h-3.5" /> Ẩn đáp án
                      </>
                    ) : (
                      <>
                        <Eye className="w-3.5 h-3.5" /> Hiện / Sửa đáp án
                      </>
                    )}
                  </button>
                </div>

                {showAnswersEditor && (
                  <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-2.5 mt-4">
                    {allQuestionNumbers.map((qNum) => {
                      const found = answerKey.find((a) => a.questionNumber === qNum);
                      return (
                        <div key={qNum} className="flex items-center gap-2">
                          <span className="w-8 text-xs font-bold text-ink-600 dark:text-slate-300">
                            {qNum}.
                          </span>
                          <input
                            value={found?.correctAnswer ?? ""}
                            placeholder="Đáp án..."
                            onChange={(e) => updateAnswerSpec(qNum, e.target.value)}
                            className="flex-1 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
                          />
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>

              {error && (
                <div className="p-3 rounded-xl bg-rose-50 dark:bg-rose-950/50 border border-rose-200 text-rose-700 dark:text-rose-300 text-sm">
                  {error}
                </div>
              )}
            </>
          )}
        </div>

        <div className="px-6 py-4 border-t border-slate-200 dark:border-slate-800 flex items-center justify-end gap-3">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl text-sm font-semibold text-ink-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            Hủy
          </button>
          <button
            type="button"
            disabled={loading || saving}
            onClick={handleSave}
            className="inline-flex items-center gap-2 px-5 py-2 rounded-xl text-sm font-bold bg-brand-600 hover:bg-brand-700 text-white disabled:opacity-60"
          >
            {saving ? <Loader2 className="w-4 h-4 animate-spin" /> : <Save className="w-4 h-4" />}
            Lưu thay đổi
          </button>
        </div>
      </div>
    </div>
  );
}
