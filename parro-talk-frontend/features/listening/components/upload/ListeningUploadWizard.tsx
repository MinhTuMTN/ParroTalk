"use client";

import React, { useRef, useState } from "react";
import Link from "next/link";
import {
  ArrowLeft,
  ClipboardType,
  FileUp,
  Headphones,
  Loader2,
  Menu,
  Sparkles,
  UploadCloud,
} from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUI } from "@/hooks/useUI";
import UserMenu from "@/components/common/UserMenu";
import { listeningService } from "../../services/listeningService";
import type {
  ListeningAudioMode,
  ListeningStructureVerificationDto,
} from "../../types/listening";
import { ListeningStructureConfirmCard } from "./ListeningStructureConfirmCard";

export function ListeningUploadWizard() {
  const { isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { openMobileMenu } = useUI();

  const [audioMode, setAudioMode] = useState<ListeningAudioMode>("SINGLE_COMBINED");
  const [combinedAudioFile, setCombinedAudioFile] = useState<File | null>(null);
  const [audioUrl, setAudioUrl] = useState("");
  const [partAudioFiles, setPartAudioFiles] = useState<(File | null)[]>([null, null, null, null]);
  const [partAudioUrls, setPartAudioUrls] = useState<string[]>(["", "", "", ""]);

  const [inputMode, setInputMode] = useState<"FILE" | "PASTE">("FILE");
  const [questionFile, setQuestionFile] = useState<File | null>(null);
  const [rawQuestionText, setRawQuestionText] = useState("");
  const [title, setTitle] = useState("");
  const [rawTranscript, setRawTranscript] = useState("");
  const [rawAnswerKey, setRawAnswerKey] = useState("");
  const [autoTranscribe, setAutoTranscribe] = useState(true);

  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [verification, setVerification] =
    useState<ListeningStructureVerificationDto | null>(null);

  const questionFileRef = useRef<HTMLInputElement | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setUploading(true);
    try {
      if (inputMode === "FILE" && !questionFile) {
        setError("Vui lòng chọn file đề câu hỏi (.pdf, .docx hoặc .txt).");
        setUploading(false);
        return;
      }
      if (inputMode === "PASTE" && !rawQuestionText.trim()) {
        setError("Vui lòng dán nội dung câu hỏi Listening.");
        setUploading(false);
        return;
      }

      const res = await listeningService.uploadFiles({
        questionFile: inputMode === "FILE" ? questionFile : null,
        rawQuestionText: inputMode === "PASTE" ? rawQuestionText : undefined,
        combinedAudioFile: audioMode === "SINGLE_COMBINED" ? combinedAudioFile : null,
        audioUrl: audioMode === "SINGLE_COMBINED" ? audioUrl : undefined,
        partAudioFiles: audioMode === "PER_PART" ? partAudioFiles : undefined,
        partAudioUrls:
          audioMode === "PER_PART" && partAudioUrls.some((u) => u.trim())
            ? partAudioUrls
            : undefined,
        title,
        audioMode,
        rawTranscript,
        rawAnswerKey,
        autoTranscribe: autoTranscribe && !rawTranscript.trim(),
      });
      setVerification(res);
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Không thể tách cấu trúc đề Listening. Vui lòng kiểm tra lại file hoặc nội dung.";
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
              className="lg:hidden p-2 rounded-xl text-slate-600 dark:text-slate-300"
              aria-label="Mở menu"
            >
              <Menu className="w-5 h-5" />
            </button>
            <Link
              href="/listening"
              className="inline-flex items-center gap-1.5 text-sm font-bold text-ink-600 dark:text-slate-300 hover:text-brand-600"
            >
              <ArrowLeft className="w-4 h-4" />
              Quay lại Kho Listening
            </Link>
          </div>
          {isAuthenticated ? (
            <UserMenu />
          ) : (
            <Link
              href="/login"
              className="px-4 py-2 rounded-xl text-xs sm:text-sm font-bold border border-slate-200 bg-white text-ink-800"
            >
              Đăng nhập
            </Link>
          )}
        </div>
      </div>

      <div className="max-w-4xl mx-auto px-4 sm:px-6 pt-8 space-y-6">
        <div>
          <h1 className="text-2xl sm:text-3xl font-extrabold text-ink-900 dark:text-slate-100">
            Upload đề Listening &amp; Tự động tách cấu trúc
          </h1>
          <p className="text-sm text-ink-600 dark:text-slate-400 mt-1.5">
            Hỗ trợ 1 file audio gộp (Full Test) hoặc tối đa 4 file theo từng Part, kèm đề PDF/DOCX/TXT hoặc dán văn bản. Thiếu transcript sẽ tự động gọi Whisper audio-service tách timestamp.
          </p>
        </div>

        {!isAuthLoading && !isAuthenticated ? (
          <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-8 text-center space-y-4">
            <p className="text-base font-bold">Đăng nhập để tải lên đề Listening riêng của bạn</p>
            <Link
              href="/login"
              className="inline-flex items-center gap-2 px-6 py-3 rounded-2xl bg-brand-600 text-white font-bold text-sm"
            >
              Đăng nhập ngay
            </Link>
          </div>
        ) : verification ? (
          <ListeningStructureConfirmCard
            verification={verification}
            onUpdated={setVerification}
            onResetUpload={() => {
              setVerification(null);
              setQuestionFile(null);
              setCombinedAudioFile(null);
            }}
          />
        ) : (
          <form
            onSubmit={handleSubmit}
            className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-sm p-6 sm:p-8 space-y-6"
          >
            <div>
              <label className="block text-xs font-bold mb-1.5">Tên đề Listening (tùy chọn)</label>
              <input
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder="Ví dụ: Cambridge IELTS 19 Listening Test 1..."
                className="w-full px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm"
              />
            </div>

            {/* Step 1: Audio Mode */}
            <div className="space-y-3">
              <p className="text-sm font-bold flex items-center gap-2">
                <Headphones className="w-4 h-4 text-brand-600" />
                1. Cấu trúc file Audio
              </p>
              <div className="inline-flex p-1 rounded-2xl bg-ink-100 dark:bg-slate-800">
                <button
                  type="button"
                  onClick={() => setAudioMode("SINGLE_COMBINED")}
                  className={`px-4 py-2 rounded-xl text-xs font-bold transition-all ${
                    audioMode === "SINGLE_COMBINED"
                      ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                      : "text-ink-600 dark:text-slate-400"
                  }`}
                >
                  1 file audio gộp (Full Test)
                </button>
                <button
                  type="button"
                  onClick={() => setAudioMode("PER_PART")}
                  className={`px-4 py-2 rounded-xl text-xs font-bold transition-all ${
                    audioMode === "PER_PART"
                      ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                      : "text-ink-600 dark:text-slate-400"
                  }`}
                >
                  Tách riêng từng Part (Part 1–4)
                </button>
              </div>

              {audioMode === "SINGLE_COMBINED" ? (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <label className="cursor-pointer border-2 border-dashed border-slate-300 dark:border-slate-700 hover:border-brand-500 rounded-2xl p-4 text-center text-xs font-semibold">
                    <UploadCloud className="w-6 h-6 mx-auto text-brand-600 mb-1" />
                    {combinedAudioFile ? combinedAudioFile.name : "Chọn file MP3 / WAV / M4A"}
                    <input
                      type="file"
                      accept=".mp3,.wav,.m4a,.ogg,.webm"
                      className="hidden"
                      onChange={(e) => setCombinedAudioFile(e.target.files?.[0] ?? null)}
                    />
                  </label>
                  <input
                    value={audioUrl}
                    onChange={(e) => setAudioUrl(e.target.value)}
                    placeholder="Hoặc dán URL audio trực tiếp (https://...)"
                    className="px-4 py-3 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
                  />
                </div>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  {[0, 1, 2, 3].map((idx) => (
                    <div
                      key={idx}
                      className="p-3 rounded-2xl border border-slate-200 dark:border-slate-700 space-y-2"
                    >
                      <p className="text-xs font-extrabold">Part {idx + 1}</p>
                      <label className="block cursor-pointer border border-dashed rounded-xl px-3 py-2 text-xs text-center hover:border-brand-500">
                        {partAudioFiles[idx]?.name ?? `Chọn audio Part ${idx + 1}`}
                        <input
                          type="file"
                          accept=".mp3,.wav,.m4a,.ogg,.webm"
                          className="hidden"
                          onChange={(e) => {
                            const next = [...partAudioFiles];
                            next[idx] = e.target.files?.[0] ?? null;
                            setPartAudioFiles(next);
                          }}
                        />
                      </label>
                      <input
                        value={partAudioUrls[idx]}
                        onChange={(e) => {
                          const next = [...partAudioUrls];
                          next[idx] = e.target.value;
                          setPartAudioUrls(next);
                        }}
                        placeholder={`Hoặc URL Part ${idx + 1}`}
                        className="w-full px-3 py-1.5 rounded-lg border text-xs bg-white dark:bg-slate-950"
                      />
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Step 2: Question Sheet */}
            <div className="space-y-3">
              <p className="text-sm font-bold">2. Đề câu hỏi Listening</p>
              <div className="inline-flex p-1 rounded-2xl bg-ink-100 dark:bg-slate-800">
                <button
                  type="button"
                  onClick={() => setInputMode("FILE")}
                  className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold ${
                    inputMode === "FILE"
                      ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                      : "text-ink-600 dark:text-slate-400"
                  }`}
                >
                  <FileUp className="w-4 h-4" /> Upload PDF / DOCX / TXT
                </button>
                <button
                  type="button"
                  onClick={() => setInputMode("PASTE")}
                  className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold ${
                    inputMode === "PASTE"
                      ? "bg-white dark:bg-slate-900 text-brand-700 dark:text-emerald-300 shadow-sm"
                      : "text-ink-600 dark:text-slate-400"
                  }`}
                >
                  <ClipboardType className="w-4 h-4" /> Dán văn bản đề
                </button>
              </div>

              {inputMode === "FILE" ? (
                <div
                  onClick={() => questionFileRef.current?.click()}
                  className="cursor-pointer border-2 border-dashed border-brand-300 rounded-2xl p-6 text-center bg-brand-50/40 dark:bg-emerald-950/20"
                >
                  <input
                    ref={questionFileRef}
                    type="file"
                    accept=".pdf,.docx,.txt"
                    className="hidden"
                    onChange={(e) => setQuestionFile(e.target.files?.[0] ?? null)}
                  />
                  <UploadCloud className="w-8 h-8 mx-auto text-brand-600 mb-2" />
                  <p className="text-sm font-bold text-brand-700 dark:text-emerald-300">
                    {questionFile ? questionFile.name : "Chọn file câu hỏi PDF, DOCX hoặc TXT"}
                  </p>
                </div>
              ) : (
                <textarea
                  value={rawQuestionText}
                  onChange={(e) => setRawQuestionText(e.target.value)}
                  rows={8}
                  placeholder="Dán toàn bộ nội dung câu hỏi Part 1–4 tại đây..."
                  className="w-full px-4 py-3 rounded-2xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs sm:text-sm"
                />
              )}
            </div>

            {/* Step 3: Optional Transcript & Answer Key */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="space-y-2">
                <label className="text-xs font-bold block">Transcript (tùy chọn)</label>
                <textarea
                  value={rawTranscript}
                  onChange={(e) => setRawTranscript(e.target.value)}
                  rows={4}
                  placeholder="Dán transcript nếu có..."
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
                />
                {!rawTranscript.trim() && (
                  <label className="inline-flex items-center gap-2 text-xs font-semibold text-slate-600 dark:text-slate-300">
                    <input
                      type="checkbox"
                      checked={autoTranscribe}
                      onChange={(e) => setAutoTranscribe(e.target.checked)}
                      className="accent-emerald-600"
                    />
                    Tự động tách Transcript có timestamp (Audio Service)
                  </label>
                )}
              </div>
              <div className="space-y-2">
                <label className="text-xs font-bold block">Answer Key (tùy chọn)</label>
                <textarea
                  value={rawAnswerKey}
                  onChange={(e) => setRawAnswerKey(e.target.value)}
                  rows={4}
                  placeholder={"1. Bennett\n2. 14 July\n3. £45..."}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs"
                />
              </div>
            </div>

            {error && (
              <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-semibold">
                {error}
              </div>
            )}

            <button
              type="submit"
              disabled={uploading}
              className="w-full inline-flex items-center justify-center gap-2 px-6 py-3.5 rounded-2xl bg-brand-600 hover:bg-brand-700 text-white text-sm font-extrabold disabled:opacity-60"
            >
              {uploading ? (
                <>
                  <Loader2 className="w-4 h-4 animate-spin" />
                  Đang phân tích cấu trúc đề Listening...
                </>
              ) : (
                <>
                  <Sparkles className="w-4 h-4" />
                  Phân tích &amp; Tạo đề Listening
                </>
              )}
            </button>
          </form>
        )}
      </div>
    </div>
  );
}
