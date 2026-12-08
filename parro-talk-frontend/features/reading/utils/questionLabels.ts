import type {
  ReadingAnswerSource,
  ReadingContrastTheme,
  ReadingFontSize,
  ReadingQuestionType,
  ReadingTestType,
} from "../types/reading";

export const QUESTION_TYPE_LABELS: Record<ReadingQuestionType, string> = {
  TRUE_FALSE_NOT_GIVEN: "True / False / Not Given",
  YES_NO_NOT_GIVEN: "Yes / No / Not Given",
  MULTIPLE_CHOICE_SINGLE: "Trắc nghiệm 1 đáp án",
  MULTIPLE_CHOICE_MULTIPLE: "Trắc nghiệm nhiều đáp án",
  NOTE_COMPLETION: "Điền khuyết Ghi chú",
  SUMMARY_COMPLETION: "Điền khuyết Tóm tắt",
  SENTENCE_COMPLETION: "Hoàn thành câu",
  TABLE_COMPLETION: "Điền khuyết Bảng",
  SUMMARY_COMPLETION_WORD_BANK: "Tóm tắt (Kho từ cho sẵn)",
  MATCHING_HEADINGS: "Nối Tiêu đề (Headings)",
  MATCHING_INFORMATION: "Nối Thông tin (Đoạn văn)",
  MATCHING_FEATURES: "Nối Đặc điểm / Tác giả",
  MATCHING_SENTENCE_ENDINGS: "Nối Vế câu",
  SHORT_ANSWER: "Trả lời ngắn",
  DIAGRAM_LABEL_COMPLETION: "Ghi nhãn Sơ đồ (Diagram)",
};

export function formatQuestionTypeLabel(type: string): string {
  if (type in QUESTION_TYPE_LABELS) {
    return QUESTION_TYPE_LABELS[type as ReadingQuestionType];
  }
  return type.replaceAll("_", " ");
}

export function formatTestTypeLabel(type: ReadingTestType): string {
  return type === "GENERAL_TRAINING" ? "General Training" : "Academic";
}

export function formatAnswerSourceLabel(source: ReadingAnswerSource): {
  label: string;
  tone: "emerald" | "amber" | "sky" | "rose";
} {
  switch (source) {
    case "CURATED":
      return { label: "Đáp án chuẩn", tone: "emerald" };
    case "EXTRACTED":
      return { label: "Tách từ file", tone: "emerald" };
    case "USER_PROVIDED":
      return { label: "User cung cấp", tone: "sky" };
    case "AI_GENERATED":
      return { label: "AI gợi ý", tone: "amber" };
    case "MISSING":
    default:
      return { label: "Chưa có đáp án", tone: "rose" };
  }
}

export function formatClockSeconds(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds));
  const hrs = Math.floor(safe / 3600);
  const mins = Math.floor((safe % 3600) / 60);
  const secs = safe % 60;
  const pad = (n: number) => String(n).padStart(2, "0");
  if (hrs > 0) {
    return `${hrs}:${pad(mins)}:${pad(secs)}`;
  }
  return `${pad(mins)}:${pad(secs)}`;
}

export function getFontSizeClasses(fontSize: ReadingFontSize): {
  passageText: string;
  questionText: string;
} {
  switch (fontSize) {
    case "xlarge":
      return {
        passageText: "text-[18px] leading-[1.8]",
        questionText: "text-[17px] leading-[1.65]",
      };
    case "large":
      return {
        passageText: "text-[16.5px] leading-[1.75]",
        questionText: "text-[15.5px] leading-[1.6]",
      };
    case "standard":
    default:
      return {
        passageText: "text-[15px] leading-[1.7]",
        questionText: "text-[14px] leading-[1.55]",
      };
  }
}

export function getContrastThemeClasses(theme: ReadingContrastTheme): {
  shell: string;
  surface: string;
  mutedSurface: string;
  border: string;
  text: string;
  mutedText: string;
  input: string;
  selectedOption: string;
} {
  switch (theme) {
    case "white-on-black":
      return {
        shell: "bg-[#111315] text-slate-100",
        surface: "bg-[#181B1F] text-slate-100",
        mutedSurface: "bg-[#22272C] text-slate-200",
        border: "border-slate-700",
        text: "text-slate-100",
        mutedText: "text-slate-400",
        input: "bg-[#111315] text-white border-slate-600 focus:border-emerald-400",
        selectedOption: "border-emerald-400 bg-emerald-950/60 text-white",
      };
    case "yellow-on-black":
      return {
        shell: "bg-black text-[#FFF380]",
        surface: "bg-[#0D0D0D] text-[#FFF380]",
        mutedSurface: "bg-[#1B1A0D] text-[#FFE853]",
        border: "border-yellow-700/70",
        text: "text-[#FFF380]",
        mutedText: "text-yellow-300/80",
        input: "bg-black text-[#FFF380] border-yellow-600 focus:border-yellow-400",
        selectedOption: "border-yellow-400 bg-yellow-900/40 text-[#FFF380]",
      };
    case "black-on-white":
    default:
      return {
        shell: "bg-[#F4F6F8] text-slate-900",
        surface: "bg-white text-slate-900",
        mutedSurface: "bg-slate-50 text-slate-700",
        border: "border-slate-200",
        text: "text-slate-900",
        mutedText: "text-slate-500",
        input: "bg-white text-slate-900 border-slate-300 focus:border-emerald-600",
        selectedOption: "border-brand-600 bg-brand-50/80 text-slate-900",
      };
  }
}
