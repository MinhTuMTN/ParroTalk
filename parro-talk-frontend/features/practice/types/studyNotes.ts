export type LessonStudyNoteStatus =
  | "PENDING"
  | "GENERATING"
  | "READY"
  | "FAILED"
  | "STALE";

export type StudyNoteVocabCategory =
  | "WORD"
  | "PHRASAL_VERB"
  | "COLLOCATION"
  | "IDIOM";

export interface StudyNoteOverview {
  summaryVi: string;
  topicLabel?: string | null;
  registerTone?: string | null;
  communicativePurposeVi?: string | null;
}

export interface StudyNoteVocabItem {
  id: string;
  term: string;
  lookupWord?: string | null;
  category: StudyNoteVocabCategory;
  partOfSpeech?: string | null;
  cefrLevel?: string | null;
  ipa?: string | null;
  audioUrl?: string | null;
  vocabularyId?: string | null;
  meaningVi: string;
  usageNoteVi?: string | null;
  segmentId?: string | null;
  segmentIndex?: number | null;
  startTime?: number | null;
  endTime?: number | null;
  quote?: string | null;
}

export interface StudyNoteExample {
  en: string;
  vi: string;
}

export interface StudyNoteStructureItem {
  id: string;
  pattern: string;
  explanationVi: string;
  segmentId?: string | null;
  segmentIndex?: number | null;
  startTime?: number | null;
  endTime?: number | null;
  quote?: string | null;
  examples?: StudyNoteExample[];
}

export interface LessonStudyNotesResponse {
  lessonId: string;
  targetLanguage: string;
  status: LessonStudyNoteStatus;
  stale: boolean;
  overview?: StudyNoteOverview | null;
  vocabularies: StudyNoteVocabItem[];
  structures: StudyNoteStructureItem[];
  provider?: string | null;
  model?: string | null;
  errorMessage?: string | null;
  generatedAt?: string | null;
  updatedAt?: string | null;
}

export interface LatestLessonResultResponse {
  lessonId: string;
  lessonTitle?: string | null;
  mode: "EASY" | "MEDIUM" | "HARD" | "FULL";
  score: number;
  passed: boolean;
  submittedAt?: string | null;
  struggledSegmentIds?: string[];
}
