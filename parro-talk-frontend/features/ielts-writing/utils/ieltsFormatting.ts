import type {
  IeltsCriterionKey,
  IeltsModule,
  IeltsQuestionType,
  IeltsTaskType,
} from "../types";

export function countEssayWords(text: string): number {
  if (!text) return 0;
  const matches = text.match(/[A-Za-z0-9]+(?:['’][A-Za-z0-9]+)?(?:-[A-Za-z0-9]+)*/g);
  return matches ? matches.length : 0;
}

export function countEssayParagraphs(text: string): number {
  if (!text?.trim()) return 0;
  return text
    .split(/\r?\n\s*\r?\n|\r?\n/)
    .map((p) => p.trim())
    .filter(Boolean).length;
}

export function formatBand(band?: number | null): string {
  if (band === null || band === undefined || Number.isNaN(band)) return "—";
  return band.toFixed(1);
}

export function formatBandDelta(delta?: number | null): string {
  if (delta === null || delta === undefined || Number.isNaN(delta)) return "";
  if (delta > 0) return `+${Number.isInteger(delta) ? delta : delta.toFixed(1)}`;
  if (delta < 0) return `${Number.isInteger(delta) ? delta : delta.toFixed(1)}`;
  return "0";
}

export function formatCountdown(seconds: number): string {
  const clamped = Math.max(0, Math.floor(seconds));
  const mins = Math.floor(clamped / 60);
  const secs = clamped % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export function getBandBadgeTone(band?: number | null): {
  badge: string;
  text: string;
  bar: string;
} {
  if (band === null || band === undefined) {
    return {
      badge: "border-ink-200 dark:border-slate-700 bg-ink-100 dark:bg-slate-800 text-ink-600 dark:text-slate-300",
      text: "text-ink-700 dark:text-slate-300",
      bar: "bg-ink-400",
    };
  }
  if (band >= 7.0) {
    return {
      badge: "border-emerald-300 dark:border-emerald-700/60 bg-emerald-100/90 dark:bg-emerald-950/70 text-emerald-800 dark:text-emerald-200",
      text: "text-emerald-700 dark:text-emerald-300",
      bar: "bg-emerald-500",
    };
  }
  if (band >= 5.5) {
    return {
      badge: "border-amber-300 dark:border-amber-700/60 bg-amber-100/90 dark:bg-amber-950/70 text-amber-800 dark:text-amber-200",
      text: "text-amber-700 dark:text-amber-300",
      bar: "bg-amber-500",
    };
  }
  return {
    badge: "border-rose-300 dark:border-rose-700/60 bg-rose-100/90 dark:bg-rose-950/70 text-rose-800 dark:text-rose-200",
    text: "text-rose-700 dark:text-rose-300",
    bar: "bg-rose-500",
  };
}

export function getModuleLabel(module: IeltsModule, isEn: boolean): string {
  if (module === "ACADEMIC") return "Academic";
  return isEn ? "General Training" : "General Training (GT)";
}

export function getTaskTypeLabel(taskType: IeltsTaskType): string {
  return taskType === "TASK_1" ? "Task 1" : "Task 2";
}

export const QUESTION_TYPE_LABELS: Record<
  IeltsQuestionType,
  { en: string; vi: string }
> = {
  LINE_GRAPH: { en: "Line Graph", vi: "Biểu đồ đường (Line Graph)" },
  BAR_CHART: { en: "Bar Chart", vi: "Biểu đồ cột (Bar Chart)" },
  PIE_CHART: { en: "Pie Chart", vi: "Biểu đồ tròn (Pie Chart)" },
  TABLE: { en: "Table", vi: "Bảng số liệu (Table)" },
  PROCESS_DIAGRAM: { en: "Process Diagram", vi: "Quy trình (Process)" },
  MAP: { en: "Map Comparison", vi: "Bản đồ (Map)" },
  MIXED_CHARTS: { en: "Mixed Charts", vi: "Biểu đồ kết hợp (Mixed)" },
  FORMAL_LETTER: { en: "Formal Letter", vi: "Thư trang trọng (Formal)" },
  SEMI_FORMAL_LETTER: { en: "Semi-Formal Letter", vi: "Thư bán trang trọng (Semi-Formal)" },
  INFORMAL_LETTER: { en: "Informal Letter", vi: "Thư thân mật (Informal)" },
  OPINION: { en: "Opinion (Agree/Disagree)", vi: "Nêu quan điểm (Opinion)" },
  DISCUSSION: { en: "Discussion (Both Views)", vi: "Thảo luận 2 chiều (Discussion)" },
  ADVANTAGES_DISADVANTAGES: { en: "Advantages / Disadvantages", vi: "Ưu & Nhược điểm" },
  PROBLEM_SOLUTION: { en: "Problem & Solution", vi: "Nguyên nhân & Giải pháp" },
  TWO_PART_QUESTION: { en: "Two-Part Question", vi: "Câu hỏi 2 vế (Two-Part)" },
};

export function getQuestionTypeLabel(qType: IeltsQuestionType, isEn: boolean): string {
  const entry = QUESTION_TYPE_LABELS[qType];
  if (!entry) return qType;
  return isEn ? entry.en : entry.vi;
}

export function getCriterionDisplayName(
  key: IeltsCriterionKey,
  taskType: IeltsTaskType | undefined,
  isEn: boolean
): string {
  switch (key) {
    case "TA_TR":
      if (taskType === "TASK_1") {
        return isEn ? "Task Achievement" : "Task Achievement (Đáp ứng yêu cầu)";
      }
      return isEn ? "Task Response" : "Task Response (Trả lời đề bài)";
    case "CC":
      return isEn ? "Coherence & Cohesion" : "Coherence & Cohesion (Mạch lạc & Liên kết)";
    case "LR":
      return isEn ? "Lexical Resource" : "Lexical Resource (Từ vựng)";
    case "GRA":
      return isEn ? "Grammatical Range & Accuracy" : "Grammatical Range & Accuracy (Ngữ pháp)";
  }
}

export function getQuestionTypesFor(module: IeltsModule, taskType: IeltsTaskType): IeltsQuestionType[] {
  if (taskType === "TASK_2") {
    return ["OPINION", "DISCUSSION", "ADVANTAGES_DISADVANTAGES", "PROBLEM_SOLUTION", "TWO_PART_QUESTION"];
  }
  if (module === "ACADEMIC") {
    return ["LINE_GRAPH", "BAR_CHART", "PIE_CHART", "TABLE", "PROCESS_DIAGRAM", "MAP", "MIXED_CHARTS"];
  }
  return ["FORMAL_LETTER", "SEMI_FORMAL_LETTER", "INFORMAL_LETTER"];
}
