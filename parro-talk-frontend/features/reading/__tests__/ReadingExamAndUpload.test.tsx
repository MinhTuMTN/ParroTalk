import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { ReadingExamRoom } from "../components/exam/ReadingExamRoom";
import { ReadingStructureConfirmCard } from "../components/upload/ReadingStructureConfirmCard";
import type {
  ReadingSessionResponseDto,
  ReadingStructureVerificationDto,
} from "../types/reading";

const mockPush = vi.fn();
const mockGetSession = vi.fn();
const mockSaveSessionProgress = vi.fn();
const mockSubmitSession = vi.fn();
const mockContextualLookup = vi.fn();
const mockParseAnswers = vi.fn();
const mockGenerateAnswersWithAi = vi.fn();
const mockGetVocabularyByWord = vi.fn();
const mockFetchCustomLists = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: mockPush }),
  useParams: () => ({ sessionId: "session-1" }),
}));

vi.mock("@/features/auth/hooks/useAuth", () => ({
  useAuth: () => ({
    isAuthenticated: true,
    user: { id: "u1", fullName: "IELTS Tester", role: "USER" },
  }),
}));

vi.mock("@/features/vocabulary/services/api", () => ({
  getVocabularyByWord: (...args: unknown[]) => mockGetVocabularyByWord(...args),
}));

vi.mock("@/features/vocabulary/services/customVocabularyListService", () => ({
  fetchCustomVocabularyLists: (...args: unknown[]) => mockFetchCustomLists(...args),
  createCustomVocabularyList: vi.fn(),
}));

vi.mock("@/features/vocabulary/services/vocabularyLookupService", () => ({
  streamVocabularyLookup: vi.fn(),
  saveLookedUpVocabulary: vi.fn(),
}));

vi.mock("../services/readingService", () => ({
  readingService: {
    getSession: (...args: unknown[]) => mockGetSession(...args),
    saveSessionProgress: (...args: unknown[]) => mockSaveSessionProgress(...args),
    submitSession: (...args: unknown[]) => mockSubmitSession(...args),
    contextualLookup: (...args: unknown[]) => mockContextualLookup(...args),
    parseAnswers: (...args: unknown[]) => mockParseAnswers(...args),
    generateAnswersWithAi: (...args: unknown[]) => mockGenerateAnswersWithAi(...args),
    explainQuestion: vi.fn(),
    startSession: vi.fn(),
  },
}));

function buildSampleSession(
  mode: "EXAM" | "DICTIONARY",
  status: "IN_PROGRESS" | "SUBMITTED" = "IN_PROGRESS"
): ReadingSessionResponseDto {
  return {
    sessionId: "session-1",
    testId: "test-1",
    testTitle: "Chronobiology Mock Test",
    testType: "ACADEMIC",
    answerSource: "CURATED",
    mode,
    timerMode: mode === "EXAM" ? "COUNTDOWN" : "COUNTUP",
    selectedPassages: [1],
    timeLimitSeconds: mode === "EXAM" ? 1200 : null,
    elapsedSeconds: 42,
    status,
    passages: [
      {
        passageNumber: 1,
        title: "Chronobiology",
        subtitle: "Passage 1",
        paragraphs: [
          {
            id: "p1-1",
            label: null,
            text: "Melatonin opens the biological gate for sleep onset while adenosine builds sleep pressure.",
          },
        ],
        diagrams: [],
      },
    ],
    questionGroups: [
      {
        groupId: "g1",
        passageNumber: 1,
        questionType: "TRUE_FALSE_NOT_GIVEN",
        startQuestion: 1,
        endQuestion: 1,
        instruction: "Choose TRUE, FALSE, or NOT GIVEN.",
        sharedOptions: [],
        questions: [{ questionNumber: 1, prompt: "Melatonin opens the biological gate for sleep.", options: [], linkedQuestionNumbers: [] }],
      },
      {
        groupId: "g2",
        passageNumber: 1,
        questionType: "NOTE_COMPLETION",
        startQuestion: 2,
        endQuestion: 2,
        instruction: "Complete the note using ONE WORD ONLY.",
        wordLimitInstruction: "ONE WORD ONLY",
        sharedOptions: [],
        contentTemplate: "Sleep pressure rises as {{2}} accumulates.",
        questions: [{ questionNumber: 2, prompt: "Accumulates", options: [], linkedQuestionNumbers: [], wordLimit: 1 }],
      },
    ],
    userAnswers: status === "SUBMITTED" ? { "1": "TRUE", "2": "adenosine" } : {},
    reviewFlags: [],
    highlights: [],
    uiPreferences: { fontSize: "standard", contrastTheme: "black-on-white", splitRatio: 0.5 },
    gradingResult:
      status === "SUBMITTED"
        ? {
            correctCount: 2,
            totalQuestions: 2,
            accuracyPercent: 100,
            estimatedBand: 9.0,
            questionResults: [
              {
                questionNumber: 1,
                questionType: "TRUE_FALSE_NOT_GIVEN",
                userAnswer: "TRUE",
                correctAnswer: "TRUE",
                acceptableAnswers: ["TRUE"],
                correct: true,
                skipped: false,
                evidenceParagraphId: "p1-1",
                evidenceQuote: "Melatonin opens the biological gate for sleep onset",
                explanationVn: "Đoạn 1 xác nhận melatonin mở cổng sinh học cho giấc ngủ.",
                aiGenerated: false,
              },
              {
                questionNumber: 2,
                questionType: "NOTE_COMPLETION",
                userAnswer: "adenosine",
                correctAnswer: "adenosine",
                acceptableAnswers: ["adenosine"],
                correct: true,
                skipped: false,
                evidenceParagraphId: "p1-1",
                evidenceQuote: "adenosine builds sleep pressure",
                explanationVn: "Adenosine tích tụ gây áp lực buồn ngủ.",
                aiGenerated: false,
              },
            ],
            typeBreakdown: [],
          }
        : null,
    createdAt: "2026-12-06T00:00:00Z",
  };
}

describe("IELTS Reading Exam Room & Upload Verification", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.HTMLElement.prototype.scrollIntoView = vi.fn();
    mockGetVocabularyByWord.mockResolvedValue({ code: 1000, result: { word: "adenosine", commonMeaningVn: "hoạt chất adenosine", pronunciations: [], senses: [] } });
    mockFetchCustomLists.mockResolvedValue({ myLists: [], sharedWithMe: [] });
    mockContextualLookup.mockResolvedValue({
      selectionText: "adenosine",
      contextualMeaningVn: "chất dẫn truyền gây buồn ngủ tích tụ khi thức",
      partOfSpeechOrType: "noun",
    });
  });

  it("disables dictionary double-click in Mode 1 EXAM and renders inline {{n}} completion inputs", async () => {
    mockGetSession.mockResolvedValueOnce(buildSampleSession("EXAM", "IN_PROGRESS"));

    render(<ReadingExamRoom sessionId="session-1" />);

    await screen.findByText("Chronobiology Mock Test");
    expect(screen.getByText("Thi thật IELTS")).toBeInTheDocument();

    // Inline {{2}} slot renders an accessible input labeled Question 2
    const blankInput = screen.getByLabelText("Question 2") as HTMLInputElement;
    fireEvent.change(blankInput, { target: { value: "adenosine" } });
    expect(blankInput.value).toBe("adenosine");

    // Double clicking a word in EXAM mode must NOT invoke dictionary lookup
    vi.spyOn(window, "getSelection").mockReturnValue({
      isCollapsed: false,
      toString: () => "adenosine",
    } as unknown as Selection);
    const paraText = screen.getByText(/while adenosine builds sleep pressure/);
    fireEvent.doubleClick(paraText);
    expect(mockContextualLookup).not.toHaveBeenCalled();
  });

  it("enables instant dictionary lookup on double-click in Mode 2 DICTIONARY", async () => {
    mockGetSession.mockResolvedValueOnce(buildSampleSession("DICTIONARY", "IN_PROGRESS"));

    render(<ReadingExamRoom sessionId="session-1" />);

    await screen.findByText("Thi + Từ điển");

    vi.spyOn(window, "getSelection").mockReturnValue({
      isCollapsed: false,
      toString: () => "adenosine",
    } as unknown as Selection);

    const paraText = screen.getByText(/while adenosine builds sleep pressure/);
    fireEvent.doubleClick(paraText);

    await waitFor(() => {
      expect(mockContextualLookup).toHaveBeenCalledWith(
        expect.objectContaining({ selectionText: "adenosine" })
      );
    });
    expect(await screen.findByText("chất dẫn truyền gây buồn ngủ tích tụ khi thức")).toBeInTheDocument();
  });

  it("displays spoiler-free upload confirmation and triggers AI solve when answer key is missing", async () => {
    const initial: ReadingStructureVerificationDto = {
      testId: "test-upload-1",
      title: "Uploaded Geothermal Passage",
      testType: "ACADEMIC",
      visibility: "PRIVATE",
      status: "PENDING_REVIEW",
      sourceType: "PDF_UPLOAD",
      passageCount: 1,
      totalQuestions: 5,
      recommendedTimeMinutes: 20,
      answerSource: "MISSING",
      answeredCount: 0,
      questionTypeTags: ["TRUE_FALSE_NOT_GIVEN"],
      passageSummaries: [{ passageNumber: 1, title: "Geothermal Loops", paragraphCount: 4, wordCount: 620, hasDiagrams: false }],
      questionGroupSummaries: [{ groupId: "g1", passageNumber: 1, questionType: "TRUE_FALSE_NOT_GIVEN", startQuestion: 1, endQuestion: 5, questionCount: 5, instructionPreview: "Choose TRUE, FALSE, or NOT GIVEN" }],
    };

    const solved: ReadingStructureVerificationDto = {
      ...initial,
      answerSource: "AI_GENERATED",
      answeredCount: 5,
    };
    mockGenerateAnswersWithAi.mockResolvedValueOnce(solved);
    const onUpdated = vi.fn();

    render(
      <ReadingStructureConfirmCard
        verification={initial}
        onUpdated={onUpdated}
        onResetUpload={vi.fn()}
      />
    );

    expect(screen.getByText("Uploaded Geothermal Passage")).toBeInTheDocument();
    expect(screen.getByText(/Chưa có đáp án/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Để AI tự giải/i }));
    await waitFor(() => expect(mockGenerateAnswersWithAi).toHaveBeenCalledWith("test-upload-1"));
    expect(onUpdated).toHaveBeenCalledWith(solved);
  });

  it("renders score banner and highlights evidence quote on Locate Evidence click in Review mode", async () => {
    mockGetSession.mockResolvedValueOnce(buildSampleSession("EXAM", "SUBMITTED"));

    render(<ReadingExamRoom sessionId="session-1" />);

    await screen.findByText("Band 9.0");
    expect(screen.getByText(/Đúng 2\/2 câu/)).toBeInTheDocument();

    const locateButtons = screen.getAllByRole("button", { name: /Định vị dẫn chứng/i });
    fireEvent.click(locateButtons[0]);

    await waitFor(() => {
      const mark = document.querySelector('[data-evidence-active="true"]');
      expect(mark).not.toBeNull();
      expect(mark?.textContent).toContain("Melatonin opens the biological gate for sleep onset");
    });
  });

  it("retains SelectionToolbar across synthetic click after mouseUp and jumps palette to inline blank #2", async () => {
    mockGetSession.mockResolvedValueOnce(buildSampleSession("DICTIONARY", "IN_PROGRESS"));

    render(<ReadingExamRoom sessionId="session-1" />);

    await screen.findByText("Thi + Từ điển");

    // 1. Simulate dragging to select phrase -> mouseDown, mouseUp, then synthetic click bubbling to root
    vi.spyOn(window, "getSelection").mockReturnValue({
      isCollapsed: false,
      toString: () => "sleep onset",
    } as unknown as Selection);

    const paraText = screen.getByText(/while adenosine builds sleep pressure/);
    fireEvent.mouseDown(paraText);
    fireEvent.mouseUp(paraText);
    fireEvent.click(paraText);

    // Toolbar must remain open after synthetic click
    const lookupBtn = await screen.findByRole("button", { name: /Tra từ/i });
    expect(lookupBtn).toBeInTheDocument();

    // Clicking a Highlight button highlights the selected text in yellow
    const yellowBtn = screen.getByTitle("Highlight (Vàng)");
    fireEvent.click(yellowBtn);
    await waitFor(() => {
      expect(document.querySelector("mark")?.textContent).toBe("sleep onset");
    });

    // 2. Clicking Q2 in bottom palette targets inline slot #reading-question-2
    const blankSlot = document.getElementById("reading-question-2");
    expect(blankSlot).not.toBeNull();
    const scrollSpy = vi.fn();
    if (blankSlot) {
      blankSlot.scrollIntoView = scrollSpy;
    }

    fireEvent.click(screen.getByRole("button", { name: "Jump to question 2" }));
    await waitFor(() => expect(scrollSpy).toHaveBeenCalled());
  });
});
