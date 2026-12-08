export type VocabularyDataSource =
  | "IMPORT_JSON"
  | "OXFORD_CRAWLER"
  | "MERRIAM_WEBSTER_API"
  | "OXFORD_MW_HYBRID"
  | "AI_GENERATED"
  | "ADMIN_MANUAL";

export type QuestionGenerationSource =
  | "PIPELINE_BATCH"
  | "USER_LIST_FINALIZE_AI"
  | "USER_LIST_MORE_AI"
  | "ADMIN_MANUAL"
  | "DETERMINISTIC_CURATED";

export type CustomListPracticeMode =
  | "SMART_MIX"
  | "FLASHCARD"
  | "MULTIPLE_CHOICE"
  | "FILL_BLANK"
  | "TYPE_WORD"
  | "LISTEN_TYPE";

export type Sm2Rating = "AGAIN" | "HARD" | "GOOD" | "EASY";

export type McqQuestionCategory =
  | "CONTEXTUAL_CLOZE"
  | "CONFUSING_NUANCE"
  | "SYNONYM_IN_CONTEXT"
  | "ANTONYM_IN_CONTEXT"
  | "COLLOCATION_PREPOSITION"
  | "WORD_FORM"
  | "IDIOM_PHRASAL_VERB"
  | "GRAMMAR_PATTERN"
  | "DEFINITION_MATCH"
  | "USAGE_ERROR_DETECTION";

export type VocabularyListVisibility = "PRIVATE" | "SHARED_LINK" | "PUBLIC";

export type VocabularyListStatus =
  | "DRAFT"
  | "CRAWLING"
  | "READY_TO_FINALIZE"
  | "GENERATING_QUESTIONS"
  | "ACTIVE"
  | "PARTIAL_ERROR"
  | "ERROR";

export type VocabularyCrawlStatus =
  | "COMPLETED"
  | "PENDING_CRAWL"
  | "ENRICHING_AI"
  | "FAILED";

export interface SenseCollocationItemDto {
  phrase?: string;
  collocation?: string;
  collocationWord?: string;
  text?: string;
  meaningVn?: string;
  collocationVn?: string;
}

export interface SenseExampleItemDto {
  en?: string;
  vn?: string;
}

export interface SenseRelatedWordItemDto {
  word?: string;
  text?: string;
  synonymWord?: string;
  antonymWord?: string;
  meaningVn?: string;
}

export interface PronunciationItemDto {
  accent: string;
  ipa?: string;
  audioUrl?: string;
}

export interface SenseItemDto {
  id: string;
  partOfSpeech?: string;
  cefrLevel?: string;
  recommended?: boolean;
  definitionEn: string;
  definitionVn?: string;
  usageContextVn?: string;
  exampleEn?: string;
  exampleVn?: string;
  examplesEn?: string[];
  examplesVn?: string[];
  examples?: SenseExampleItemDto[];
  synonyms?: string[];
  antonyms?: string[];
  synonymItems?: SenseRelatedWordItemDto[];
  antonymItems?: SenseRelatedWordItemDto[];
  relatedWords?: SenseRelatedWordItemDto[];
  collocations?: string[];
  collocationItems?: SenseCollocationItemDto[];
  topic?: string;
  dataSource?: VocabularyDataSource;
  selected?: boolean;
  questionCount?: number;
}

export interface IdiomItemDto {
  id: string;
  phrase: string;
  recommended?: boolean;
  definitionEn?: string;
  definitionVn?: string;
  usageContextVn?: string;
  meaningEn?: string;
  meaningVn?: string;
  exampleEn?: string;
  exampleVn?: string;
  dataSource?: VocabularyDataSource;
  selected?: boolean;
  questionCount?: number;
}

export interface PhrasalVerbItemDto {
  id: string;
  phrase: string;
  recommended?: boolean;
  definitionEn?: string;
  definitionVn?: string;
  usageContextVn?: string;
  meaningEn?: string;
  meaningVn?: string;
  exampleEn?: string;
  exampleVn?: string;
  dataSource?: VocabularyDataSource;
  selected?: boolean;
  questionCount?: number;
}

export interface VocabularyListItemResponse {
  id: string;
  vocabularyId?: string;
  rawInputWord?: string;
  rawWord?: string;
  normalizedWord?: string;
  word?: string;
  commonMeaningVn?: string;
  pronunciations?: PronunciationItemDto[];
  phoneticUk?: string;
  phoneticUs?: string;
  audioUkUrl?: string;
  audioUsUrl?: string;
  dataSource?: VocabularyDataSource;
  sourceOption?: string;
  crawlStatus: VocabularyCrawlStatus;
  crawlErrorMessage?: string;
  userNote?: string;
  selectedSenseIds: string[];
  selectedIdiomIds: string[];
  selectedPhrasalVerbIds: string[];
  availableSenses: SenseItemDto[];
  availableIdioms: IdiomItemDto[];
  availablePhrasalVerbs: PhrasalVerbItemDto[];
  masteryLevel?: string;
  correctCount?: number;
  wrongCount?: number;
  easeFactor?: number;
  intervalDays?: number;
  repetitions?: number;
  lapses?: number;
  nextReviewAt?: string | null;
  isDue?: boolean;
}

export interface ShareEntryDto {
  id: string;
  userId?: string;
  sharedWithEmail: string;
  sharedWithName?: string;
  permission: string;
  createdAt?: string;
}

export interface FinalizeListResponse {
  listId: string;
  status: VocabularyListStatus;
  message: string;
  remainingTargets?: number;
}

export interface ShareListResponse {
  listId: string;
  visibility: VocabularyListVisibility;
  shareToken: string;
}

export interface VocabularyListSummaryResponse {
  id: string;
  title: string;
  description?: string;
  targetCefr?: string;
  visibility: VocabularyListVisibility;
  status: VocabularyListStatus;
  shareToken?: string;
  ownerName?: string;
  ownerEmail?: string;
  isOwner?: boolean;
  owner: boolean;
  wordCount: number;
  selectedSenseCount?: number;
  updatedAt?: string;
  dueCount?: number;
  newCount?: number;
  masteredCount?: number;
  masteryPercent?: number;
  coveredTargetCount?: number;
  totalTargetCount?: number;
}

export interface VocabularyListDetailResponse {
  id: string;
  title: string;
  description?: string;
  targetCefr?: string;
  visibility: VocabularyListVisibility;
  status: VocabularyListStatus;
  shareToken?: string;
  ownerName?: string;
  ownerEmail?: string;
  isOwner?: boolean;
  owner: boolean;
  items: VocabularyListItemResponse[];
  shares: ShareEntryDto[];
  updatedAt?: string;
  dueCount?: number;
  newCount?: number;
  learningCount?: number;
  reviewingCount?: number;
  masteredCount?: number;
  masteryPercent?: number;
}

export interface CustomListMcqResponse {
  id: string;
  senseId?: string;
  idiomId?: string;
  phrasalVerbId?: string;
  targetWord: string;
  partOfSpeech?: string;
  cefrLevel?: string;
  questionCategory: McqQuestionCategory;
  generationSource: QuestionGenerationSource;
  questionText: string;
  options: string[];
  correctAnswer: string;
  completedSentence?: string;
  explanationEn?: string;
  explanationVn?: string;
}

export interface CustomListGenerationStatusResponse {
  listId: string;
  listStatus: VocabularyListStatus;
  totalSelectedTargets: number;
  coveredTargets: number;
  remainingTargets: number;
  totalAiQuestions: number;
  coveragePercent: number;
  minQuestionsPerSense: number;
  minQuestionsPerPhrase: number;
  maxQuestionsPerSense: number;
  maxQuestionsPerPhrase: number;
  targetsPerCall: number;
  maxCallsPerTrigger: number;
  maxTargetsPerTrigger: number;
  dailyCallsUsed: number;
  dailyCallsLimit: number;
  dailyCallsRemaining: number;
  cooldownRemainingSeconds: number;
  running: boolean;
  jobState: "IDLE" | "RUNNING" | "COMPLETED" | "PARTIAL" | "FAILED";
  plannedCalls: number;
  completedCalls: number;
  plannedTargets: number;
  processedTargets: number;
  lastRunGeneratedCount: number;
  lastProviderModel?: string | null;
  message?: string | null;
  lastError?: string | null;
  startedAt?: string | null;
  finishedAt?: string | null;
}

export interface FlashcardBackDto {
  targetWord: string;
  definitionEn?: string;
  definitionVn?: string;
  exampleEn?: string;
  exampleVn?: string;
  extraExamples?: SenseExampleItemDto[];
  usageContextVn?: string;
  collocations?: SenseCollocationItemDto[];
  synonyms?: SenseRelatedWordItemDto[];
  antonyms?: SenseRelatedWordItemDto[];
  relatedWords?: SenseRelatedWordItemDto[];
  userNote?: string;
  projectedIntervals?: Record<string, string>;
}

export interface CustomListPracticeCardResponse {
  cardId: string;
  listItemId: string;
  vocabularyId?: string;
  senseId?: string;
  idiomId?: string;
  phrasalVerbId?: string;
  mcqQuestionId?: string;
  cardType: Exclude<CustomListPracticeMode, "SMART_MIX">;
  source: "AI_BANK" | "DETERMINISTIC";
  deterministicSubtype?:
    | "DEF_TO_WORD"
    | "WORD_TO_DEF"
    | "EXAMPLE_CLOZE"
    | "TYPE_WORD"
    | "LISTEN_TYPE"
    | "FLASHCARD"
    | null;
  questionCategory?: McqQuestionCategory | string | null;
  generationSource?: QuestionGenerationSource | string | null;
  difficulty?: string;
  partOfSpeech?: string;
  phoneticUk?: string;
  phoneticUs?: string;
  audioUkUrl?: string;
  audioUsUrl?: string;
  promptText: string;
  promptMeaningVn?: string;
  promptMeaningEn?: string;
  options: string[];
  maskedWordHint?: string;
  exampleHintEn?: string;
  usageContextVn?: string;
  userNote?: string;
  masteryLevel?: string;
  flashcardBack?: FlashcardBackDto | null;
}

export interface CustomListPracticeSessionResponse {
  listId: string;
  listTitle: string;
  mode: CustomListPracticeMode;
  dueOnly: boolean;
  totalItems: number;
  dueCount: number;
  newCount: number;
  learningCount: number;
  reviewingCount: number;
  masteredCount: number;
  masteryPercent: number;
  aiQuestionCount: number;
  availableCategories: string[];
  cards: CustomListPracticeCardResponse[];
}

export interface SubmitCustomListAnswerPayload {
  listItemId?: string;
  questionId?: string;
  senseId?: string;
  idiomId?: string;
  phrasalVerbId?: string;
  cardType?: string;
  source?: string;
  deterministicSubtype?: string | null;
  userAnswer?: string;
  selfRating?: Sm2Rating;
  usedHint?: boolean;
  retryAttempt?: boolean;
  isCorrect?: boolean;
}

export interface SubmitCustomListAnswerResponse {
  isCorrect: boolean;
  listItemId?: string;
  targetWord: string;
  correctAnswer: string;
  completedSentence?: string;
  explanationEn?: string;
  explanationVn?: string;
  usageContextVn?: string;
  userNote?: string;
  phoneticUk?: string;
  phoneticUs?: string;
  audioUkUrl?: string;
  audioUsUrl?: string;
  masteryLevel: string;
  easeFactor: number;
  intervalDays: number;
  repetitions: number;
  lapses: number;
  correctCount: number;
  wrongCount: number;
  nextReviewAt?: string | null;
  nextReviewLabel: string;
  srsUpdated: boolean;
}

export interface CompleteCustomListSessionResponse {
  streakUpdated: boolean;
  totalAnswered: number;
  correctCount: number;
  accuracyPercent: number;
}

export interface UserNotificationDto {
  id: string;
  type:
    | "VOCAB_CRAWL_COMPLETED"
    | "VOCAB_CRAWL_FAILED"
    | "CRAWL_COMPLETED"
    | "CRAWL_NOT_FOUND"
    | "LIST_QUESTIONS_READY"
    | "LIST_SHARED_WITH_YOU";
  title: string;
  message: string;
  referenceId?: string;
  payloadJson?: string;
  isRead: boolean;
  createdAt: string;
}
