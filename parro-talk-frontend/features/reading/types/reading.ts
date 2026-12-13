export type ReadingTestType = "ACADEMIC" | "GENERAL_TRAINING";
export type ReadingTestVisibility = "PUBLIC" | "PRIVATE";
export type ReadingTestStatus = "PENDING_REVIEW" | "READY";
export type ReadingSourceType =
  | "SYSTEM_SEED"
  | "PDF_UPLOAD"
  | "DOCX_UPLOAD"
  | "TXT_UPLOAD"
  | "TEXT_PASTE"
  | "ADMIN_CREATED";
export type ReadingAnswerSource =
  | "CURATED"
  | "EXTRACTED"
  | "USER_PROVIDED"
  | "AI_GENERATED"
  | "MISSING";

export type ReadingQuestionType =
  | "TRUE_FALSE_NOT_GIVEN"
  | "YES_NO_NOT_GIVEN"
  | "MULTIPLE_CHOICE_SINGLE"
  | "MULTIPLE_CHOICE_MULTIPLE"
  | "NOTE_COMPLETION"
  | "SUMMARY_COMPLETION"
  | "SENTENCE_COMPLETION"
  | "TABLE_COMPLETION"
  | "SUMMARY_COMPLETION_WORD_BANK"
  | "MATCHING_HEADINGS"
  | "MATCHING_INFORMATION"
  | "MATCHING_FEATURES"
  | "MATCHING_SENTENCE_ENDINGS"
  | "SHORT_ANSWER"
  | "DIAGRAM_LABEL_COMPLETION";

export type ReadingPracticeMode = "EXAM" | "DICTIONARY";
export type ReadingTimerMode = "COUNTDOWN" | "COUNTUP" | "UNTIMED";
export type ReadingSessionStatus = "IN_PROGRESS" | "SUBMITTED" | "ABANDONED";

export type ReadingFontSize = "standard" | "large" | "xlarge";
export type ReadingContrastTheme =
  | "black-on-white"
  | "white-on-black"
  | "yellow-on-black";
export type HighlightColor = "yellow" | "green" | "pink" | "blue";

export interface ReadingParagraphDto {
  id: string;
  label?: string | null;
  text: string;
}

export interface ReadingDiagramAssetDto {
  id: string;
  caption?: string | null;
  imageDataUrl: string;
}

export interface ReadingPassageDto {
  passageNumber: number;
  title: string;
  subtitle?: string | null;
  paragraphs: ReadingParagraphDto[];
  diagrams: ReadingDiagramAssetDto[];
}

export interface ReadingOptionDto {
  key: string;
  text: string;
}

export interface ReadingTableDto {
  headers: string[];
  rows: string[][];
}

export interface ReadingQuestionItemDto {
  questionNumber: number;
  prompt: string;
  options: ReadingOptionDto[];
  maxSelections?: number | null;
  linkedQuestionNumbers: number[];
  placeholderLabel?: string | null;
  wordLimit?: number | null;
  numberAllowed?: boolean | null;
}

export interface ReadingQuestionGroupDto {
  groupId: string;
  passageNumber: number;
  questionType: ReadingQuestionType;
  startQuestion: number;
  endQuestion: number;
  instruction: string;
  wordLimitInstruction?: string | null;
  sharedOptions: ReadingOptionDto[];
  contentTemplate?: string | null;
  tableData?: ReadingTableDto | null;
  diagramAssetId?: string | null;
  questions: ReadingQuestionItemDto[];
}

export interface ReadingAnswerSpecDto {
  questionNumber: number;
  correctAnswer: string;
  acceptableAnswers: string[];
  evidenceQuote?: string | null;
  evidenceParagraphId?: string | null;
  explanationVn?: string | null;
  aiGenerated: boolean;
}

export interface ReadingStructurePassageSummary {
  passageNumber: number;
  title: string;
  paragraphCount: number;
  wordCount: number;
  hasDiagrams: boolean;
}

export interface ReadingStructureGroupSummary {
  groupId: string;
  passageNumber: number;
  questionType: ReadingQuestionType;
  startQuestion: number;
  endQuestion: number;
  questionCount: number;
  instructionPreview: string;
}

export interface ReadingStructureVerificationDto {
  testId: string;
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
  answeredCount: number;
  questionTypeTags: string[];
  passageSummaries: ReadingStructurePassageSummary[];
  questionGroupSummaries: ReadingStructureGroupSummary[];
}

export interface ReadingTestSummaryDto {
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
  createdAt: string;
}

export interface ReadingCategoryCountDto {
  category: string;
  testCount: number;
}

export interface ReadingTestDetailDto {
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
  owner: boolean;
  passages: ReadingPassageDto[];
  questionGroups: ReadingQuestionGroupDto[];
  answerKey?: ReadingAnswerSpecDto[] | null;
  category?: string | null;
  cefrLevel?: string | null;
  createdAt: string;
}

export interface ReadingAnnotationDto {
  id: string;
  targetType: "PASSAGE" | "QUESTION";
  targetId: string;
  startOffset: number;
  endOffset: number;
  quote: string;
  color: HighlightColor;
  noteText?: string | null;
}

export interface ReadingUiPreferencesDto {
  fontSize: ReadingFontSize;
  contrastTheme: ReadingContrastTheme;
  splitRatio: number;
}

export interface ReadingQuestionResultDto {
  questionNumber: number;
  questionType: ReadingQuestionType;
  userAnswer: string;
  correctAnswer?: string | null;
  acceptableAnswers: string[];
  correct: boolean;
  skipped: boolean;
  evidenceQuote?: string | null;
  evidenceParagraphId?: string | null;
  explanationVn?: string | null;
  aiGenerated: boolean;
}

export interface ReadingTypeBreakdownDto {
  questionType: ReadingQuestionType;
  correctCount: number;
  totalCount: number;
  accuracyPercent: number;
}

export interface ReadingGradingResultDto {
  correctCount: number;
  totalQuestions: number;
  accuracyPercent: number;
  estimatedBand: number;
  scaledBandNote?: string | null;
  questionResults: ReadingQuestionResultDto[];
  typeBreakdown: ReadingTypeBreakdownDto[];
}

export interface ReadingSessionResponseDto {
  sessionId: string;
  testId: string;
  testTitle: string;
  testType: ReadingTestType;
  answerSource: ReadingAnswerSource;
  mode: ReadingPracticeMode;
  timerMode: ReadingTimerMode;
  selectedPassages: number[];
  timeLimitSeconds?: number | null;
  elapsedSeconds: number;
  status: ReadingSessionStatus;
  passages: ReadingPassageDto[];
  questionGroups: ReadingQuestionGroupDto[];
  userAnswers: Record<string, string>;
  reviewFlags: number[];
  highlights: ReadingAnnotationDto[];
  uiPreferences: ReadingUiPreferencesDto;
  correctCount?: number | null;
  totalQuestions?: number | null;
  accuracyPercent?: number | null;
  estimatedBand?: number | null;
  gradingResult?: ReadingGradingResultDto | null;
  answerKey?: ReadingAnswerSpecDto[] | null;
  createdAt: string;
  updatedAt?: string | null;
  submittedAt?: string | null;
}

export interface ReadingSessionSummaryDto {
  sessionId: string;
  testId: string;
  testTitle: string;
  testType: ReadingTestType;
  mode: ReadingPracticeMode;
  timerMode: ReadingTimerMode;
  selectedPassages: number[];
  elapsedSeconds: number;
  timeLimitSeconds?: number | null;
  status: ReadingSessionStatus;
  answeredCount?: number | null;
  correctCount?: number | null;
  totalQuestions?: number | null;
  accuracyPercent?: number | null;
  estimatedBand?: number | null;
  createdAt: string;
  updatedAt?: string | null;
  submittedAt?: string | null;
}

export interface ReadingStartSessionRequestDto {
  testId: string;
  mode: ReadingPracticeMode;
  timerMode?: ReadingTimerMode;
  customTimeMinutes?: number;
  selectedPassageNumbers?: number[];
  replaceExisting?: boolean;
}

export interface ReadingContextualLookupRequestDto {
  selectionText: string;
  contextSentence?: string;
  passageTitle?: string;
}

export interface ReadingContextualLookupResponseDto {
  selectionText: string;
  contextualMeaningVn: string;
  partOfSpeechOrType?: string | null;
  grammarOrNuanceNoteVn?: string | null;
  paraphraseIeltsEn?: string | null;
}

export interface ReadingSessionSaveRequestPayload {
  userAnswers?: Record<string, string>;
  reviewFlags?: number[];
  highlights?: ReadingAnnotationDto[];
  uiPreferences?: ReadingUiPreferencesDto;
  elapsedSeconds?: number;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
