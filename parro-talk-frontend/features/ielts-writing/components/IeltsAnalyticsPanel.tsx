"use client";

import React from "react";
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Award, Flame, Gauge, TrendingUp } from "lucide-react";
import type { IeltsAnalytics } from "../types";
import { formatBand, getBandBadgeTone, getCriterionDisplayName } from "../utils/ieltsFormatting";

export function IeltsAnalyticsPanel({
  analytics,
  isEn,
}: {
  analytics: IeltsAnalytics | null;
  isEn: boolean;
}) {
  if (!analytics) {
    return (
      <div className="rounded-2xl border border-ink-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-8 text-center text-sm text-ink-500">
        {isEn ? "Loading analytics..." : "Đang tải thống kê tiến bộ..."}
      </div>
    );
  }

  const quota = analytics.quota;
  const chartData = analytics.trend.map((pt, idx) => ({
    label: `#${idx + 1}`,
    overall: pt.overallBand,
    taTr: pt.taTrBand,
    cc: pt.ccBand,
    lr: pt.lrBand,
    gra: pt.graBand,
    title: pt.promptTitle,
  }));

  return (
    <div className="space-y-5">
      {/* Top KPI Grid */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5">
        <div className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1">
          <div className="flex items-center justify-between text-xs font-bold text-ink-500 dark:text-slate-400">
            <span>{isEn ? "Graded Essays" : "Bài đã chấm"}</span>
            <TrendingUp className="h-4 w-4 text-brand-600" />
          </div>
          <div className="text-2xl font-black text-ink-900 dark:text-white tabular-nums">
            {analytics.totalGradedSubmissions}
          </div>
        </div>

        <div className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1">
          <div className="flex items-center justify-between text-xs font-bold text-ink-500 dark:text-slate-400">
            <span>{isEn ? "Average Band" : "Band trung bình"}</span>
            <Gauge className="h-4 w-4 text-ocean-500" />
          </div>
          <div className={`text-2xl font-black tabular-nums ${getBandBadgeTone(analytics.averageOverallBand).text}`}>
            {formatBand(analytics.averageOverallBand)}
          </div>
        </div>

        <div className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1">
          <div className="flex items-center justify-between text-xs font-bold text-ink-500 dark:text-slate-400">
            <span>{isEn ? "Best Band" : "Band cao nhất"}</span>
            <Award className="h-4 w-4 text-amber-500" />
          </div>
          <div className={`text-2xl font-black tabular-nums ${getBandBadgeTone(analytics.bestOverallBand).text}`}>
            {formatBand(analytics.bestOverallBand)}
          </div>
        </div>

        <div className="rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1">
          <div className="flex items-center justify-between text-xs font-bold text-ink-500 dark:text-slate-400">
            <span>{isEn ? "Daily Grading Quota" : "Lượt chấm hôm nay"}</span>
            <Flame className="h-4 w-4 text-coral-500" />
          </div>
          <div className="text-2xl font-black text-ink-900 dark:text-white tabular-nums">
            {quota
              ? quota.unlimited
                ? `${quota.usedToday} / ∞`
                : `${quota.usedToday} / ${quota.dailyLimit}`
              : "—"}
          </div>
        </div>
      </div>

      {/* Weakest Criterion Insight + Averages */}
      {analytics.totalGradedSubmissions > 0 && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4 rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-3">
            <h3 className="text-sm font-extrabold text-ink-900 dark:text-slate-100">
              {isEn ? "Average by Criterion" : "Điểm trung bình 4 tiêu chí"}
            </h3>
            <div className="space-y-2.5">
              {(
                [
                  ["TA_TR", analytics.averageTaTrBand],
                  ["CC", analytics.averageCcBand],
                  ["LR", analytics.averageLrBand],
                  ["GRA", analytics.averageGraBand],
                ] as const
              ).map(([key, val]) => {
                const pct = val ? Math.min(100, (val / 9) * 100) : 0;
                const isWeakest = analytics.weakestCriterion === key;
                return (
                  <div key={key} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <span className="font-bold text-ink-700 dark:text-slate-300 flex items-center gap-1.5">
                        <span>{getCriterionDisplayName(key, undefined, isEn)}</span>
                        {isWeakest && (
                          <span className="rounded bg-rose-100 dark:bg-rose-950/70 px-1.5 py-0.5 text-[10px] font-extrabold text-rose-700 dark:text-rose-300">
                            {isEn ? "Focus" : "Cần ưu tiên"}
                          </span>
                        )}
                      </span>
                      <span className="font-extrabold tabular-nums">{formatBand(val)}</span>
                    </div>
                    <div className="h-2 rounded-full bg-ink-100 dark:bg-slate-800 overflow-hidden">
                      <div
                        className={`h-full rounded-full ${isWeakest ? "bg-rose-500" : "bg-brand-500"}`}
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          <div className="lg:col-span-8 rounded-2xl border border-ink-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-2">
            <h3 className="text-sm font-extrabold text-ink-900 dark:text-slate-100">
              {isEn ? "Band Score Progression" : "Biểu đồ tiến bộ qua các bài nộp"}
            </h3>
            <div className="h-64 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={chartData} margin={{ top: 8, right: 16, left: 0, bottom: 4 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="label" tick={{ fontSize: 12 }} />
                  <YAxis domain={[0, 9]} ticks={[0, 3, 5, 6, 7, 8, 9]} tick={{ fontSize: 12 }} width={32} />
                  <Tooltip />
                  <Legend wrapperStyle={{ fontSize: 12 }} />
                  <Line type="monotone" dataKey="overall" name="Overall" stroke="#1f7f54" strokeWidth={3} isAnimationActive={false} />
                  <Line type="monotone" dataKey="taTr" name="TA/TR" stroke="#3b8fc4" strokeWidth={1.8} isAnimationActive={false} />
                  <Line type="monotone" dataKey="cc" name="CC" stroke="#e3a21a" strokeWidth={1.8} isAnimationActive={false} />
                  <Line type="monotone" dataKey="lr" name="LR" stroke="#8b63d1" strokeWidth={1.8} isAnimationActive={false} />
                  <Line type="monotone" dataKey="gra" name="GRA" stroke="#f0703f" strokeWidth={1.8} isAnimationActive={false} />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
