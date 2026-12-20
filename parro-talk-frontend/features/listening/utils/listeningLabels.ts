import type {
  ListeningAnswerSource,
  ListeningQuestionType,
  ListeningTranscriptStatus,
} from "../types/listening";

export {
  formatClockSeconds,
  getFontSizeClasses,
  getContrastThemeClasses,
} from "@/features/reading/utils/questionLabels";

export const LISTENING_QUESTION_TYPE_LABELS: Record<ListeningQuestionType, string> = {
  FORM_COMPLETION: "Điền Biểu mẫu (Form)",
  NOTE_COMPLETION: "Điền Ghi chú (Notes)",
  TABLE_COMPLETION: "Điền Bảng (Table)",
  SUMMARY_COMPLETION: "Điền Tóm tắt (Summary)",
  SENTENCE_COMPLETION: "Hoàn thành câu",
  FLOW_CHART_COMPLETION: "Sơ đồ tiến trình (Flow-chart)",
  SHORT_ANSWER: "Trả lời ngắn",
  MULTIPLE_CHOICE_SINGLE: "Trắc nghiệm 1 đáp án",
  MULTIPLE_CHOICE_MULTIPLE: "Trắc nghiệm nhiều đáp án",
  MATCHING: "Ghép nối (Drag & Drop)",
  MAP_PLAN_DIAGRAM_LABELLING: "Gắn nhãn Bản đồ / Sơ đồ",
};

export function formatListeningQuestionTypeLabel(type: string): string {
  if (type in LISTENING_QUESTION_TYPE_LABELS) {
    return LISTENING_QUESTION_TYPE_LABELS[type as ListeningQuestionType];
  }
  return type.replaceAll("_", " ");
}

export function formatListeningAnswerSourceLabel(source: ListeningAnswerSource): {
  label: string;
  tone: "emerald" | "amber" | "sky" | "rose";
} {
  switch (source) {
    case "CURATED":
      return { label: "Đáp án chuẩn", tone: "emerald" };
    case "EXTRACTED":
      return { label: "Tách từ đề", tone: "emerald" };
    case "USER_PROVIDED":
      return { label: "User cung cấp", tone: "sky" };
    case "AI_GENERATED":
      return { label: "AI gợi ý", tone: "amber" };
    case "MISSING":
    default:
      return { label: "Chưa có đáp án", tone: "rose" };
  }
}

export function formatTranscriptStatusLabel(status: ListeningTranscriptStatus): {
  label: string;
  tone: "emerald" | "amber" | "slate" | "rose";
} {
  switch (status) {
    case "READY":
      return { label: "Có Transcript", tone: "emerald" };
    case "PROCESSING":
      return { label: "Đang tách audio...", tone: "amber" };
    case "FAILED":
      return { label: "Lỗi tách audio", tone: "rose" };
    case "NONE":
    default:
      return { label: "Chưa có Transcript", tone: "slate" };
  }
}
