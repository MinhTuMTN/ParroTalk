"use client";

import { Suspense } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { ArrowLeft, BookOpen, Sparkles } from "lucide-react";
import { VocabularyLookupWorkspace } from "@/features/vocabulary/components/lookup";

function VocabularyLookupContent() {
  const searchParams = useSearchParams();
  const initialQuery = searchParams.get("q") ?? "";
  const initialListId = searchParams.get("listId") ?? undefined;

  return (
    <div className="min-h-full bg-ink-50 text-ink-800">
      <div className="mx-auto max-w-[1000px] space-y-6 px-4 py-8 sm:px-8 sm:py-10">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <Link
              href="/vocabulary"
              className="inline-flex items-center gap-1.5 text-xs font-semibold text-ink-500 hover:text-brand-600"
            >
              <ArrowLeft className="h-3.5 w-3.5" /> Quay lại Vocabulary Dashboard
            </Link>
            <div className="mt-2 flex items-center gap-2.5">
              <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-brand-100 text-brand-700">
                <BookOpen className="h-5 w-5" />
              </div>
              <h1 className="text-2xl font-extrabold tracking-tight text-ink-900 sm:text-3xl">
                Tra từ điển AI &amp; Lưu từ vựng
              </h1>
            </div>
            <p className="mt-1 text-xs text-ink-500 sm:text-sm">
              Tra cứu tức thì từ kho ParroTalk, Oxford &amp; Merriam-Webster kèm phân tích hoàn cảnh sử dụng và collocations.
            </p>
          </div>

          <Link
            href="/vocabulary/lists"
            className="inline-flex items-center gap-1.5 rounded-xl border border-ink-200 bg-white px-3.5 py-2 text-xs font-semibold text-ink-700 shadow-2xs hover:bg-ink-50"
          >
            <Sparkles className="h-3.5 w-3.5 text-brand-600" /> Danh sách của tôi
          </Link>
        </div>

        <VocabularyLookupWorkspace
          initialQuery={initialQuery}
          initialListId={initialListId}
        />
      </div>
    </div>
  );
}

export default function VocabularyLookupPage() {
  return (
    <Suspense
      fallback={
        <div className="min-h-full bg-ink-50 p-8 text-center text-sm text-ink-500">
          Đang tải công cụ tra từ điển...
        </div>
      }
    >
      <VocabularyLookupContent />
    </Suspense>
  );
}
