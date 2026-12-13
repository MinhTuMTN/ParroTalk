import type {
  ReadingAnswerSource,
  ReadingAnswerSpecDto,
  ReadingPassageDto,
  ReadingPracticeMode,
  ReadingQuestionGroupDto,
  ReadingSessionStatus,
  ReadingSourceType,
  ReadingTestStatus,
  ReadingTestType,
  ReadingTestVisibility,
  ReadingTimerMode,
} from "@/features/reading/types/reading";

export const CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"] as const;
export type CefrLevel = (typeof CEFR_LEVELS)[number];

export interface AdminReadingStatsDto {
  totalTests: number;
  publicTests: number;
  privateTests: number;
  pendingReviewTests: number;
  missingAnswerKeyTests: number;
  totalSessions: number;
  inProgressSessions: number;
  submittedSessions: number;
}

export interface AdminReadingTestSummaryDto {
  id: string;
  title: string;
  testType: ReadingTestType;
  visibility: ReadingTestVisibility;
  status: ReadingTestStatus;
  sourceType: ReadingSourceType;
  sourceFileName?: string | null;
  passageCount: number;
  totalQuestions: number;
  recommendedTimeMinutes: number;
  answerSource: ReadingAnswerSource;
  questionTypeTags: string[];
  category?: string | null;
  cefrLevel?: string | null;
  ownerId?: string | null;
  ownerName?: string | null;
  ownerEmail?: string | null;
  sessionCount: number;
  inProgressSessionCount: number;
  submittedSessionCount: number;
  createdAt: string;
  updatedAt?: string | null;
}

export type AdminReadingSortBy =
  | "createdAt"
  | "updatedAt"
  | "title"
  | "totalQuestions"
  | "sessionCount";

export interface AdminReadingTestListParams {
  search?: string;
  visibility?: ReadingTestVisibility | "";
  status?: ReadingTestStatus | "";
  testType?: ReadingTestType | "";
  category?: string;
  cefrLevel?: string;
  answerSource?: ReadingAnswerSource | "";
  page?: number;
  size?: number;
  sortBy?: AdminReadingSortBy;
  sortDir?: "asc" | "desc";
}

export interface AdminReadingUploadFilePayload {
  file: File;
  title?: string;
  testType?: ReadingTestType;
  category?: string;
  cefrLevel?: string;
  visibility?: ReadingTestVisibility;
  rawAnswerKey?: string;
}

export interface AdminReadingPasteUploadPayload {
  rawText: string;
  title?: string;
  testType?: ReadingTestType;
  category?: string;
  cefrLevel?: string;
  visibility?: ReadingTestVisibility;
  rawAnswerKey?: string;
}

export interface AdminReadingTestUpdatePayload {
  title: string;
  testType: ReadingTestType;
  category?: string | null;
  cefrLevel?: string | null;
  visibility: ReadingTestVisibility;
  status: ReadingTestStatus;
  recommendedTimeMinutes: number;
  passages: ReadingPassageDto[];
  questionGroups: ReadingQuestionGroupDto[];
  answerKey: ReadingAnswerSpecDto[];
}

export type AdminReadingBulkActionType =
  | "SET_PUBLIC"
  | "SET_PRIVATE"
  | "SET_READY"
  | "UPDATE_METADATA"
  | "DELETE";

export interface AdminReadingBulkActionRequest {
  testIds: string[];
  action: AdminReadingBulkActionType;
  category?: string;
  cefrLevel?: string;
}

export interface AdminReadingBulkActionResponse {
  affectedCount: number;
}

export interface AdminReadingSessionDto {
  sessionId: string;
  testId: string;
  userId?: string | null;
  userName?: string | null;
  userEmail?: string | null;
  mode: ReadingPracticeMode;
  timerMode: ReadingTimerMode;
  selectedPassages: number[];
  elapsedSeconds: number;
  timeLimitSeconds?: number | null;
  status: ReadingSessionStatus;
  answeredCount: number;
  correctCount?: number | null;
  totalQuestions?: number | null;
  accuracyPercent?: number | null;
  estimatedBand?: number | null;
  createdAt: string;
  updatedAt?: string | null;
  submittedAt?: string | null;
}

export type AdminReadingDetailTab =
  | "metadata"
  | "passages"
  | "questions"
  | "answers"
  | "sessions";
