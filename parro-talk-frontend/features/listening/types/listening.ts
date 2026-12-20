export type ListeningTestVisibility = "PUBLIC" | "PRIVATE";
export type ListeningTestStatus = "PENDING_REVIEW" | "READY";
export type ListeningAudioMode = "SINGLE_COMBINED" | "PER_PART";
export type ListeningSourceType =
  | "SYSTEM_SEED"
  | "AUDIO_UPLOAD"
  | "PDF_UPLOAD"
  | "DOCX_UPLOAD"
  | "TXT_UPLOAD"
  | "TEXT_PASTE"
  | "ADMIN_CREATED";
export type ListeningAnswerSource =
  | "CURATED"
  | "EXTRACTED"
  | "USER_PROVIDED"
  | "AI_GENERATED"
  | "MISSING";
export type ListeningTranscriptStatus = "NONE" | "PROCESSING" | "READY" | "FAILED";

export type ListeningQuestionType =
  | "FORM_COMPLETION"
  | "NOTE_COMPLETION"
  | "TABLE_COMPLETION"
  | "SUMMARY_COMPLETION"
  | "SENTENCE_COMPLETION"
  | "FLOW_CHART_COMPLETION"
  | "SHORT_ANSWER"
  | "MULTIPLE_CHOICE_SINGLE"
  | "MULTIPLE_CHOICE_MULTIPLE"
  | "MATCHING"
  | "MAP_PLAN_DIAGRAM_LABELLING";

export type ListeningPracticeMode = "EXAM" | "PRACTICE";
export type ListeningTimerMode = "COUNTDOWN" | "COUNTUP" | "UNTIMED";
export type ListeningSessionStatus = "IN_PROGRESS" | "SUBMITTED" | "ABANDONED";

export type ListeningFontSize = "standard" | "large" | "xlarge";
export type ListeningContrastTheme =
  | "black-on-white"
  | "white-on-black"
  | "yellow-on-black";
export type HighlightColor = "yellow" | "green" | "pink" | "blue";

export interface ListeningTranscriptSegmentDto {
  id: string;
  speaker?: string | null;
  text: string;
  startTime: number;
  endTime: number;
}

export interface ListeningDiagramHotspotDto {
  questionNumber: number;
  xPercent: number;
  yPercent: number;
  widthPercent?: number | null;
  label?: string | null;
}

export interface ListeningDiagramAssetDto {
  id: string;
  caption?: string | null;
  imageDataUrl: string;
  hotspots: ListeningDiagramHotspotDto[];
}

export interface ListeningPartDto {
  partNumber: number;
  title: string;
  subtitle?: string | null;
  audioUrl?: string | null;
  audioStartSec?: number | null;
  audioEndSec?: number | null;
  durationSeconds?: number | null;
  transcriptSegments: ListeningTranscriptSegmentDto[];
  diagrams: ListeningDiagramAssetDto[];
}

export interface ListeningOptionDto {
  key: string;
  text: string;
}

export interface ListeningTableDto {
  headers: string[];
  rows: string[][];
}

export interface ListeningFlowChartStepDto {
  id: string;
  title?: string | null;
  content: string;
}

export interface ListeningQuestionItemDto {
  questionNumber: number;
  prompt: string;
  options: ListeningOptionDto[];
  maxSelections?: number | null;
  linkedQuestionNumbers: number[];
  placeholderLabel?: string | null;
  wordLimit?: number | null;
  numberAllowed?: boolean | null;
}

export interface ListeningQuestionGroupDto {
  groupId: string;
  partNumber: number;
  questionType: ListeningQuestionType;
  startQuestion: number;
  endQuestion: number;
  instruction: string;
  wordLimitInstruction?: string | null;
  allowOptionReuse: boolean;
  sharedOptions: ListeningOptionDto[];
  contentTemplate?: string | null;
  tableData?: ListeningTableDto | null;
  flowChartSteps: ListeningFlowChartStepDto[];
  diagramAssetId?: string | null;
  questions: ListeningQuestionItemDto[];
}

export interface ListeningAnswerSpecDto {
  questionNumber: number;
  correctAnswer: string;
  acceptableAnswers: string[];
  evidenceQuote?: string | null;
  evidenceSegmentId?: string | null;
  evidenceTimestampSec?: number | null;
  explanationVn?: string | null;
  aiGenerated: boolean;
}

export interface ListeningAnnotationDto {
  id: string;
  targetType: "TRANSCRIPT" | "QUESTION";
  targetId: string;
  startOffset: number;
  endOffset: number;
  quote: string;
  color: HighlightColor;
  noteText?: string | null;
}

export interface ListeningFreeNoteDto {
  id: string;
  partNumber?: number | null;
  text: string;
  createdAt: string;
}

export interface ListeningUiPreferencesDto {
  fontSize: ListeningFontSize;
  contrastTheme: ListeningContrastTheme;
  splitRatio: number;
  volume: number;
  playbackRate: number;
}

export interface ListeningQuestionResultDto {
  questionNumber: number;
  questionType: ListeningQuestionType;
  userAnswer: string;
  correctAnswer?: string | null;
  acceptableAnswers: string[];
  correct: boolean;
  skipped: boolean;
  evidenceQuote?: string | null;
  evidenceSegmentId?: string | null;
  evidenceTimestampSec?: number | null;
  explanationVn?: string | null;
  aiGenerated: boolean;
}

export interface ListeningTypeBreakdownDto {
  questionType: ListeningQuestionType;
  correctCount: number;
  totalCount: number;
  accuracyPercent: number;
}

export interface ListeningGradingResultDto {
  correctCount: number;
  totalQuestions: number;
  accuracyPercent: number;
  estimatedBand: number;
  scaledBandNote?: string | null;
  questionResults: ListeningQuestionResultDto[];
  typeBreakdown: ListeningTypeBreakdownDto[];
}

export interface ListeningCategoryCountDto {
  category: string;
  testCount: number;
}

export interface ListeningTestSummaryDto {
  id: string;
  title: string;
  visibility: ListeningTestVisibility;
  status: ListeningTestStatus;
  sourceType: ListeningSourceType;
  sourceFileName?: string | null;
  audioMode: ListeningAudioMode;
  audioDurationSeconds: number;
  partCount: number;
  totalQuestions: number;
  recommendedTimeMinutes: number;
  answerSource: ListeningAnswerSource;
  transcriptStatus: ListeningTranscriptStatus;
  questionTypeTags: string[];
  category?: string | null;
  cefrLevel?: string | null;
  createdAt: string;
}

export interface ListeningTestDetailDto {
  id: string;
  title: string;
  visibility: ListeningTestVisibility;
  status: ListeningTestStatus;
  sourceType: ListeningSourceType;
  sourceFileName?: string | null;
  audioMode: ListeningAudioMode;
  audioUrl?: string | null;
  audioDurationSeconds: number;
  partCount: number;
  totalQuestions: number;
  recommendedTimeMinutes: number;
  answerSource: ListeningAnswerSource;
  transcriptStatus: ListeningTranscriptStatus;
  owner: boolean;
  parts: ListeningPartDto[];
  questionGroups: ListeningQuestionGroupDto[];
  answerKey?: ListeningAnswerSpecDto[] | null;
  category?: string | null;
  cefrLevel?: string | null;
  createdAt: string;
}

export interface ListeningStructurePartSummary {
  partNumber: number;
  title: string;
  hasAudio: boolean;
  audioStartSec?: number | null;
  audioEndSec?: number | null;
  durationSeconds: number;
  transcriptSegmentCount: number;
  hasDiagrams: boolean;
}

export interface ListeningStructureGroupSummary {
  groupId: string;
  partNumber: number;
  questionType: ListeningQuestionType;
  startQuestion: number;
  endQuestion: number;
  questionCount: number;
  instructionPreview: string;
}

export interface ListeningStructureVerificationDto {
  testId: string;
  title: string;
  visibility: ListeningTestVisibility;
  status: ListeningTestStatus;
  sourceType: ListeningSourceType;
  sourceFileName?: string | null;
  audioMode: ListeningAudioMode;
  audioUrl?: string | null;
  audioDurationSeconds: number;
  partCount: number;
  totalQuestions: number;
  recommendedTimeMinutes: number;
  answerSource: ListeningAnswerSource;
  transcriptStatus: ListeningTranscriptStatus;
  answeredCount: number;
  questionTypeTags: string[];
  partSummaries: ListeningStructurePartSummary[];
  questionGroupSummaries: ListeningStructureGroupSummary[];
}

export interface ListeningSessionResponseDto {
  sessionId: string;
  testId: string;
  testTitle: string;
  audioMode: ListeningAudioMode;
  audioUrl?: string | null;
  audioDurationSeconds: number;
  answerSource: ListeningAnswerSource;
  transcriptStatus: ListeningTranscriptStatus;
  mode: ListeningPracticeMode;
  timerMode: ListeningTimerMode;
  selectedParts: number[];
  timeLimitSeconds?: number | null;
  elapsedSeconds: number;
  audioPositionSeconds: number;
  activePartNumber: number;
  audioCompleted: boolean;
  status: ListeningSessionStatus;
  parts: ListeningPartDto[];
  questionGroups: ListeningQuestionGroupDto[];
  userAnswers: Record<string, string>;
  reviewFlags: number[];
  highlights: ListeningAnnotationDto[];
  freeNotes: ListeningFreeNoteDto[];
  uiPreferences: ListeningUiPreferencesDto;
  correctCount?: number | null;
  totalQuestions?: number | null;
  accuracyPercent?: number | null;
  estimatedBand?: number | null;
  gradingResult?: ListeningGradingResultDto | null;
  answerKey?: ListeningAnswerSpecDto[] | null;
  createdAt: string;
  updatedAt?: string | null;
  submittedAt?: string | null;
}

export interface ListeningSessionSummaryDto {
  sessionId: string;
  testId: string;
  testTitle: string;
  mode: ListeningPracticeMode;
  timerMode: ListeningTimerMode;
  selectedParts: number[];
  elapsedSeconds: number;
  timeLimitSeconds?: number | null;
  status: ListeningSessionStatus;
  correctCount?: number | null;
  totalQuestions?: number | null;
  accuracyPercent?: number | null;
  estimatedBand?: number | null;
  createdAt: string;
  updatedAt?: string | null;
  submittedAt?: string | null;
}

export interface ListeningSessionSavePayload {
  userAnswers?: Record<string, string>;
  reviewFlags?: number[];
  highlights?: ListeningAnnotationDto[];
  freeNotes?: ListeningFreeNoteDto[];
  uiPreferences?: ListeningUiPreferencesDto;
  elapsedSeconds?: number;
  audioPositionSeconds?: number;
  activePartNumber?: number;
  audioCompleted?: boolean;
}

export interface ListeningContextualLookupResponseDto {
  selectionText: string;
  contextualMeaningVn: string;
  partOfSpeechOrType?: string | null;
  grammarOrNuanceNoteVn?: string | null;
  paraphraseIeltsEn?: string | null;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
