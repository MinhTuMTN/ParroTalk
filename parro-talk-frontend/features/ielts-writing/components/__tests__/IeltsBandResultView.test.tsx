import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { IeltsBandResultView } from "../IeltsBandResultView";
import { ieltsWritingService } from "../../services/ieltsWritingService";
import type { IeltsSubmissionDetail } from "../../types";

const mockPush = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({
    push: mockPush,
  }),
}));

describe("IeltsBandResultView", () => {
  const submission: IeltsSubmissionDetail = {
    id: "sub-2",
    testId: "test-1",
    parentSubmissionId: "sub-1",
    revisionNumber: 2,
    practiceMode: "PRACTICE",
    feedbackLanguage: "en",
    essayText:
      "Overall, urban transit requires targeted capital investment. Moreover, cities benefit significantly.",
    status: "GRADED",
    wordCount: 185,
    netWordCount: 180,
    timeSpentSeconds: 950,
    taTrBand: 5,
    ccBand: 6,
    lrBand: 7,
    graBand: 7,
    overallBand: 6.5,
    billedToQuota: true,
    prompt: {
      id: "prompt-1",
      module: "ACADEMIC",
      taskType: "TASK_2",
      questionType: "OPINION",
      title: "Urban Transit Funding",
      topic: "Transport",
      promptText: "Governments should invest more in railways than highways.",
      minWords: 250,
      recommendedMinutes: 40,
      source: "CURATED",
      published: true,
    },
    revisions: [
      { id: "sub-1", revisionNumber: 1, status: "GRADED", overallBand: 6.0 },
      { id: "sub-2", revisionNumber: 2, status: "GRADED", overallBand: 6.5 },
    ],
    bandDeltaVsParent: {
      overallDelta: 0.5,
      taTrDelta: 0,
      ccDelta: 0,
      lrDelta: 1,
      graDelta: 1,
    },
    gradingResult: {
      overallBand: 6.5,
      rawMeanBand: 6.75,
      taTrBand: 5,
      ccBand: 6,
      lrBand: 7,
      graBand: 7,
      rawTaTrBand: 7,
      rawCcBand: 7,
      rawLrBand: 7,
      rawGraBand: 7,
      overallSummary: "Good lexical control, but word count and cohesion limits reduce TA/CC.",
      feedbackLanguage: "en",
      criteria: [
        {
          criterion: "TA_TR",
          nameEn: "Task Response",
          nameVn: "Trả lời đề bài",
          rawBand: 7,
          band: 5,
          evidenceQuotes: ["Overall, urban transit requires targeted capital investment."],
          checklist: { addressesAllPromptParts: true },
          negativeCapsTriggered: ["SEVERE_UNDERLENGTH"],
          strengths: ["Clear thesis statement"],
          weaknesses: ["Below 250 words"],
          nextBandAdvice: "Develop two distinct body paragraphs to exceed 250 words.",
        },
        {
          criterion: "CC",
          nameEn: "Coherence & Cohesion",
          nameVn: "Mạch lạc & Liên kết",
          rawBand: 7,
          band: 6,
          evidenceQuotes: ["Moreover, cities benefit significantly."],
          checklist: { mechanicalCohesion: true },
          negativeCapsTriggered: ["MECHANICAL_COHESION"],
          strengths: ["Logical flow"],
          weaknesses: ["Over-reliance on front-loaded linkers"],
          nextBandAdvice: "Replace front-loaded adverbs with inline referencing.",
        },
        {
          criterion: "LR",
          nameEn: "Lexical Resource",
          nameVn: "Từ vựng",
          rawBand: 7,
          band: 7,
          evidenceQuotes: ["targeted capital investment"],
          checklist: { naturalLessCommonLexis: true },
          negativeCapsTriggered: [],
          strengths: ["Precise collocations"],
          weaknesses: [],
          nextBandAdvice: "Expand idiomatic academic phrasing cleanly.",
        },
        {
          criterion: "GRA",
          nameEn: "Grammatical Range & Accuracy",
          nameVn: "Ngữ pháp",
          rawBand: 7,
          band: 7,
          evidenceQuotes: ["urban transit requires targeted capital investment"],
          checklist: { majoritySentencesErrorFree: true },
          negativeCapsTriggered: [],
          strengths: ["High clause accuracy"],
          weaknesses: [],
          nextBandAdvice: "Introduce inversion and participle clauses.",
        },
      ],
      appliedBandCaps: [
        {
          criterion: "TA_TR",
          beforeBand: 7,
          afterBand: 5,
          capCode: "SEVERE_UNDERLENGTH",
          reasonEn: "Task 2 net word count is well below 250 words.",
          reasonVn: "Bài viết thiếu từ nghiêm trọng.",
        },
        {
          criterion: "CC",
          beforeBand: 5,
          afterBand: 5,
          capCode: "NO_PARAGRAPHING",
          reasonEn: "Official May 2023 Bold Band 5 Task 2 CC: paragraphing missing.",
          reasonVn: "Thiếu chia đoạn.",
        },
      ],
      inlineIssues: [],
      upgradedSentences: [
        {
          original: "Moreover, cities benefit significantly.",
          upgraded: "Consequently, metropolitan centres reap substantial economic dividends.",
          targetBand: "Band 8.5",
          criterionFocus: "LR",
          explanation: "Upgrades general nouns and verbs to precise academic collocations.",
        },
      ],
      nlpDossier: {
        languageToolAvailable: true,
        rawWordCount: 185,
        netWordCount: 180,
        promptCopiedWords: 5,
        promptCopiedRatio: 0.027,
        paragraphCount: 3,
        sentenceCount: 10,
        avgSentenceLength: 18.5,
        sentenceLengthStdDev: 4.2,
        bulletPointLineRatio: 0,
        meetsMinWordCount: false,
        grammarIssueCount: 0,
        spellingIssueCount: 0,
        punctuationIssueCount: 0,
        wordChoiceIssueCount: 0,
        styleIssueCount: 0,
        totalBlockingIssues: 0,
        errorsPer100Words: 0,
        spellingErrorsPer100Words: 0,
        sentencesWithErrors: 0,
        estimatedErrorFreeSentenceRatio: 1,
        spellingVariantProfile: "UK",
        simpleSentenceCount: 3,
        compoundSentenceCount: 3,
        complexSentenceCount: 4,
        complexSentenceRatio: 0.4,
        subordinateClauseCount: 5,
        relativeClauseCount: 2,
        passiveVoiceCount: 1,
        modalVerbCount: 2,
        uniqueLemmaCount: 112,
        typeTokenRatio: 0.61,
        mtldScore: 76.4,
        cefrCounts: { B2: 18, C1: 9 },
        advancedVocabPct: 14.5,
        awlWordCount: 8,
        awlCoveragePct: 4.3,
        awlWordsUsed: ["investment", "significant"],
        overusedContentWords: [],
        informalContractionCount: 0,
        informalSlangHits: [],
        cohesiveDeviceCounts: { ADDITIVE: 2 },
        frontLoadedLinkerCount: 5,
        frontLoadedLinkerRatio: 0.5,
        mechanicalCohesionFlag: true,
        adjacentSentenceLexicalOverlap: 0.14,
        singleSentenceParagraphCount: 0,
        matchedDataFigures: [],
        unmatchedDataFigures: [],
        hasOverviewSignalPhrase: true,
        hasPersonalOpinionViolation: false,
        hasGreeting: false,
        hasSignOff: false,
        registerMismatchSignals: [],
        promptKeywordCoverageRatio: 0.85,
        hasIntroductionAndConclusion: true,
      },
    },
  };

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders overall band, round-down explanation, 4 integer criteria scores, applied caps, revision delta, and interactive diagnostic tabs", () => {
    render(<IeltsBandResultView submission={submission} isEn={true} />);

    expect(screen.getByTestId("ielts-overall-band")).toHaveTextContent("6.5");
    expect(screen.getByText("Avg 6.75 → 6.5 (rounded down)")).toBeInTheDocument();
    expect(screen.getByText("+0.5 vs v1")).toBeInTheDocument();

    expect(screen.getByTestId("applied-band-caps")).toHaveTextContent("TA_TR: 7 → 5");
    expect(screen.getByTestId("applied-band-caps")).toHaveTextContent("CC: Max Band 5");
    expect(screen.getByTestId("applied-band-caps")).toHaveTextContent(
      "Task 2 net word count is well below 250 words."
    );

    expect(screen.getByText("Capped from 7 → 5")).toBeInTheDocument();
    expect(screen.getByText("Capped from 7 → 6")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "NLP Diagnostics" }));
    expect(screen.getByText("76.4")).toBeInTheDocument();
    expect(screen.getByText("Mechanical linker overuse detected")).toBeInTheDocument();
    expect(screen.getByText("investment")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Sentence Upgrades" }));
    expect(
      screen.getByText("Consequently, metropolitan centres reap substantial economic dividends.")
    ).toBeInTheDocument();
  });

  it("renders error alert on rejected coaching fetch and resets cached coaching and error when submission.id changes", async () => {
    const spy = vi
      .spyOn(ieltsWritingService, "getCoaching")
      .mockRejectedValueOnce(new Error("AI timeout"))
      .mockResolvedValueOnce({
        feedbackLanguage: "en",
        outlineSteps: [{ paragraph: "Intro", purpose: "Hook", keyPoints: ["Context"] }],
        keyVocabulary: [{ term: "paradigm", cefr: "C1", meaning: "model", example: "A new paradigm." }],
        usefulStructures: ["Not only does..."],
        band8ModelEssay: "Sample Band 8 model essay for submission 2.",
        modelEssayHighlights: ["Clear thesis"],
      });

    const { rerender } = render(<IeltsBandResultView submission={submission} isEn={true} />);

    fireEvent.click(screen.getByRole("button", { name: "Band 8+ Model Essay" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Failed to load coaching guide. Please try again.");
    });

    const otherSubmission: IeltsSubmissionDetail = {
      ...submission,
      id: "sub-other",
      prompt: {
        ...submission.prompt,
        id: "prompt-other",
        title: "Second Submission Prompt",
      },
    };
    rerender(<IeltsBandResultView submission={otherSubmission} isEn={true} />);

    expect(screen.queryByRole("alert")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Band 8+ Model Essay" }));
    await waitFor(() => {
      expect(screen.getByText("Sample Band 8 model essay for submission 2.")).toBeInTheDocument();
    });
    expect(spy).toHaveBeenCalledTimes(2);
  });
});
