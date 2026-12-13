"use client";

import React, { useEffect, useId, useRef, useState } from "react";
import {
  AlertCircle,
  FileText,
  Globe,
  KeyRound,
  Loader2,
  Lock,
  Sparkles,
  Upload,
  X,
} from "lucide-react";
import Button from "@/components/ui/Button";
import type {
  ReadingStructureVerificationDto,
  ReadingTestType,
  ReadingTestVisibility,
} from "@/features/reading/types/reading";
import { adminReadingService } from "../services/adminReadingService";
import { CEFR_LEVELS } from "../types";

interface AdminReadingUploadModalProps {
  isOpen: boolean;
  onClose: () => void;
  existingCategories: string[];
  onCreated: (result: ReadingStructureVerificationDto) => void;
}

type UploadMode = "file" | "text";

const ACCEPTED_EXTENSIONS = [".pdf", ".docx", ".txt"];
const MAX_FILE_SIZE_BYTES = 25 * 1024 * 1024; // 25MB

function extractApiError(err: unknown): string {
  if (typeof err === "object" && err !== null) {
    const maybeAxios = err as {
      response?: { data?: { message?: string; error?: string } };
      message?: string;
    };
    const msg = maybeAxios.response?.data?.message || maybeAxios.response?.data?.error;
    if (msg) return msg;
    if (maybeAxios.message) return maybeAxios.message;
  }
  return "Không thể tạo đề bằng AI. Vui lòng thử lại.";
}

export default function AdminReadingUploadModal({
  isOpen,
  onClose,
  existingCategories,
  onCreated,
}: AdminReadingUploadModalProps) {
  const titleId = useId();
  const categoryListId = useId();
  const fileInputId = useId();
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [mode, setMode] = useState<UploadMode>("file");
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const [rawText, setRawText] = useState("");

  const [title, setTitle] = useState("");
  const [testType, setTestType] = useState<ReadingTestType>("ACADEMIC");
  const [category, setCategory] = useState("");
  const [cefrLevel, setCefrLevel] = useState("");
  const [visibility, setVisibility] = useState<ReadingTestVisibility>("PUBLIC");
  const [rawAnswerKey, setRawAnswerKey] = useState("");

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !submitting) {
        setError("");
        onClose();
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [isOpen, submitting, onClose]);

  const resetForm = () => {
    setMode("file");
    setSelectedFile(null);
    setRawText("");
    setTitle("");
    setTestType("ACADEMIC");
    setCategory("");
    setCefrLevel("");
    setVisibility("PUBLIC");
    setRawAnswerKey("");
    setError("");
  };

  const handleClose = () => {
    if (submitting) return;
    setError("");
    onClose();
  };

  const validateAndSelectFile = (file: File | null) => {
    setError("");
    if (!file) {
      setSelectedFile(null);
      return;
    }
    const lower = file.name.toLowerCase();
    const isValidExt = ACCEPTED_EXTENSIONS.some((ext) => lower.endsWith(ext));
    if (!isValidExt) {
      setSelectedFile(null);
      if (fileInputRef.current) fileInputRef.current.value = "";
      setError("Chỉ hỗ trợ file định dạng PDF, DOCX hoặc TXT.");
      return;
    }
    if (file.size > MAX_FILE_SIZE_BYTES) {
      setSelectedFile(null);
      if (fileInputRef.current) fileInputRef.current.value = "";
      setError("Kích thước file vượt quá giới hạn 25MB.");
      return;
    }
    setSelectedFile(file);
  };

  const handleDrop = (e: React.DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    e.stopPropagation();
    setIsDragging(false);
    if (submitting) return;
    const dropped = e.dataTransfer.files?.[0] ?? null;
    validateAndSelectFile(dropped);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError("");

    if (mode === "file" && !selectedFile) {
      setError("Vui lòng chọn một file PDF, DOCX hoặc TXT để tải lên.");
      return;
    }
    if (mode === "text" && rawText.trim().length < 50) {
      setError("Vui lòng dán nội dung bài đọc và câu hỏi (tối thiểu 50 ký tự).");
      return;
    }

    setSubmitting(true);
    try {
      const result =
        mode === "file" && selectedFile
          ? await adminReadingService.uploadFile({
              file: selectedFile,
              title: title.trim() || undefined,
              testType,
              category: category.trim() || undefined,
              cefrLevel: cefrLevel || undefined,
              visibility,
              rawAnswerKey: rawAnswerKey.trim() || undefined,
            })
          : await adminReadingService.uploadPastedText({
              rawText: rawText.trim(),
              title: title.trim() || undefined,
              testType,
              category: category.trim() || undefined,
              cefrLevel: cefrLevel || undefined,
              visibility,
              rawAnswerKey: rawAnswerKey.trim() || undefined,
            });

      resetForm();
      onCreated(result);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setSubmitting(false);
    }
  };

  if (!isOpen) return null;

  return (
    <div
      className="fixed inset-0 z-[90] flex items-center justify-center p-4 sm:p-6"
      role="dialog"
      aria-modal="true"
      aria-labelledby={titleId}
    >
      {/* Backdrop */}
      <div
        className="absolute inset-0 bg-slate-950/60 backdrop-blur-xs transition-opacity"
        onClick={handleClose}
      />

      {/* Modal Container */}
      <div className="relative z-10 flex max-h-[92vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl dark:border-slate-800 dark:bg-slate-900">
        {/* Header */}
        <div className="flex items-start justify-between gap-4 border-b border-slate-200 bg-slate-50/70 px-6 py-4 dark:border-slate-800 dark:bg-slate-900/80">
          <div className="flex items-start gap-3">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-emerald-100 text-emerald-700 dark:bg-emerald-950/70 dark:text-emerald-300">
              <Sparkles className="h-5 w-5" aria-hidden="true" />
            </div>
            <div>
              <h2
                id={titleId}
                className="text-lg font-bold tracking-tight text-slate-900 dark:text-white"
              >
                Tạo đề IELTS Reading bằng AI
              </h2>
              <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                Tải file PDF/DOCX/TXT hoặc dán trực tiếp nội dung. AI sẽ tự động tách đoạn văn, nhóm câu hỏi và đáp án.
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={handleClose}
            disabled={submitting}
            aria-label="Đóng hộp thoại"
            className="cursor-pointer rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-slate-200/70 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:opacity-40 dark:hover:bg-slate-800 dark:hover:text-slate-200"
          >
            <X className="h-5 w-5" aria-hidden="true" />
          </button>
        </div>

        {/* Body */}
        <form onSubmit={handleSubmit} className="flex flex-1 flex-col overflow-hidden">
          <div className="flex-1 space-y-5 overflow-y-auto px-6 py-5">
            {error && (
              <div
                role="alert"
                className="flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700 dark:border-rose-900/80 dark:bg-rose-950/50 dark:text-rose-300"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{error}</span>
              </div>
            )}

            {/* Mode Switcher */}
            <div
              role="tablist"
              aria-label="Nguồn nhập đề thi"
              className="grid grid-cols-2 gap-2 rounded-xl border border-slate-200 bg-slate-100/80 p-1 dark:border-slate-800 dark:bg-slate-800/60"
            >
              <button
                type="button"
                role="tab"
                aria-selected={mode === "file"}
                disabled={submitting}
                onClick={() => {
                  setMode("file");
                  setError("");
                }}
                className={`flex cursor-pointer items-center justify-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
                  mode === "file"
                    ? "bg-white text-emerald-700 shadow-xs dark:bg-slate-900 dark:text-emerald-300"
                    : "text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200"
                }`}
              >
                <Upload className="h-4 w-4" aria-hidden="true" />
                Tải file (PDF / DOCX / TXT)
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={mode === "text"}
                disabled={submitting}
                onClick={() => {
                  setMode("text");
                  setError("");
                }}
                className={`flex cursor-pointer items-center justify-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
                  mode === "text"
                    ? "bg-white text-emerald-700 shadow-xs dark:bg-slate-900 dark:text-emerald-300"
                    : "text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200"
                }`}
              >
                <FileText className="h-4 w-4" aria-hidden="true" />
                Dán văn bản (Paste Text)
              </button>
            </div>

            {/* Source Input */}
            {mode === "file" ? (
              <div>
                <label
                  htmlFor={fileInputId}
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  File đề thi <span className="text-rose-500">*</span>
                </label>
                <div
                  onDragOver={(e) => {
                    e.preventDefault();
                    if (!submitting) setIsDragging(true);
                  }}
                  onDragLeave={() => setIsDragging(false)}
                  onDrop={handleDrop}
                  className={`flex flex-col items-center justify-center rounded-xl border-2 border-dashed px-5 py-6 text-center transition-colors ${
                    isDragging
                      ? "border-emerald-500 bg-emerald-50/70 dark:bg-emerald-950/30"
                      : "border-slate-300 bg-slate-50/60 hover:border-emerald-400 dark:border-slate-700 dark:bg-slate-800/40 dark:hover:border-emerald-600"
                  }`}
                >
                  <input
                    id={fileInputId}
                    ref={fileInputRef}
                    type="file"
                    accept=".pdf,.docx,.txt,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,text/plain"
                    onChange={(e) => validateAndSelectFile(e.target.files?.[0] ?? null)}
                    disabled={submitting}
                    className="sr-only"
                  />

                  {selectedFile ? (
                    <div className="flex w-full items-center justify-between gap-3 rounded-xl border border-emerald-200 bg-white px-4 py-3 text-left dark:border-emerald-800/70 dark:bg-slate-900">
                      <div className="flex min-w-0 items-center gap-3">
                        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
                          <FileText className="h-5 w-5" aria-hidden="true" />
                        </div>
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-slate-900 dark:text-white">
                            {selectedFile.name}
                          </p>
                          <p className="text-xs text-slate-500 dark:text-slate-400">
                            {(selectedFile.size / 1024).toFixed(1)} KB
                          </p>
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => {
                          setSelectedFile(null);
                          if (fileInputRef.current) fileInputRef.current.value = "";
                        }}
                        disabled={submitting}
                        aria-label="Xóa file đã chọn"
                        className="cursor-pointer rounded-lg p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 dark:hover:bg-rose-950/40 dark:hover:text-rose-400"
                      >
                        <X className="h-4 w-4" aria-hidden="true" />
                      </button>
                    </div>
                  ) : (
                    <>
                      <Upload
                        className="mb-2 h-8 w-8 text-slate-400 dark:text-slate-500"
                        aria-hidden="true"
                      />
                      <p className="text-sm font-medium text-slate-700 dark:text-slate-200">
                        Kéo thả file vào đây hoặc{" "}
                        <button
                          type="button"
                          onClick={() => fileInputRef.current?.click()}
                          disabled={submitting}
                          className="cursor-pointer font-semibold text-emerald-600 underline-offset-2 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 dark:text-emerald-400"
                        >
                          chọn từ máy tính
                        </button>
                      </p>
                      <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                        Hỗ trợ .PDF, .DOCX, .TXT — Tối đa 25MB (không giới hạn lượt upload với Admin)
                      </p>
                    </>
                  )}
                </div>
              </div>
            ) : (
              <div>
                <label
                  htmlFor="admin-reading-raw-text"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Nội dung bài đọc & câu hỏi <span className="text-rose-500">*</span>
                </label>
                <textarea
                  id="admin-reading-raw-text"
                  rows={7}
                  value={rawText}
                  onChange={(e) => setRawText(e.target.value)}
                  disabled={submitting}
                  placeholder="Dán toàn bộ nội dung bài đọc (Passage 1, 2, 3...) và danh sách câu hỏi vào đây..."
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:opacity-60 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100 dark:placeholder:text-slate-500"
                />
                <p className="mt-1 text-right text-xs text-slate-500 dark:text-slate-400">
                  {rawText.trim().length.toLocaleString()} ký tự
                </p>
              </div>
            )}

            {/* Metadata Grid */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div className="sm:col-span-2">
                <label
                  htmlFor="admin-reading-title"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Tiêu đề đề thi (tùy chọn)
                </label>
                <input
                  id="admin-reading-title"
                  type="text"
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  disabled={submitting}
                  placeholder="Để trống để AI tự đặt theo nội dung bài đọc..."
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:opacity-60 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100 dark:placeholder:text-slate-500"
                />
              </div>

              <div>
                <label
                  htmlFor="admin-reading-type"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Loại đề
                </label>
                <select
                  id="admin-reading-type"
                  value={testType}
                  onChange={(e) => setTestType(e.target.value as ReadingTestType)}
                  disabled={submitting}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:opacity-60 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100"
                >
                  <option value="ACADEMIC">IELTS Academic</option>
                  <option value="GENERAL_TRAINING">IELTS General Training</option>
                </select>
              </div>

              <div>
                <label
                  htmlFor="admin-reading-cefr"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Trình độ CEFR
                </label>
                <select
                  id="admin-reading-cefr"
                  value={cefrLevel}
                  onChange={(e) => setCefrLevel(e.target.value)}
                  disabled={submitting}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:opacity-60 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100"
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
                  htmlFor="admin-reading-category"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
                >
                  Danh mục (Category)
                </label>
                <input
                  id="admin-reading-category"
                  type="text"
                  list={categoryListId}
                  value={category}
                  onChange={(e) => setCategory(e.target.value)}
                  disabled={submitting}
                  placeholder="VD: Cambridge 19, Environment, Science..."
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:opacity-60 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100 dark:placeholder:text-slate-500"
                />
                <datalist id={categoryListId}>
                  {existingCategories.map((cat) => (
                    <option key={cat} value={cat} />
                  ))}
                </datalist>
              </div>

              <div>
                <span className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300">
                  Chế độ hiển thị
                </span>
                <div className="grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    aria-pressed={visibility === "PUBLIC"}
                    disabled={submitting}
                    onClick={() => setVisibility("PUBLIC")}
                    className={`flex cursor-pointer items-center justify-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
                      visibility === "PUBLIC"
                        ? "border-emerald-500 bg-emerald-50 text-emerald-700 dark:border-emerald-500 dark:bg-emerald-950/60 dark:text-emerald-300"
                        : "border-slate-300 bg-white text-slate-600 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800/60 dark:text-slate-300"
                    }`}
                  >
                    <Globe className="h-3.5 w-3.5" aria-hidden="true" />
                    PUBLIC
                  </button>
                  <button
                    type="button"
                    aria-pressed={visibility === "PRIVATE"}
                    disabled={submitting}
                    onClick={() => setVisibility("PRIVATE")}
                    className={`flex cursor-pointer items-center justify-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-semibold transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 ${
                      visibility === "PRIVATE"
                        ? "border-slate-700 bg-slate-900 text-white dark:border-slate-400 dark:bg-slate-700 dark:text-white"
                        : "border-slate-300 bg-white text-slate-600 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-800/60 dark:text-slate-300"
                    }`}
                  >
                    <Lock className="h-3.5 w-3.5" aria-hidden="true" />
                    PRIVATE
                  </button>
                </div>
              </div>
            </div>

            {/* Optional Raw Answer Key */}
            <div>
              <label
                htmlFor="admin-reading-answer-key"
                className="mb-1.5 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-300"
              >
                <KeyRound className="h-3.5 w-3.5 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
                Đáp án thô (tùy chọn)
              </label>
              <textarea
                id="admin-reading-answer-key"
                rows={3}
                value={rawAnswerKey}
                onChange={(e) => setRawAnswerKey(e.target.value)}
                disabled={submitting}
                placeholder="VD: 1. TRUE, 2. FALSE, 3. NOT GIVEN, 4. B, 5. environment..."
                className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:opacity-60 dark:border-slate-700 dark:bg-slate-800/70 dark:text-slate-100 dark:placeholder:text-slate-500"
              />
            </div>

            {submitting && (
              <div
                role="status"
                aria-live="polite"
                className="flex items-center gap-3 rounded-xl border border-emerald-200 bg-emerald-50/80 px-4 py-3 text-sm text-emerald-800 dark:border-emerald-900 dark:bg-emerald-950/40 dark:text-emerald-300"
              >
                <Loader2 className="h-4 w-4 shrink-0 animate-spin" aria-hidden="true" />
                <span>
                  AI đang phân tích cấu trúc bài đọc, câu hỏi và đáp án. Quá trình này có thể mất 15–45 giây...
                </span>
              </div>
            )}
          </div>

          {/* Footer */}
          <div className="flex items-center justify-end gap-2.5 border-t border-slate-200 bg-slate-50/70 px-6 py-4 dark:border-slate-800 dark:bg-slate-900/80">
            <Button
              type="button"
              variant="outline"
              onClick={handleClose}
              disabled={submitting}
              className="dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-800"
            >
              Hủy
            </Button>
            <Button
              type="submit"
              variant="primary"
              isLoading={submitting}
              leftIcon={<Sparkles className="h-4 w-4" aria-hidden="true" />}
            >
              {submitting ? "Đang phân tích..." : "Phân tích & Tạo đề"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
