"use client";

import React, { useState } from "react";
import {
  AlertCircle,
  CheckCircle2,
  ImagePlus,
  Loader2,
  Play,
  Sparkles,
  X,
} from "lucide-react";
import { ieltsWritingService } from "../services/ieltsWritingService";
import type {
  IeltsModule,
  IeltsPracticeMode,
  IeltsPrompt,
  IeltsQuestionType,
  IeltsTaskType,
  IeltsVisualDataSpec,
} from "../types";
import {
  getQuestionTypeLabel,
  getQuestionTypesFor,
} from "../utils/ieltsFormatting";

export interface CustomPromptModalProps {
  open: boolean;
  isEn: boolean;
  onClose: () => void;
  onCreatedAndStart: (prompt: IeltsPrompt, practiceMode: IeltsPracticeMode) => void;
}

export function CustomPromptModal({
  open,
  isEn,
  onClose,
  onCreatedAndStart,
}: CustomPromptModalProps) {
  const [module, setModule] = useState<IeltsModule>("ACADEMIC");
  const [taskType, setTaskType] = useState<IeltsTaskType>("TASK_1");
  const [questionType, setQuestionType] = useState<IeltsQuestionType>("LINE_GRAPH");
  const [practiceMode, setPracticeMode] = useState<IeltsPracticeMode>("PRACTICE");

  const [title, setTitle] = useState("");
  const [topic, setTopic] = useState("");
  const [promptText, setPromptText] = useState("");
  const [bullets, setBullets] = useState<string[]>(["", "", ""]);
  const [expectedTone, setExpectedTone] = useState("FORMAL");

  const [imageUrl, setImageUrl] = useState("");
  const [visualSpec, setVisualSpec] = useState<IeltsVisualDataSpec | null>(null);
  const [uploadingChart, setUploadingChart] = useState(false);
  const [visionNotice, setVisionNotice] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!open) return null;

  const availableTypes = getQuestionTypesFor(module, taskType);

  const syncDefaultToneForType = (qt: IeltsQuestionType) => {
    if (qt === "FORMAL_LETTER") setExpectedTone("FORMAL");
    else if (qt === "SEMI_FORMAL_LETTER") setExpectedTone("SEMI_FORMAL");
    else if (qt === "INFORMAL_LETTER") setExpectedTone("INFORMAL");
  };

  const handleModuleChange = (nextModule: IeltsModule) => {
    setModule(nextModule);
    const nextTypes = getQuestionTypesFor(nextModule, taskType);
    if (!nextTypes.includes(questionType)) {
      setQuestionType(nextTypes[0]);
      syncDefaultToneForType(nextTypes[0]);
    }
  };

  const handleTaskTypeChange = (nextTask: IeltsTaskType) => {
    setTaskType(nextTask);
    const nextTypes = getQuestionTypesFor(module, nextTask);
    if (!nextTypes.includes(questionType)) {
      setQuestionType(nextTypes[0]);
      syncDefaultToneForType(nextTypes[0]);
    }
  };

  const handleQuestionTypeChange = (nextType: IeltsQuestionType) => {
    setQuestionType(nextType);
    syncDefaultToneForType(nextType);
  };

  const handleChartUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploadingChart(true);
    setError(null);
    setVisionNotice(null);
    try {
      const res = await ieltsWritingService.uploadChartImage(file, promptText);
      setImageUrl(res.imageUrl);
      setVisualSpec(res.visualDataSpec ?? null);
      setVisionNotice(res.visionNotice ?? null);
    } catch {
      setError(
        isEn
          ? "Failed to upload chart image (PNG/JPEG/WebP, max 10MB)."
          : "Không thể tải ảnh biểu đồ lên (chỉ hỗ trợ PNG/JPEG/WebP tối đa 10MB)."
      );
    } finally {
      setUploadingChart(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !promptText.trim()) {
      setError(isEn ? "Please fill in title and prompt text." : "Vui lòng nhập tiêu đề và nội dung đề bài.");
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      const cleanedBullets =
        module === "GENERAL_TRAINING" && taskType === "TASK_1"
          ? bullets.map((b) => b.trim()).filter(Boolean)
          : undefined;
      const resolvedTone =
        module === "GENERAL_TRAINING" && taskType === "TASK_1"
          ? expectedTone
          : undefined;

      const created = await ieltsWritingService.createCustomPrompt({
        module,
        taskType,
        questionType,
        title: title.trim(),
        topic: topic.trim() || "Custom",
        promptText: promptText.trim(),
        bulletPoints: cleanedBullets,
        expectedTone: resolvedTone,
        imageUrl: imageUrl.trim() || undefined,
        visualDataSpec: visualSpec,
      });
      onCreatedAndStart(created, practiceMode);
    } catch {
      setError(isEn ? "Could not save custom prompt." : "Không thể tạo đề bài mới.");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center p-4"
      onClick={onClose}
    >
      <div
        className="w-full max-w-2xl max-h-[90vh] overflow-y-auto rounded-2xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-900 p-5 sm:p-6 shadow-2xl space-y-4"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-ink-100 dark:border-slate-800 pb-3">
          <h2 className="text-base font-extrabold text-ink-900 dark:text-white">
            {isEn ? "Create Custom IELTS Writing Prompt" : "Tự nhập đề IELTS Writing riêng"}
          </h2>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg hover:bg-ink-100 dark:hover:bg-slate-800 text-ink-500 cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-[11px] font-bold text-ink-600 dark:text-slate-300 mb-1">
                Module
              </label>
              <select
                value={module}
                onChange={(e) => handleModuleChange(e.target.value as IeltsModule)}
                className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-xs font-bold"
              >
                <option value="ACADEMIC">Academic</option>
                <option value="GENERAL_TRAINING">General Training</option>
              </select>
            </div>
            <div>
              <label className="block text-[11px] font-bold text-ink-600 dark:text-slate-300 mb-1">
                Task
              </label>
              <select
                value={taskType}
                onChange={(e) => handleTaskTypeChange(e.target.value as IeltsTaskType)}
                className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-xs font-bold"
              >
                <option value="TASK_1">Task 1 (150+ words)</option>
                <option value="TASK_2">Task 2 (250+ words)</option>
              </select>
            </div>
            <div>
              <label className="block text-[11px] font-bold text-ink-600 dark:text-slate-300 mb-1">
                {isEn ? "Question Type" : "Dạng bài"}
              </label>
              <select
                value={questionType}
                onChange={(e) => handleQuestionTypeChange(e.target.value as IeltsQuestionType)}
                className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-xs font-bold"
              >
                {availableTypes.map((qt) => (
                  <option key={qt} value={qt}>
                    {getQuestionTypeLabel(qt, isEn)}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] font-bold text-ink-600 dark:text-slate-300 mb-1">
                {isEn ? "Title *" : "Tiêu đề ngắn *"}
              </label>
              <input
                type="text"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder={isEn ? "e.g., Global CO2 Emissions 2000–2020" : "VD: Lượng khí thải CO2 toàn cầu 2000–2020"}
                className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-xs"
              />
            </div>
            <div>
              <label className="block text-[11px] font-bold text-ink-600 dark:text-slate-300 mb-1">
                {isEn ? "Topic" : "Chủ đề"}
              </label>
              <input
                type="text"
                value={topic}
                onChange={(e) => setTopic(e.target.value)}
                placeholder="Environment, Education..."
                className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-xs"
              />
            </div>
          </div>

          <div>
            <label className="block text-[11px] font-bold text-ink-600 dark:text-slate-300 mb-1">
              {isEn ? "Prompt Text *" : "Nội dung đề bài *"}
            </label>
            <textarea
              rows={4}
              value={promptText}
              onChange={(e) => setPromptText(e.target.value)}
              placeholder={isEn ? "Paste the full IELTS Writing prompt..." : "Dán đề bài IELTS Writing vào đây..."}
              className="w-full rounded-xl border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-xs leading-relaxed"
            />
          </div>

          {module === "ACADEMIC" && taskType === "TASK_1" && (
            <div className="rounded-xl border border-dashed border-brand-300 dark:border-emerald-700/60 bg-brand-50/40 dark:bg-emerald-950/20 p-3.5 space-y-2.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="text-xs font-bold text-ink-800 dark:text-slate-200 flex items-center gap-1.5">
                  <ImagePlus className="h-4 w-4 text-brand-600" />
                  <span>
                    {isEn
                      ? "Upload Chart / Diagram / Map (AI Vision extracts exact numbers)"
                      : "Tải ảnh biểu đồ / quy trình / bản đồ (AI Vision tự đọc số liệu để chấm TA chuẩn)"}
                  </span>
                </div>
                <label className="inline-flex items-center gap-1.5 rounded-lg bg-brand-600 hover:bg-brand-700 px-3 py-1.5 text-[11px] font-bold text-white cursor-pointer">
                  {uploadingChart ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Sparkles className="h-3.5 w-3.5" />}
                  <span>{uploadingChart ? (isEn ? "Analyzing..." : "Đang đọc ảnh...") : (isEn ? "Choose Image" : "Chọn ảnh biểu đồ")}</span>
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    onChange={handleChartUpload}
                    className="hidden"
                    disabled={uploadingChart}
                  />
                </label>
              </div>

              {imageUrl && (
                <img
                  src={imageUrl}
                  alt="Uploaded Task 1 Chart"
                  className="max-h-48 w-full object-contain rounded-lg bg-white border border-ink-200 dark:border-slate-700"
                />
              )}
              {visionNotice && (
                <div className="text-[11px] font-semibold text-brand-700 dark:text-emerald-300 flex items-center gap-1.5">
                  <CheckCircle2 className="h-3.5 w-3.5 shrink-0" />
                  <span>{visionNotice}</span>
                </div>
              )}
              {visualSpec && (
                <div className="rounded-lg bg-white/90 dark:bg-slate-900 p-2.5 text-[11px] text-ink-700 dark:text-slate-300 space-y-1 border border-ink-200/70 dark:border-slate-700">
                  <div className="font-extrabold text-ink-900 dark:text-white">
                    {isEn ? "Extracted Chart Ground-Truth:" : "Dữ liệu chuẩn đã trích xuất:"} {visualSpec.title}
                  </div>
                  {visualSpec.overviewTrends && visualSpec.overviewTrends.length > 0 && (
                    <div>• {visualSpec.overviewTrends[0]}</div>
                  )}
                  {visualSpec.keyNumbers && visualSpec.keyNumbers.length > 0 && (
                    <div className="text-[10px] text-ink-500">
                      {visualSpec.keyNumbers.slice(0, 6).map((n) => `${n.label}: ${n.value}`).join(" | ")}
                    </div>
                  )}
                </div>
              )}
            </div>
          )}

          {module === "GENERAL_TRAINING" && taskType === "TASK_1" && (
            <div className="space-y-2 rounded-xl border border-ink-200 dark:border-slate-700 p-3">
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-bold text-ink-800 dark:text-slate-200">
                  {isEn ? "3 Letter Bullet Points & Tone" : "3 ý yêu cầu trong thư & Tone"}
                </span>
                <select
                  value={expectedTone}
                  onChange={(e) => setExpectedTone(e.target.value)}
                  className="rounded-lg border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-2 py-1 text-[11px] font-bold"
                >
                  <option value="FORMAL">Formal</option>
                  <option value="SEMI_FORMAL">Semi-Formal</option>
                  <option value="INFORMAL">Informal</option>
                </select>
              </div>
              {bullets.map((b, i) => (
                <input
                  key={i}
                  type="text"
                  value={b}
                  onChange={(e) => {
                    const next = [...bullets];
                    next[i] = e.target.value;
                    setBullets(next);
                  }}
                  placeholder={`Bullet ${i + 1}`}
                  className="w-full rounded-lg border border-ink-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-2.5 py-1.5 text-xs"
                />
              ))}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-ink-100 dark:border-slate-800">
            <div className="inline-flex rounded-xl bg-ink-100 dark:bg-slate-800 p-1">
              <button
                type="button"
                onClick={() => setPracticeMode("PRACTICE")}
                className={`rounded-lg px-3 py-1.5 text-xs font-bold cursor-pointer ${
                  practiceMode === "PRACTICE"
                    ? "bg-white dark:bg-slate-700 text-brand-700 dark:text-emerald-300 shadow-2xs"
                    : "text-ink-600 dark:text-slate-300"
                }`}
              >
                {isEn ? "Practice Mode" : "Chế độ Luyện tập"}
              </button>
              <button
                type="button"
                onClick={() => setPracticeMode("STRICT_EXAM")}
                className={`rounded-lg px-3 py-1.5 text-xs font-bold cursor-pointer ${
                  practiceMode === "STRICT_EXAM"
                    ? "bg-white dark:bg-slate-700 text-coral-600 dark:text-coral-300 shadow-2xs"
                    : "text-ink-600 dark:text-slate-300"
                }`}
              >
                {isEn ? "Strict Exam" : "Phòng thi thật"}
              </button>
            </div>

            <button
              type="submit"
              disabled={submitting || uploadingChart}
              className="inline-flex items-center gap-2 rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-60 px-4 py-2 text-xs font-extrabold text-white shadow-brand cursor-pointer"
            >
              {submitting ? <Loader2 className="h-4 w-4 animate-spin" /> : <Play className="h-4 w-4" />}
              <span>{isEn ? "Create & Start Writing" : "Tạo đề & Bắt đầu viết"}</span>
            </button>
          </div>

          {error && (
            <div className="flex items-center gap-2 rounded-xl border border-rose-200 bg-rose-50 px-3 py-2 text-xs font-semibold text-rose-700">
              <AlertCircle className="h-4 w-4 shrink-0" />
              <span>{error}</span>
            </div>
          )}
        </form>
      </div>
    </div>
  );
}
