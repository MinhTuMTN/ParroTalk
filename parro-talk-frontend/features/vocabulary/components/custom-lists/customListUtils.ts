export interface MinimalSenseForSelection {
  id: string;
  cefrLevel?: string;
  partOfSpeech?: string;
  definitionEn: string;
}

const DEFAULT_CEFR_SET = new Set(["A1", "A2", "B1", "B2"]);

export function getDefaultSelectedSenseIds(
  senses: MinimalSenseForSelection[]
): string[] {
  if (!senses || senses.length === 0) return [];
  const common = senses
    .filter(
      (s) => !s.cefrLevel || DEFAULT_CEFR_SET.has(s.cefrLevel.toUpperCase())
    )
    .map((s) => s.id);
  if (common.length > 0) {
    return common;
  }
  return [senses[0].id];
}

export function formatQuestionCategoryLabel(category?: string): string {
  switch (category) {
    case "CONTEXTUAL_CLOZE":
      return "Điền từ theo ngữ cảnh";
    case "SYNONYM_IN_CONTEXT":
      return "Từ đồng nghĩa";
    case "ANTONYM_IN_CONTEXT":
      return "Từ trái nghĩa";
    case "CONFUSING_NUANCE":
      return "Phân biệt sắc thái";
    case "DEFINITION_MATCH":
      return "Định nghĩa";
    case "COLLOCATION_PREPOSITION":
      return "Collocation & Giới từ";
    case "WORD_FORM":
      return "Word Family / Từ loại";
    case "IDIOM_PHRASAL_VERB":
      return "Idiom & Phrasal Verb";
    case "GRAMMAR_PATTERN":
      return "Ngữ pháp & Cấu trúc";
    case "USAGE_ERROR_DETECTION":
      return "Ứng dụng câu chuẩn";
    default:
      return "Multiple Choice";
  }
}

export function formatGenerationSourceBadge(source?: string): string {
  switch (source) {
    case "USER_LIST_FINALIZE_AI":
      return "Chốt List AI";
    case "USER_LIST_MORE_AI":
      return "Tạo thêm AI";
    case "PIPELINE_BATCH":
      return "Kho câu hỏi chung";
    case "ADMIN_MANUAL":
      return "Biên tập viên";
    case "DETERMINISTIC_CURATED":
      return "Từ điển hệ thống (0-AI)";
    default:
      return "AI Question";
  }
}

export function formatDataSourceBadge(source?: string): string {
  switch (source) {
    case "OXFORD_MW_HYBRID":
      return "Oxford + Merriam-Webster";
    case "OXFORD_CRAWLER":
      return "Oxford Dictionary";
    case "MERRIAM_WEBSTER_API":
      return "Merriam-Webster";
    case "IMPORT_JSON":
      return "Kho từ vựng sẵn có";
    case "AI_GENERATED":
      return "AI Enriched";
    default:
      return "Từ điển";
  }
}

export function resolveIsOwner(
  detail?: { isOwner?: boolean; owner?: boolean } | null
): boolean {
  if (!detail) return false;
  if (typeof detail.isOwner === "boolean") {
    return detail.isOwner;
  }
  return Boolean(detail.owner);
}

export function resolveItemDisplayWord(
  item?: {
    word?: string;
    normalizedWord?: string;
    rawWord?: string;
    rawInputWord?: string;
  } | null
): string {
  if (!item) return "";
  return item.word || item.normalizedWord || item.rawWord || item.rawInputWord || "";
}

export interface PronunciationSourceItem {
  pronunciations?: { accent?: string; ipa?: string; audioUrl?: string }[];
  phoneticUk?: string;
  phoneticUs?: string;
  audioUkUrl?: string;
  audioUsUrl?: string;
}

export interface ResolvedPronunciation {
  ipa?: string;
  audioUrl?: string;
}

export function resolvePronunciations(
  source?: PronunciationSourceItem | null
): { uk: ResolvedPronunciation; us: ResolvedPronunciation } {
  const list = source?.pronunciations ?? [];
  const findByAccent = (target: "UK" | "US") =>
    list.find((p) => p.accent?.trim().toUpperCase() === target);

  const ukItem = findByAccent("UK");
  const usItem = findByAccent("US");

  return {
    uk: {
      ipa: ukItem?.ipa || source?.phoneticUk || undefined,
      audioUrl: ukItem?.audioUrl || source?.audioUkUrl || undefined,
    },
    us: {
      ipa: usItem?.ipa || source?.phoneticUs || undefined,
      audioUrl: usItem?.audioUrl || source?.audioUsUrl || undefined,
    },
  };
}

export function resolveAudioUrlWithBackend(
  url: string | undefined,
  backendUrl: string
): string | null {
  if (!url) return null;
  if (url.startsWith("http://") || url.startsWith("https://")) {
    return url;
  }
  const normalizedBase = backendUrl.replace(/\/+$/, "");
  const normalizedPath = url.startsWith("/") ? url : `/${url}`;
  return `${normalizedBase}${normalizedPath}`;
}

export function buildTtsFallbackUrl(
  word: string,
  accent: "UK" | "US",
  backendUrl: string
): string {
  const normalizedBase = backendUrl.replace(/\/+$/, "");
  return `${normalizedBase}/api/writing/tts?text=${encodeURIComponent(word)}&accent=${accent}`;
}

export function playPronunciationWithFallback(
  rawUrl: string | undefined,
  wordText: string,
  accent: "UK" | "US",
  backendUrl: string
): void {
  const cleanWord = wordText.trim();
  const primaryUrl = resolveAudioUrlWithBackend(rawUrl, backendUrl);
  const fallbackUrl = cleanWord
    ? buildTtsFallbackUrl(cleanWord, accent, backendUrl)
    : null;

  const targetUrl = primaryUrl ?? fallbackUrl;
  if (!targetUrl) return;

  let fallbackTriggered = false;
  const triggerFallback = () => {
    if (fallbackTriggered || !fallbackUrl || targetUrl === fallbackUrl) return;
    fallbackTriggered = true;
    new Audio(fallbackUrl).play().catch(() => {});
  };

  const audio = new Audio(targetUrl);
  audio.onerror = triggerFallback;
  audio.play().catch(triggerFallback);
}

export function formatMasteryLabel(level?: string): {
  label: string;
  badgeClass: string;
} {
  switch ((level || "NEW").toUpperCase()) {
    case "MASTERED":
      return {
        label: "Đã thuộc",
        badgeClass: "bg-emerald-50 text-emerald-700 border-emerald-200",
      };
    case "REVIEWING":
      return {
        label: "Đang ôn",
        badgeClass: "bg-ocean-50 text-ocean-700 border-ocean-200",
      };
    case "LEARNING":
      return {
        label: "Đang học",
        badgeClass: "bg-amber-50 text-amber-700 border-amber-200",
      };
    default:
      return {
        label: "Mới",
        badgeClass: "bg-ink-100 text-ink-600 border-ink-200",
      };
  }
}

export function formatRelativeNextReview(
  nextReviewAt?: string | null,
  isDue?: boolean
): string {
  if (isDue) {
    return "Đến hạn ôn ngay";
  }
  if (!nextReviewAt) {
    return "Chưa ôn lần nào";
  }
  const targetMs = new Date(nextReviewAt).getTime();
  if (Number.isNaN(targetMs)) {
    return "Chưa lên lịch";
  }
  const diffMs = targetMs - Date.now();
  if (diffMs <= 0) {
    return "Đến hạn ôn ngay";
  }
  const diffHours = Math.round(diffMs / 3_600_000);
  if (diffHours < 24) {
    return `Ôn lại sau ${Math.max(1, diffHours)} giờ`;
  }
  const diffDays = Math.max(1, Math.round(diffMs / 86_400_000));
  return `Ôn lại sau ${diffDays} ngày`;
}

export function formatPracticeModeLabel(mode?: string): string {
  switch ((mode || "SMART_MIX").toUpperCase()) {
    case "FLASHCARD":
      return "Flashcard";
    case "MULTIPLE_CHOICE":
      return "Trắc nghiệm";
    case "FILL_BLANK":
      return "Điền chỗ trống";
    case "TYPE_WORD":
      return "Gõ từ (Active Recall)";
    case "LISTEN_TYPE":
      return "Nghe & Gõ";
    default:
      return "Smart Mix";
  }
}


