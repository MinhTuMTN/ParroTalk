"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ArrowRight, Search, Sparkles } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { useTopicsWithProgress, useVocabularyStats } from "@/features/vocabulary/hooks/useTopicsWithProgress";
import {
  DashboardHeader,
  ContinueLearningHero,
  TodayReviewCard,
  ProgressOverview,
  CustomListsSection,
  MyTopicsList,
  RecommendedTopics,
  NextStepActions,
} from "@/features/vocabulary/components/dashboard";
import { FooterNote } from "@/features/vocabulary/components/shared";

export default function VocabularyDashboard() {
  const router = useRouter();
  const [quickWord, setQuickWord] = useState("");
  const { user } = useAuth();
  const { topics, loading } = useTopicsWithProgress();
  const stats = useVocabularyStats();

  // Vietnamese names put the given name last.
  const firstName = user?.fullName?.trim().split(/\s+/).pop();

  const started = topics.filter((t) => t.status !== "not-started");
  const currentTopic = topics.find((t) => t.isCurrent) ?? started[0];
  const myTopics = started.slice(0, 3);
  const recommended = topics.filter((t) => t.status === "not-started").slice(0, 3);

  const handleQuickLookup = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = quickWord.trim();
    if (!trimmed) {
      router.push("/vocabulary/lookup");
      return;
    }
    router.push(`/vocabulary/lookup?q=${encodeURIComponent(trimmed)}`);
  };

  return (
    <div className="relative min-h-full bg-ink-50 text-ink-800">
      {/* soft page-level glow */}
      <div className="pointer-events-none absolute inset-x-0 top-0 h-72 bg-gradient-to-b from-brand-50 to-transparent" />

      <div className="relative mx-auto max-w-[1100px] space-y-8 px-4 py-8 sm:px-8 sm:py-10">
        <DashboardHeader name={firstName} streak={stats.streak} />

        {/* Quick Dictionary Lookup Bar */}
        <section className="rounded-2xl border border-brand-200/80 bg-white p-4 shadow-card sm:p-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className="flex h-7 w-7 items-center justify-center rounded-lg bg-brand-100 text-brand-700">
                <Sparkles className="h-4 w-4" />
              </span>
              <h2 className="text-sm font-bold text-ink-900 sm:text-base">
                Tra từ điển nhanh (Oxford / MW + AI lọc nghĩa)
              </h2>
            </div>
            <Link
              href="/vocabulary/lookup"
              className="group inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
            >
              Mở trang tra từ đầy đủ
              <ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" />
            </Link>
          </div>

          <form
            onSubmit={handleQuickLookup}
            className="mt-3 flex flex-col gap-2 sm:flex-row"
          >
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute top-3 left-3.5 h-4 w-4 text-ink-400" />
              <input
                type="text"
                value={quickWord}
                onChange={(e) => setQuickWord(e.target.value)}
                placeholder="Nhập từ vựng cần tra (VD: resilient, mitigate, break down)..."
                className="w-full rounded-xl border border-ink-200 bg-ink-50/50 py-2.5 pr-4 pl-10 text-sm text-ink-900 focus:border-brand-500 focus:bg-white focus:outline-hidden"
              />
            </div>
            <button
              type="submit"
              className="inline-flex items-center justify-center gap-2 rounded-xl bg-brand-600 px-5 py-2.5 text-xs font-bold text-white shadow-sm transition hover:bg-brand-700 sm:text-sm"
            >
              <Search className="h-4 w-4" /> Tra ngay
            </button>
          </form>
        </section>

        <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
          <ContinueLearningHero topic={currentTopic} loading={loading} />
          <TodayReviewCard count={stats.reviewCount} minutes={stats.reviewMinutes} />
        </div>

        <ProgressOverview
          totalLearned={stats.totalLearned}
          learning={stats.learning}
          mastered={stats.mastered}
          weeklyGain={stats.weeklyGain}
          wordGoal={stats.wordGoal}
        />

        <CustomListsSection />

        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          <MyTopicsList topics={myTopics} loading={loading} />
          <RecommendedTopics topics={recommended} loading={loading} />
        </div>

        <NextStepActions />
        <FooterNote />
      </div>
    </div>
  );
}
