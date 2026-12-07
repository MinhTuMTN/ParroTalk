export type IeltsModule = "ACADEMIC" | "GENERAL_TRAINING";
export type IeltsTaskType = "TASK_1" | "TASK_2";
export type IeltsQuestionType =
  | "LINE_GRAPH"
  | "BAR_CHART"
  | "PIE_CHART"
  | "TABLE"
  | "PROCESS_DIAGRAM"
  | "MAP"
  | "MIXED_CHARTS"
  | "FORMAL_LETTER"
  | "SEMI_FORMAL_LETTER"
  | "INFORMAL_LETTER"
  | "OPINION"
  | "DISCUSSION"
  | "ADVANTAGES_DISADVANTAGES"
  | "PROBLEM_SOLUTION"
  | "TWO_PART_QUESTION";

export type IeltsPromptSource = "CURATED" | "USER_CUSTOM";
export type IeltsTestMode = "SINGLE_TASK" | "FULL_TEST";
export type IeltsPracticeMode = "PRACTICE" | "STRICT_EXAM";
export type IeltsTestStatus = "IN_PROGRESS" | "GRADED";
export type IeltsSubmissionStatus = "DRAFT" | "GRADING" | "GRADED" | "FAILED";
export type IeltsCriterionKey = "TA_TR" | "CC" | "LR" | "GRA";

export interface VisualKeyNumber {
  label: string;
  value: string;
  unit?: string;
  period?: string;
}

export interface IeltsVisualDataSpec {
  chartType?: string;
  title?: string;
  units?: string;
  timePeriod?: string;
  categories?: string[];
  keyNumbers?: VisualKeyNumber[];
  overviewTrends?: string[];
  keyFeatures?: string[];
  notableComparisons?: string[];
}

export interface ChartSeriesSpec {
  key: string;
  label: string;
  color: string;
}

export interface PieSliceSpec {
  name: string;
  value: number;
  color: string;
}

export interface MapZoneSpec {
  id: string;
  label: string;
  x: number;
  y: number;
  w: number;
  h: number;
  kind: "nature" | "residential" | "commercial" | "civic" | "water";
}

export interface IeltsChartConfig {
  visualType:
    | "LINE_GRAPH"
    | "BAR_CHART"
    | "PIE_CHART"
    | "TABLE"
    | "PROCESS_DIAGRAM"
    | "MAP"
    | "MIXED_CHARTS";
  title?: string;
  subtitle?: string;
  xKey?: string;
  yUnit?: string;
  yDomain?: [number, number];
  series?: ChartSeriesSpec[];
  data?: Record<string, string | number>[];
  unit?: string;
  charts?: { title: string; slices: PieSliceSpec[] }[];
  headers?: string[];
  rows?: string[][];
  cyclical?: boolean;
  steps?: { step: number; title: string; detail: string }[];
  panels?: { label: string; zones: MapZoneSpec[]; features?: string[] }[];
  pie?: { title: string; unit?: string; slices: PieSliceSpec[] };
  bar?: {
    title: string;
    xKey: string;
    yUnit?: string;
    yDomain?: [number, number];
    series: ChartSeriesSpec[];
    data: Record<string, string | number>[];
  };
}

export interface IeltsPrompt {
  id: string;
  slug?: string | null;
  module: IeltsModule;
  taskType: IeltsTaskType;
  questionType: IeltsQuestionType;
  title: string;
  topic: string;
  promptText: string;
  bulletPoints?: string[];
  expectedTone?: string | null;
  imageUrl?: string | null;
  chartConfig?: IeltsChartConfig | null;
  visualDataSpec?: IeltsVisualDataSpec | null;
  minWords: number;
  recommendedMinutes: number;
  source: IeltsPromptSource;
  published: boolean;
  difficultyBand?: string | null;
  hasCoachingCache?: boolean;
  createdAt?: string;
}

export interface IeltsPromptCreatePayload {
  slug?: string;
  module: IeltsModule;
  taskType: IeltsTaskType;
  questionType: IeltsQuestionType;
  title: string;
  topic?: string;
  promptText: string;
  bulletPoints?: string[];
  expectedTone?: string;
  imageUrl?: string;
  chartConfigJson?: string;
  visualDataSpec?: IeltsVisualDataSpec | null;
  difficultyBand?: string;
  isPublished?: boolean;
}

export interface IeltsChartUploadResponse {
  imageUrl: string;
  visualDataSpec?: IeltsVisualDataSpec | null;
  visionExtracted: boolean;
  visionNotice?: string;
}

export interface IeltsPromptCoaching {
  feedbackLanguage?: string;
  outlineSteps: { paragraph: string; purpose: string; keyPoints: string[] }[];
  keyVocabulary: { term: string; cefr: string; meaning: string; example: string }[];
  usefulStructures: string[];
  band8ModelEssay: string;
  modelEssayHighlights: string[];
}

export interface IeltsNlpDossier {
  languageToolAvailable: boolean;
  rawWordCount: number;
  netWordCount: number;
  promptCopiedWords: number;
  promptCopiedRatio: number;
  paragraphCount: number;
  sentenceCount: number;
  wordsPerParagraph?: number[];
  avgSentenceLength: number;
  sentenceLengthStdDev: number;
  bulletPointLineRatio: number;
  meetsMinWordCount: boolean;
  grammarIssueCount: number;
  spellingIssueCount: number;
  punctuationIssueCount: number;
  wordChoiceIssueCount: number;
  styleIssueCount: number;
  totalBlockingIssues: number;
  errorsPer100Words: number;
  spellingErrorsPer100Words: number;
  sentencesWithErrors: number;
  estimatedErrorFreeSentenceRatio: number;
  spellingVariantProfile: string;
  simpleSentenceCount: number;
  compoundSentenceCount: number;
  complexSentenceCount: number;
  complexSentenceRatio: number;
  subordinateClauseCount: number;
  relativeClauseCount: number;
  passiveVoiceCount: number;
  modalVerbCount: number;
  uniqueLemmaCount: number;
  typeTokenRatio: number;
  mtldScore: number;
  cefrCounts: Record<string, number>;
  advancedVocabPct: number;
  awlWordCount: number;
  awlCoveragePct: number;
  awlWordsUsed: string[];
  overusedContentWords: { lemma: string; count: number }[];
  informalContractionCount: number;
  informalSlangHits: string[];
  cohesiveDeviceCounts: Record<string, number>;
  frontLoadedLinkerCount: number;
  frontLoadedLinkerRatio: number;
  mechanicalCohesionFlag: boolean;
  adjacentSentenceLexicalOverlap: number;
  singleSentenceParagraphCount: number;
  matchedDataFigures: string[];
  unmatchedDataFigures: string[];
  hasOverviewSignalPhrase: boolean;
  hasPersonalOpinionViolation: boolean;
  hasGreeting: boolean;
  hasSignOff: boolean;
  salutationSignOffConsistent?: boolean | null;
  registerMismatchSignals: string[];
  promptKeywordCoverageRatio: number;
  hasIntroductionAndConclusion: boolean;
}

export interface CriterionAssessment {
  criterion: IeltsCriterionKey;
  nameEn: string;
  nameVn: string;
  rawBand: number;
  band: number;
  evidenceQuotes: string[];
  checklist: Record<string, boolean>;
  negativeCapsTriggered: string[];
  strengths: string[];
  weaknesses: string[];
  nextBandAdvice: string;
}

export interface AppliedBandCap {
  criterion: IeltsCriterionKey;
  beforeBand: number;
  afterBand: number;
  capCode: string;
  reasonEn: string;
  reasonVn: string;
}

export interface InlineIssue {
  id: string;
  source: "LANGUAGETOOL" | "AI" | string;
  type:
    | "GRAMMAR"
    | "SPELLING"
    | "WORD_CHOICE"
    | "PUNCTUATION"
    | "COHESION"
    | "TASK_DATA"
    | "TONE"
    | string;
  criterion: IeltsCriterionKey;
  severity: "MAJOR" | "MINOR" | string;
  offset: number;
  length: number;
  original: string;
  suggestion?: string | null;
  explanation: string;
}

export interface UpgradedSentence {
  original: string;
  upgraded: string;
  targetBand: string;
  criterionFocus: IeltsCriterionKey;
  explanation: string;
}

export interface IeltsGradingResult {
  overallBand: number;
  rawMeanBand?: number | null;
  taTrBand: number;
  ccBand: number;
  lrBand: number;
  graBand: number;
  rawTaTrBand: number;
  rawCcBand: number;
  rawLrBand: number;
  rawGraBand: number;
  criteria: CriterionAssessment[];
  appliedBandCaps: AppliedBandCap[];
  inlineIssues: InlineIssue[];
  upgradedSentences: UpgradedSentence[];
  overallSummary: string;
  feedbackLanguage: string;
  nlpDossier?: IeltsNlpDossier | null;
}

export interface RevisionNode {
  id: string;
  revisionNumber: number;
  status: IeltsSubmissionStatus;
  overallBand?: number | null;
  taTrBand?: number | null;
  ccBand?: number | null;
  lrBand?: number | null;
  graBand?: number | null;
  gradedAt?: string | null;
  createdAt?: string | null;
}

export interface BandDelta {
  overallDelta?: number | null;
  taTrDelta?: number | null;
  ccDelta?: number | null;
  lrDelta?: number | null;
  graDelta?: number | null;
}

export interface IeltsSubmissionDetail {
  id: string;
  testId?: string | null;
  prompt: IeltsPrompt;
  parentSubmissionId?: string | null;
  revisionNumber: number;
  practiceMode: IeltsPracticeMode;
  feedbackLanguage: string;
  essayText: string;
  status: IeltsSubmissionStatus;
  wordCount: number;
  netWordCount: number;
  timeSpentSeconds: number;
  taTrBand?: number | null;
  ccBand?: number | null;
  lrBand?: number | null;
  graBand?: number | null;
  overallBand?: number | null;
  nlpDossier?: IeltsNlpDossier | null;
  gradingResult?: IeltsGradingResult | null;
  modelUsed?: string | null;
  billedToQuota: boolean;
  gradedAt?: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
  revisions: RevisionNode[];
  bandDeltaVsParent?: BandDelta | null;
}

export interface IeltsSubmissionSummary {
  id: string;
  testId?: string | null;
  promptId: string;
  promptTitle: string;
  module: IeltsModule;
  taskType: IeltsTaskType;
  questionType: IeltsQuestionType;
  practiceMode: IeltsPracticeMode;
  status: IeltsSubmissionStatus;
  revisionNumber: number;
  parentSubmissionId?: string | null;
  wordCount: number;
  netWordCount: number;
  taTrBand?: number | null;
  ccBand?: number | null;
  lrBand?: number | null;
  graBand?: number | null;
  overallBand?: number | null;
  modelUsed?: string | null;
  gradedAt?: string | null;
  createdAt?: string | null;
}

export interface IeltsTestResponse {
  id: string;
  module: IeltsModule;
  testMode: IeltsTestMode;
  practiceMode: IeltsPracticeMode;
  status: IeltsTestStatus;
  timeLimitSeconds?: number | null;
  elapsedSeconds: number;
  task1Band?: number | null;
  task2Band?: number | null;
  overallWritingBand?: number | null;
  completedAt?: string | null;
  createdAt?: string | null;
  submissions: IeltsSubmissionDetail[];
}

export interface IeltsQuotaStatus {
  usedToday: number;
  dailyLimit: number;
  remainingToday: number;
  unlimited: boolean;
  timezone: string;
  resetsAt: string;
}

export interface IeltsAnalytics {
  totalGradedSubmissions: number;
  averageOverallBand?: number | null;
  bestOverallBand?: number | null;
  averageTaTrBand?: number | null;
  averageCcBand?: number | null;
  averageLrBand?: number | null;
  averageGraBand?: number | null;
  weakestCriterion?: IeltsCriterionKey | null;
  quota?: IeltsQuotaStatus | null;
  trend: {
    submissionId: string;
    promptTitle: string;
    taskType: IeltsTaskType;
    overallBand: number;
    taTrBand: number;
    ccBand: number;
    lrBand: number;
    graBand: number;
    gradedAt: string;
  }[];
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
