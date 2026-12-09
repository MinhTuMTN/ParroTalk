import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import ResultPage from "@/app/(main)/result/page";

const mockGetLatestLessonResult = vi.fn();
const mockGetLessonStudyNotes = vi.fn();

let mockSearchParamsString = "";

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams(mockSearchParamsString),
}));

vi.mock("@/features/lesson/services/lessonService", () => ({
  lessonService: {
    getLatestLessonResult: (...args: unknown[]) =>
      mockGetLatestLessonResult(...args),
    getLessonStudyNotes: (...args: unknown[]) =>
      mockGetLessonStudyNotes(...args),
    retryLessonStudyNotes: vi.fn(),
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

const sampleNotes = {
  lessonId: "lesson-1",
  targetLanguage: "vi",
  status: "READY",
  stale: false,
  overview: {
    summaryVi: "Tóm tắt bài học về giao tiếp công sở.",
  },
  vocabularies: [
    {
      id: "v1",
      term: "follow up",
      lookupWord: "follow up",
      category: "PHRASAL_VERB",
      meaningVi: "theo sát, trao đổi tiếp",
      segmentId: "seg-struggled",
      quote: "I will follow up on that tomorrow.",
    },
  ],
  structures: [],
};

describe("ResultPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
    mockSearchParamsString = "";
    mockGetLessonStudyNotes.mockResolvedValue(sampleNotes);
  });

  it("renders score and study notes from localStorage with struggled highlight", async () => {
    localStorage.setItem(
      "parrotalk_last_result",
      JSON.stringify({
        lessonId: "lesson-1",
        lessonTitle: "Office Sync",
        mode: "FULL",
        score: 8.5,
        passed: true,
        struggledSegmentIds: ["seg-struggled"],
      })
    );

    render(<ResultPage />);

    await waitFor(() => {
      expect(screen.getByText("Office Sync")).toBeInTheDocument();
      expect(screen.getByText("8.5")).toBeInTheDocument();
      expect(screen.getByText("follow up")).toBeInTheDocument();
      expect(screen.getAllByText("Cần chú ý").length).toBeGreaterThanOrEqual(1);
    });
    expect(mockGetLatestLessonResult).not.toHaveBeenCalled();
  });

  it("falls back to getLatestLessonResult when localStorage is empty and ?lessonId is provided", async () => {
    mockSearchParamsString = "lessonId=lesson-1&mode=MEDIUM";
    mockGetLatestLessonResult.mockResolvedValue({
      lessonId: "lesson-1",
      lessonTitle: "Recovered Lesson",
      mode: "MEDIUM",
      score: 9.0,
      passed: true,
      struggledSegmentIds: ["seg-struggled"],
    });

    render(<ResultPage />);

    await waitFor(() => {
      expect(mockGetLatestLessonResult).toHaveBeenCalledWith(
        "lesson-1",
        "MEDIUM"
      );
      expect(screen.getByText("Recovered Lesson")).toBeInTheDocument();
      expect(screen.getByText("9.0")).toBeInTheDocument();
      expect(screen.getByText("follow up")).toBeInTheDocument();
    });
  });
});
