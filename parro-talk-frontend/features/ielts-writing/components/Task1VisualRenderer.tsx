"use client";

import React, { useState } from "react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { ArrowRight, Compass, Expand, RefreshCw, X } from "lucide-react";
import type { IeltsChartConfig, MapZoneSpec, PieSliceSpec } from "../types";

export interface Task1VisualRendererProps {
  imageUrl?: string | null;
  chartConfig?: IeltsChartConfig | null;
  title?: string;
}

const ZONE_FILL: Record<MapZoneSpec["kind"], { bg: string; border: string; text: string }> = {
  nature: { bg: "#dcfce7", border: "#4fb382", text: "#14532d" },
  residential: { bg: "#fef3c7", border: "#e3a21a", text: "#78350f" },
  commercial: { bg: "#ffe4e6", border: "#f0703f", text: "#881337" },
  civic: { bg: "#ede9fe", border: "#8b63d1", text: "#4c1d95" },
  water: { bg: "#dbeafe", border: "#3b8fc4", text: "#1e3a8a" },
};

function PiePanel({
  title,
  slices,
  unit = "%",
}: {
  title: string;
  slices: PieSliceSpec[];
  unit?: string;
}) {
  return (
    <div className="rounded-xl border border-ink-200/80 dark:border-slate-700/80 bg-white dark:bg-slate-900/70 p-3">
      <div className="text-xs font-extrabold text-center text-ink-800 dark:text-slate-100 mb-2">
        {title}
      </div>
      <div className="h-52 w-full">
        <ResponsiveContainer width="100%" height="100%">
          <PieChart>
            <Pie
              data={slices}
              dataKey="value"
              nameKey="name"
              cx="50%"
              cy="50%"
              innerRadius={32}
              outerRadius={70}
              paddingAngle={2}
              isAnimationActive={false}
            >
              {slices.map((entry, idx) => (
                <Cell key={`${entry.name}-${idx}`} fill={entry.color || "#1f7f54"} />
              ))}
            </Pie>
            <Tooltip formatter={(val) => `${val ?? ""}${unit}`} />
          </PieChart>
        </ResponsiveContainer>
      </div>
      <div className="grid grid-cols-2 gap-1.5 mt-2">
        {slices.map((s) => (
          <div key={s.name} className="flex items-center justify-between gap-1.5 text-[11px] px-1.5 py-0.5 rounded bg-ink-50 dark:bg-slate-800/70">
            <span className="flex items-center gap-1.5 min-w-0">
              <span
                className="h-2.5 w-2.5 rounded-full shrink-0"
                style={{ backgroundColor: s.color }}
              />
              <span className="truncate text-ink-700 dark:text-slate-200">{s.name}</span>
            </span>
            <span className="font-bold text-ink-900 dark:text-white tabular-nums shrink-0">
              {s.value}
              {unit}
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}

export function Task1VisualRenderer({
  imageUrl,
  chartConfig,
  title,
}: Task1VisualRendererProps) {
  const [zoomOpen, setZoomOpen] = useState(false);

  if (imageUrl?.trim()) {
    return (
      <>
        <div className="rounded-xl border border-ink-200/80 dark:border-slate-700/80 bg-white dark:bg-slate-900 p-3 space-y-2">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] font-bold uppercase tracking-wider text-ink-500 dark:text-slate-400">
              {title || "Task 1 Visual"}
            </span>
            <button
              type="button"
              onClick={() => setZoomOpen(true)}
              className="inline-flex items-center gap-1 rounded-lg border border-ink-200 dark:border-slate-700 px-2 py-1 text-[11px] font-bold text-ink-600 dark:text-slate-300 hover:bg-ink-50 dark:hover:bg-slate-800 cursor-pointer"
            >
              <Expand className="h-3 w-3" />
              <span>Phóng to</span>
            </button>
          </div>
          {/* Standard <img> intentionally used so arbitrary Cloudinary chart URLs render without Next.js domain allowlist errors */}
          <img
            src={imageUrl}
            alt={title || "IELTS Task 1 Chart"}
            onClick={() => setZoomOpen(true)}
            className="w-full max-h-[380px] object-contain rounded-lg bg-white cursor-zoom-in"
          />
        </div>

        {zoomOpen && (
          <div
            className="fixed inset-0 z-[100] bg-slate-950/80 backdrop-blur-sm flex items-center justify-center p-4"
            onClick={() => setZoomOpen(false)}
          >
            <div
              className="relative max-w-5xl w-full bg-white dark:bg-slate-900 rounded-2xl p-4 shadow-2xl"
              onClick={(e) => e.stopPropagation()}
            >
              <button
                type="button"
                onClick={() => setZoomOpen(false)}
                aria-label="Close zoomed visual"
                className="absolute right-3 top-3 p-2 rounded-xl bg-ink-100 dark:bg-slate-800 text-ink-700 dark:text-slate-200 hover:bg-ink-200 cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
              <img
                src={imageUrl}
                alt={title || "IELTS Task 1 Chart Zoomed"}
                className="w-full max-h-[82vh] object-contain rounded-xl bg-white"
              />
            </div>
          </div>
        )}
      </>
    );
  }

  if (!chartConfig) {
    return null;
  }

  return (
    <div className="rounded-xl border border-ink-200/80 dark:border-slate-700/80 bg-white dark:bg-slate-900 p-4 space-y-3">
      {(chartConfig.title || chartConfig.subtitle) && (
        <div>
          {chartConfig.title && (
            <h3 className="text-sm font-extrabold text-ink-900 dark:text-slate-100">
              {chartConfig.title}
            </h3>
          )}
          {chartConfig.subtitle && (
            <p className="text-xs text-ink-500 dark:text-slate-400">
              {chartConfig.subtitle}
            </p>
          )}
        </div>
      )}

      {chartConfig.visualType === "LINE_GRAPH" && chartConfig.data && chartConfig.series && (
        <div className="h-72 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={chartConfig.data} margin={{ top: 8, right: 16, left: 0, bottom: 4 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
              <XAxis dataKey={chartConfig.xKey || "year"} tick={{ fontSize: 12 }} />
              <YAxis
                domain={chartConfig.yDomain || ["auto", "auto"]}
                unit={chartConfig.yUnit || ""}
                tick={{ fontSize: 12 }}
                width={48}
              />
              <Tooltip />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              {chartConfig.series.map((s) => (
                <Line
                  key={s.key}
                  type="monotone"
                  dataKey={s.key}
                  name={s.label}
                  stroke={s.color}
                  strokeWidth={2.5}
                  dot={{ r: 4 }}
                  isAnimationActive={false}
                />
              ))}
            </LineChart>
          </ResponsiveContainer>
        </div>
      )}

      {chartConfig.visualType === "BAR_CHART" && chartConfig.data && chartConfig.series && (
        <div className="h-72 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={chartConfig.data} margin={{ top: 8, right: 16, left: 0, bottom: 4 }}>
              <CartesianGrid vertical={false} strokeDasharray="3 3" stroke="#e2e8f0" />
              <XAxis dataKey={chartConfig.xKey || "category"} tick={{ fontSize: 12 }} />
              <YAxis
                domain={chartConfig.yDomain || [0, "auto"]}
                unit={chartConfig.yUnit || ""}
                tick={{ fontSize: 12 }}
                width={48}
              />
              <Tooltip />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              {chartConfig.series.map((s) => (
                <Bar
                  key={s.key}
                  dataKey={s.key}
                  name={s.label}
                  fill={s.color}
                  radius={[4, 4, 0, 0]}
                  isAnimationActive={false}
                />
              ))}
            </BarChart>
          </ResponsiveContainer>
        </div>
      )}

      {chartConfig.visualType === "PIE_CHART" && chartConfig.charts && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {chartConfig.charts.map((pie) => (
            <PiePanel
              key={pie.title}
              title={pie.title}
              slices={pie.slices}
              unit={chartConfig.unit || "%"}
            />
          ))}
        </div>
      )}

      {chartConfig.visualType === "TABLE" && chartConfig.headers && chartConfig.rows && (
        <div className="overflow-x-auto rounded-xl border border-ink-200 dark:border-slate-700">
          <table className="w-full text-left text-xs sm:text-sm border-collapse">
            <thead>
              <tr className="bg-brand-50 dark:bg-emerald-950/60 text-brand-900 dark:text-emerald-200">
                {chartConfig.headers.map((h) => (
                  <th key={h} className="px-3 py-2.5 font-extrabold border-b border-ink-200 dark:border-slate-700">
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {chartConfig.rows.map((row, idx) => (
                <tr
                  key={idx}
                  className={idx % 2 === 0 ? "bg-white dark:bg-slate-900" : "bg-ink-50/70 dark:bg-slate-800/40"}
                >
                  {row.map((cell, cIdx) => (
                    <td
                      key={cIdx}
                      className={`px-3 py-2 border-b border-ink-100 dark:border-slate-800 ${
                        cIdx === 0 ? "font-bold text-ink-900 dark:text-slate-100" : "text-ink-700 dark:text-slate-300 tabular-nums"
                      }`}
                    >
                      {cell}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {chartConfig.visualType === "PROCESS_DIAGRAM" && chartConfig.steps && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-2.5">
            {chartConfig.steps.map((st, idx) => (
              <div
                key={st.step}
                className="relative rounded-xl border border-brand-200 dark:border-emerald-800/70 bg-brand-50/50 dark:bg-emerald-950/30 p-3 flex flex-col gap-1"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="inline-flex h-6 w-6 items-center justify-center rounded-full bg-brand-600 text-white text-xs font-extrabold">
                    {st.step}
                  </span>
                  {idx < chartConfig.steps!.length - 1 ? (
                    <ArrowRight className="h-4 w-4 text-brand-500" aria-hidden="true" />
                  ) : chartConfig.cyclical ? (
                    <span className="inline-flex items-center gap-1 text-[10px] font-bold text-brand-700 dark:text-emerald-300">
                      <RefreshCw className="h-3 w-3" />
                      <span>Repeats</span>
                    </span>
                  ) : null}
                </div>
                <div className="text-xs font-extrabold text-ink-900 dark:text-slate-100 mt-0.5">
                  {st.title}
                </div>
                <p className="text-[11px] text-ink-600 dark:text-slate-300 leading-relaxed">
                  {st.detail}
                </p>
              </div>
            ))}
          </div>
        </div>
      )}

      {chartConfig.visualType === "MAP" && chartConfig.panels && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {chartConfig.panels.map((panel) => (
            <div
              key={panel.label}
              className="rounded-xl border border-ink-200 dark:border-slate-700 bg-ink-50/50 dark:bg-slate-950/60 p-3 space-y-2"
            >
              <div className="flex items-center justify-between text-xs font-extrabold text-ink-800 dark:text-slate-100">
                <span>{panel.label}</span>
                <span className="inline-flex items-center gap-1 text-[10px] font-bold text-ink-500">
                  <Compass className="h-3.5 w-3.5" /> N↑
                </span>
              </div>
              <svg viewBox="0 0 100 100" className="w-full aspect-[4/3] rounded-lg border border-ink-200 dark:border-slate-700 bg-white">
                <line x1="5" y1="43" x2="95" y2="43" stroke="#94a3b8" strokeWidth="2.2" strokeDasharray="3 1" />
                {panel.zones.map((z) => {
                  const palette = ZONE_FILL[z.kind] || ZONE_FILL.civic;
                  return (
                    <g key={z.id}>
                      <rect
                        x={z.x}
                        y={z.y}
                        width={z.w}
                        height={z.h}
                        rx="2"
                        fill={palette.bg}
                        stroke={palette.border}
                        strokeWidth="0.9"
                      />
                      <text
                        x={z.x + z.w / 2}
                        y={z.y + z.h / 2}
                        textAnchor="middle"
                        dominantBaseline="middle"
                        fill={palette.text}
                        fontSize="3.4"
                        fontWeight="700"
                      >
                        {z.label}
                      </text>
                    </g>
                  );
                })}
              </svg>
              {panel.features && panel.features.length > 0 && (
                <div className="flex flex-wrap gap-1">
                  {panel.features.map((f) => (
                    <span
                      key={f}
                      className="rounded-md bg-white dark:bg-slate-800 border border-ink-200 dark:border-slate-700 px-1.5 py-0.5 text-[10px] font-semibold text-ink-600 dark:text-slate-300"
                    >
                      {f}
                    </span>
                  ))}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {chartConfig.visualType === "MIXED_CHARTS" && chartConfig.pie && chartConfig.bar && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-3 items-stretch">
          <PiePanel
            title={chartConfig.pie.title}
            slices={chartConfig.pie.slices}
            unit={chartConfig.pie.unit || "%"}
          />
          <div className="rounded-xl border border-ink-200/80 dark:border-slate-700/80 bg-white dark:bg-slate-900/70 p-3 flex flex-col">
            <div className="text-xs font-extrabold text-center text-ink-800 dark:text-slate-100 mb-2">
              {chartConfig.bar.title}
            </div>
            <div className="h-60 w-full flex-1">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={chartConfig.bar.data} margin={{ top: 8, right: 12, left: 0, bottom: 4 }}>
                  <CartesianGrid vertical={false} strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey={chartConfig.bar.xKey} tick={{ fontSize: 10 }} />
                  <YAxis domain={chartConfig.bar.yDomain || [0, "auto"]} tick={{ fontSize: 11 }} width={40} />
                  <Tooltip />
                  {chartConfig.bar.series.map((s) => (
                    <Bar
                      key={s.key}
                      dataKey={s.key}
                      name={s.label}
                      fill={s.color}
                      radius={[4, 4, 0, 0]}
                      isAnimationActive={false}
                    />
                  ))}
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
