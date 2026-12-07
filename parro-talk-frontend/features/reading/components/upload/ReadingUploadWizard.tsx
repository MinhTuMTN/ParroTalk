"use client";

import React, { useRef, useState } from "react";
import Link from "next/link";
import {
  ArrowLeft,
  ClipboardType,
  FileUp,
  Loader2,
  Menu,
  Sparkles,
  UploadCloud,
} from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import { readingService } from "../../services/readingService";
import type {
  ReadingStructureVerificationDto,
  ReadingTestType,
} from "../../types/reading";
import { ReadingStructureConfirmCard } from "./ReadingStructureConfirmCard";

export function ReadingUploadWizard() {
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { openMobileMenu } = useUI();

  const [inputMode, setInputMode] = useState<"FILE" | "PASTE">("FILE");
  const [file, setFile] = useState<File | null>(null);
  const [title, setTitle] = useState("");
  const [testType, setTestType] = useState<ReadingTestType>("ACADEMIC");
  const [rawText, setRawText] = useState("");
  const [rawAnswerKey, setRawAnswerKey] = useState("");
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [verification, setVerification] =
    useState<ReadingStructureVerificationDto | null>(null);

  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const handleFileChange = (selected: File | null) => {
    if (!selected) return;
    const lower = selected.name.toLowerCase();
    if (!lower.endsWith(".pdf") && !lower.endsWith(".docx") && !lower.endsWith(".txt")) {
      setError("Định dạng chưa được hỗ trợ. Vui lòng chọn file .pdf, .docx hoặc .txt.");
      return;
    }
    setError(null);
    setFile(selected);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setUploading(true);
    try {
      if (inputMode === "FILE") {
        if (!file) {
          setError("Vui lòng chọn file đề Reading để tải lên.");
          setUploading(false);
          return;
        }
        const res = await readingService.uploadFile({
          file,
          title,
          testType,
          rawAnswerKey,
        });
        setVerification(res);
      } else {
        if (!rawText.trim()) {
          setError("Vui lòng dán nội dung bài đọc và câu hỏi.");
          setUploading(false);
          return;
        }
        const res = await readingService.uploadPastedText({
          title: title.trim() || undefined,
          testType,
          rawText,
          rawAnswerKey: rawAnswerKey.trim() || undefined,
        });
        setVerification(res);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Không thể tách cấu trúc đề từ nội dung này. Vui lòng kiểm tra lại file hoặc thử dán văn bản.";
      setError(msg);
    } finally {
      setUploading(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#F8FAF9] dark:bg-slate-950 pb-16">
      <div className="sticky top-0 z-30 bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border-b border-slate-200/80 dark:border-slate-800">
        <div className="max-w-5xl mx-auto px-4 sm:px-6 py-3.5 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={openMobileMenu}
              className="lg:hidden p-2 rounded-xl text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
              aria-label="Mở menu"
            >
              <Menu className="w-5 h-5" />
            </button>
            <Link
              href="/reading"
              className="inline-flex items-center gap-1.5 text-sm font-bold text-ink-600 dark:text-slate-300 hover:text-brand-600"
            >
              <ArrowLeft className="w-4 h-4" />
              Quay lại Kho Reading
            </Link>
          </div>
          {isAuthenticated ? (
            <UserMenu />
          ) : (
            <Link
              href="/login"
              className="px-4 py-2 rounded-xl text-xs sm:text-sm font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-ink-800 dark:text-slate-100 hover:border-brand-400 transition-colors"
            >
              Đăng nhập
            </Link>
          )}
        </div>
      </div>

      <div className="max-w-4xl mx-auto px-4 sm:px-6 pt-8 space-y-6">
        <div>
          <h1 className="text-2xl sm:text-3xl font-extrabold text-ink-900 dark:text-slate-100">
            Upload đề Reading &amp; Tự động tách cấu trúc
          </h1>
          <p className="text-sm text-ink-600 dark:text-slate-400 mt-1.5">
            Hỗ trợ file PDF (cả văn bản lẫn bản scan/chụp), DOCX (giữ nguyên bảng &amp; hình ảnh), TXT hoặc dán trực tiếp. Hệ thống tự tách đâu là bài đọc, đâu là câu hỏi và đáp án.
          </p>
        </div>

        {!isAuthLoading && !isAuthenticated ? (
          <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-8 text-center space-y-4">
            <p className="text-base font-bold text-ink-900 dark:text-slate-100">
              Đăng nhập để tải lên đề Reading riêng của bạn
            </p>
            <p className="text-sm text-ink-500 dark:text-slate-400">
              Đề bạn tải lên được lưu riêng tư trong tài khoản để luyện tập nhiều lần và lưu tiến độ.
            </p>
            <Link
              href="/login"
              className="inline-flex items-center gap-2 px-6 py-3 rounded-2xl bg-brand-600 text-white font-bold text-sm hover:bg-brand-700"
            >
              Đăng nhập ngay
            </Link>
          </div>
        ) : verification ? (
          <ReadingStructureConfirmCard
            verification={verification}
            onUpdated={setVerification}
            onResetUpload={() => {
              setVerification(null);
              setFile(null);
            }}
          />
        ) : (
          <form
            onSubmit={handleSubmit}
            className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-sm p-6 sm:p-8 space-y-6"
          >
            {/* Input Method Tabs */}
            <div className="inline-flex p-1 rounded-2xl bg-ink-100 dark:bg-slate-800">
              <button
                type="button"
                onClick={() => setInputMode("FILE")}
                className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-sm font-bold transition-all ${
                  inputMode === "FILE"
                    ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                    : "text-ink-600 dark:text-slate-400"
                }`}
              >
                <FileUp className="w-4 h-4" />
                Upload File (PDF / DOCX / TXT)
              </button>
              <button
                type="button"
                onClick={() => setInputMode("PASTE")}
                className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-sm font-bold transition-all ${
                  inputMode === "PASTE"
                    ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                    : "text-ink-600 dark:text-slate-400"
                }`}
              >
                <ClipboardType className="w-4 h-4" />
                Dán văn bản đề
              </button>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <div className="sm:col-span-2">
                <label className="block text-xs font-bold text-ink-700 dark:text-slate-300 mb-1.5">
                  Tên đề Reading (tùy chọn — để trống AI tự đặt theo tiêu đề bài)
                </label>
                <input
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  placeholder="Ví dụ: Cambridge IELTS 18 Test 2..."
                  className="w-full px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-ink-700 dark:text-slate-300 mb-1.5">
                  Định dạng IELTS
                </label>
                <select
                  value={testType}
                  onChange={(e) => setTestType(e.target.value as ReadingTestType)}
                  className="w-full px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm font-semibold"
                >
                  <option value="ACADEMIC">Academic</option>
                  <option value="GENERAL_TRAINING">General Training</option>
                </select>
              </div>
            </div>

            {inputMode === "FILE" ? (
              <div
                onDragOver={(e) => e.preventDefault()}
                onDrop={(e) => {
                  e.preventDefault();
                  const dropped = e.dataTransfer.files?.[0] ?? null;
                  handleFileChange(dropped);
                }}
                onClick={() => fileInputRef.current?.click()}
                className="cursor-pointer border-2 border-dashed border-brand-300 dark:border-emerald-700 hover:border-brand-500 rounded-3xl p-8 text-center bg-brand-50/40 dark:bg-emerald-950/20 transition-colors"
              >
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".pdf,.docx,.txt"
                  className="hidden"
                  onChange={(e) => handleFileChange(e.target.files?.[0] ?? null)}
                />
                <UploadCloud className="w-10 h-10 mx-auto text-brand-600 dark:text-emerald-400 mb-3" />
                {file ? (
                  <div className="space-y-1">
                    <p className="text-base font-bold text-brand-700 dark:text-emerald-300">
                      {file.name}
                    </p>
                    <p className="text-xs text-ink-500 dark:text-slate-400">
                      {(file.size / 1024).toFixed(1)} KB · Bấm để chọn file khác
                    </p>
                  </div>
                ) : (
                  <div className="space-y-1">
                    <p className="text-sm font-bold text-ink-800 dark:text-slate-200">
                      Kéo thả file vào đây hoặc bấm để chọn từ máy
                    </p>
                    <p className="text-xs text-ink-500 dark:text-slate-400">
                      Hỗ trợ .PDF (kể cả trang scan/chụp), .DOCX, .TXT (tối đa 25MB)
                    </p>
                  </div>
                )}
              </div>
            ) : (
              <div>
                <label className="block text-xs font-bold text-ink-700 dark:text-slate-300 mb-1.5">
                  Nội dung bài đọc và câu hỏi
                </label>
                <textarea
                  rows={11}
                  value={rawText}
                  onChange={(e) => setRawText(e.target.value)}
                  placeholder="Dán toàn bộ bài đọc + câu hỏi vào đây. AI sẽ tự nhận diện đâu là đoạn văn Reading và đâu là từng nhóm câu hỏi IELTS..."
                  className="w-full p-4 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm leading-relaxed"
                />
              </div>
            )}

            <div>
              <label className="block text-xs font-bold text-ink-700 dark:text-slate-300 mb-1.5">
                Answer Key đi kèm (tùy chọn — bỏ trống nếu file đã có ở cuối hoặc muốn AI tự giải sau)
              </label>
              <textarea
                rows={3}
                value={rawAnswerKey}
                onChange={(e) => setRawAnswerKey(e.target.value)}
                placeholder="Ví dụ: 1. TRUE  2. FALSE  3. solar power ..."
                className="w-full p-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
              />
            </div>

            {error && (
              <div className="p-3.5 rounded-2xl bg-rose-50 dark:bg-rose-950/50 border border-rose-200 dark:border-rose-800 text-sm text-rose-700 dark:text-rose-300">
                {error}
              </div>
            )}

            <div className="flex items-center justify-end gap-3 pt-2">
              <button
                type="submit"
                disabled={uploading}
                className="inline-flex items-center gap-2 px-7 py-3 rounded-2xl text-sm font-extrabold bg-brand-600 hover:bg-brand-700 text-white shadow-md disabled:opacity-60"
              >
                {uploading ? (
                  <>
                    <Loader2 className="w-4 h-4 animate-spin" />
                    Đang đọc tài liệu &amp; tách đề bằng AI...
                  </>
                ) : (
                  <>
                    <Sparkles className="w-4 h-4" />
                    Phân tích &amp; Tách đề Reading
                  </>
                )}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
