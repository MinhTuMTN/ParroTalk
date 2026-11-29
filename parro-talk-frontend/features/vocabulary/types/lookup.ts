import type {
  VocabularyDataSource,
  VocabularyListItemResponse,
} from "./customList";

export type LookupProgressStep =
  | "LOOKUP_DB"
  | "CRAWLING"
  | "CURATING_AI"
  | "DONE"
  | "CHECKING_DB"
  | "AI_CURATING";

export type LookupProgressStage = LookupProgressStep;

export interface LookupProgressEvent {
  step?: LookupProgressStep;
  stage?: LookupProgressStep;
  message: string;
}

export interface LookupPronunciationItem {
  accent: string;
  ipa?: string;
  audioUrl?: string;
}

export interface LookupBilingualExample {
  en: string;
  vn?: string;
}

export interface LookupCollocationItem {
  phrase?: string;
  collocation?: string;
  collocationWord?: string;
  text?: string;
  meaningVn?: string;
  collocationVn?: string;
  exampleEn?: string;
  exampleVn?: string;
}

export interface LookupRelatedWordItem {
  word?: string;
  text?: string;
  synonymWord?: string;
  antonymWord?: string;
  meaningVn?: string;
  partOfSpeech?: string;
}

export interface LookupSenseItem {
  id: string;
  partOfSpeech?: string;
  cefrLevel?: string;
  recommended?: boolean;
  priorityOrder?: number;
  definitionEn: string;
  definitionVn?: string;
  usageContextVn?: string;
  examples?: LookupBilingualExample[];
  extraExamples?: LookupBilingualExample[];
  exampleEn?: string;
  exampleVn?: string;
  collocations?: LookupCollocationItem[];
  synonyms?: LookupRelatedWordItem[];
  antonyms?: LookupRelatedWordItem[];
  relatedWords?: LookupRelatedWordItem[];
  topic?: string;
  dataSource?: VocabularyDataSource;
  questionCount?: number;
  aiCurated?: boolean;
  selected?: boolean;
}

export interface LookupPhraseItem {
  id: string;
  phrase: string;
  recommended?: boolean;
  definitionEn?: string;
  definitionVn?: string;
  usageContextVn?: string;
  exampleEn?: string;
  exampleVn?: string;
  examples?: LookupBilingualExample[];
  dataSource?: VocabularyDataSource;
  questionCount?: number;
  selected?: boolean;
}

export interface LookupExistingListInfo {
  listId: string;
  listTitle?: string;
  itemId?: string;
  listItemId?: string;
  selectedSenseIds: string[];
  selectedIdiomIds: string[];
  selectedPhrasalVerbIds: string[];
  userNote?: string;
}

export interface VocabularyLookupResponse {
  vocabularyId: string;
  word: string;
  normalizedWord?: string;
  commonMeaningVn?: string;
  pronunciations?: LookupPronunciationItem[];
  phoneticUk?: string;
  phoneticUs?: string;
  audioUkUrl?: string;
  audioUsUrl?: string;
  dataSource?: VocabularyDataSource;
  aiCurated?: boolean;
  curatedByModel?: string;
  notice?: string;
  wordForms?: string[];
  matchedFrom?: string;
  senses: LookupSenseItem[];
  idioms: LookupPhraseItem[];
  phrasalVerbs: LookupPhraseItem[];
  existingInLists?: LookupExistingListInfo[];
  targetListId?: string;
}

export interface LookupNotFoundPayload {
  word: string;
  message: string;
  suggestions: string[];
}

export interface LookupAuthRequiredPayload {
  word: string;
  message: string;
}

export interface LookupRateLimitedPayload {
  message: string;
  retryAfterSeconds?: number;
}

export interface LookupErrorPayload {
  code?: string;
  message: string;
}

export interface SaveLookupVocabularyRequest {
  vocabularyId: string;
  listId?: string;
  newListTitle?: string;
  selectedSenseIds: string[];
  selectedIdiomIds: string[];
  selectedPhrasalVerbIds: string[];
  userNote?: string;
}

export interface SaveLookupVocabularyResponse {
  listId: string;
  listTitle: string;
  listItemId?: string;
  createdNewList?: boolean;
  createdList?: boolean;
  updatedExistingItem?: boolean;
  selectedCount?: number;
  item?: VocabularyListItemResponse;
}
