import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import PracticePage from "@/app/(main)/practice/[lessonId]/page";
import { DEFAULT_USER_SETTINGS } from "@/features/settings/types";

const mockPush = vi.fn();
const mockGetLessonById = vi.fn();
const mockGetLessonProgress = vi.fn();
const mockSubmitAnswer = vi.fn();
const mockFinalLessonSubmit = vi.fn();
const mockGetLessonStudyNotes = vi.fn();
const mockRetryLessonStudyNotes = vi.fn();

vi.mock("next/navigation", () => ({
  useParams: () => ({ lessonId: "lesson-1" }),
  useRouter: () => ({ push: mockPush }),
}));

vi.mock("@/features/auth/hooks/useAuth", () => ({
  useAuth: () => ({ user: { fullName: "Tester" } }),
}));

vi.mock("@/hooks/useUI", () => ({
  useUI: () => ({ openMobileMenu: vi.fn() }),
}));

vi.mock("@/features/settings/hooks/useUserSettings", () => ({
  useUserSettings: () => ({
    settings: { ...DEFAULT_USER_SETTINGS, uiLanguage: "en" },
    updateSettings: vi.fn(),
  }),
}));

vi.mock("@/features/lesson/services/lessonService", () => ({
  lessonService: {
    getLessonById: (...args: unknown[]) => mockGetLessonById(...args),
    getLessonProgress: (...args: unknown[]) => mockGetLessonProgress(...args),
    submitAnswer: (...args: unknown[]) => mockSubmitAnswer(...args),
    finalLessonSubmit: (...args: unknown[]) => mockFinalLessonSubmit(...args),
    getLessonStudyNotes: (...args: unknown[]) =>
      mockGetLessonStudyNotes(...args),
    retryLessonStudyNotes: (...args: unknown[]) =>
      mockRetryLessonStudyNotes(...args),
    incrementReplay: vi.fn().mockResolvedValue(undefined),
    incrementHint: vi.fn().mockResolvedValue(undefined),
  },
}));

vi.mock("@/features/vocabulary/services/customVocabularyListService", () => ({
  fetchCustomVocabularyLists: vi.fn().mockResolvedValue({
    myLists: [],
    sharedWithMe: [],
  }),
  addWordToCustomList: vi.fn(),
  addWordsToCustomList: vi.fn(),
  createCustomVocabularyList: vi.fn(),
}));

vi.mock("@/features/practice/components/VideoPlayer", () => ({
  default: () => <div data-testid="video-player" />,
}));

vi.mock("@/features/practice/components/TranscriptList", () => ({
  default: () => <div data-testid="transcript-list" />,
}));

vi.mock("@/features/practice/components/WordDictation", () => ({
  default: ({
    sentence,
    onSentenceComplete,
  }: {
    sentence: string;
    onSentenceComplete: () => void;
  }) => (
    <div data-testid="word-dictation">
      <span>{sentence}</span>
      <button type="button" onClick={onSentenceComplete}>
        Complete Current
      </button>
    </div>
  ),
}));

vi.mock("@/features/practice/components/FillInBlanksDictation", () => ({
  default: () => <div data-testid="fill-blanks-dictation" />,
}));

vi.mock("@/components/vocabulary/VocabularyDetailPopup", () => ({
  default: () => null,
}));

const sampleLesson = {
  id: "lesson-1",
  title: "Habit Loop",
  fileUrl: "https://example.com/audio.mp3",
  duration: 45,
  segments: [
    { id: "s1", start: 0, end: 5, text: "Sentence one.", translation: { translatedText: "Câu một." } },
    { id: "s2", start: 5, end: 10, text: "Sentence two.", translation: { translatedText: "Câu hai." } },
  ],
};

const sampleStudyNotes = {
  lessonId: "lesson-1",
  targetLanguage: "vi",
  status: "READY",
  stale: false,
  overview: { summaryVi: "Tóm tắt Habit Loop." },
  vocabularies: [
    {
      id: "v1",
      term: "trigger",
      lookupWord: "trigger",
      category: "WORD",
      meaningVi: "kích hoạt",
      segmentId: "s1",
      startTime: 0,
      endTime: 5,
      quote: "Sentence one.",
    },
    {
      id: "v2",
      term: "reward",
      lookupWord: "reward",
      category: "WORD",
      meaningVi: "phần thưởng",
      segmentId: "s2",
      startTime: 5,
      endTime: 10,
      quote: "Sentence two.",
    },
  ],
  structures: [],
};

describe("PracticePage Study Notes integration", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
    window.history.replaceState({}, "", "/practice/lesson-1");
    mockGetLessonById.mockResolvedValue(sampleLesson);
    mockGetLessonProgress.mockResolvedValue(null);
    mockSubmitAnswer.mockResolvedValue({});
    mockFinalLessonSubmit.mockResolvedValue({ score: 9, passed: true });
    mockGetLessonStudyNotes.mockResolvedValue(sampleStudyNotes);
  });

  it("switches to Tổng hợp tab and unlocks items as sentences are completed", async () => {
    render(<PracticePage />);

    await waitFor(() => {
      expect(screen.getByText("Sentence 1/2")).toBeInTheDocument();
    });

    const takeawayTabs = screen.getAllByRole("tab", { name: /tổng hợp/i });
    expect(takeawayTabs.length).toBe(2); // desktop + mobile
    fireEvent.click(takeawayTabs[0]);

    await waitFor(() => {
      expect(mockGetLessonStudyNotes).toHaveBeenCalledWith("lesson-1", "vi");
      expect(screen.getByTestId("study-notes-spoiler-guard")).toBeInTheDocument();
    });

    // Complete sentence 1 -> unlocks v1 (s1) while keeping v2 (s2) hidden
    fireEvent.click(screen.getByRole("button", { name: /complete current/i }));
    await waitFor(() => {
      expect(screen.getByText("trigger")).toBeInTheDocument();
    });
    expect(screen.queryByText("reward")).not.toBeInTheDocument();
  });

  it("opens Tổng hợp immediately via ?tab=takeaways and unlocks all items when lastProgress >= 1.0", async () => {
    window.history.replaceState({}, "", "/practice/lesson-1?tab=takeaways");
    mockGetLessonProgress.mockResolvedValue({
      lastProgress: 1.0,
      draftSegments: [],
    });

    render(<PracticePage />);

    await waitFor(() => {
      expect(mockGetLessonStudyNotes).toHaveBeenCalledWith("lesson-1", "vi");
      expect(screen.getByText("trigger")).toBeInTheDocument();
      expect(screen.getByText("reward")).toBeInTheDocument();
    });
  });

  it("saves struggledSegmentIds and redirects to /result?lessonId=...&mode=FULL on lesson submit", async () => {
    render(<PracticePage />);

    await waitFor(() => {
      expect(screen.getByText("Sentence 1/2")).toBeInTheDocument();
    });

    // Skip sentence 1 -> marks s1 as struggled
    fireEvent.click(screen.getByRole("button", { name: /next sentence/i }));
    // Complete sentence 2
    fireEvent.click(screen.getByRole("button", { name: /complete current/i }));
    fireEvent.click(screen.getByRole("button", { name: /review skipped \(1\)/i }));
    // Complete sentence 1
    fireEvent.click(screen.getByRole("button", { name: /complete current/i }));
    fireEvent.click(screen.getByRole("button", { name: /submit lesson/i }));

    await waitFor(() => {
      expect(mockPush).toHaveBeenCalledWith("/result?lessonId=lesson-1&mode=FULL");
    });

    const stored = JSON.parse(localStorage.getItem("parrotalk_last_result") || "{}");
    expect(stored.lessonId).toBe("lesson-1");
    expect(stored.lessonTitle).toBe("Habit Loop");
    expect(stored.struggledSegmentIds).toEqual(["s1"]);
  });
});
