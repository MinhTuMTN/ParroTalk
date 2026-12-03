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
  | "ADMIN_MANUAL";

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
