import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import LessonStudyNotesPanel from "@/features/practice/components/LessonStudyNotesPanel";
import type { LessonStudyNotesResponse } from "@/features/practice/types/studyNotes";

const mockFetchCustomVocabularyLists = vi.fn();
const mockAddWordToCustomList = vi.fn();
const mockAddWordsToCustomList = vi.fn();
const mockCreateCustomVocabularyList = vi.fn();
const mockPlayAudioOrTTS = vi.fn();
const mockPlayTTS = vi.fn();

vi.mock("@/features/vocabulary/services/customVocabularyListService", () => ({
  fetchCustomVocabularyLists: (...args: unknown[]) =>
    mockFetchCustomVocabularyLists(...args),
  addWordToCustomList: (...args: unknown[]) => mockAddWordToCustomList(...args),
  addWordsToCustomList: (...args: unknown[]) =>
    mockAddWordsToCustomList(...args),
  createCustomVocabularyList: (...args: unknown[]) =>
    mockCreateCustomVocabularyList(...args),
}));

vi.mock("@/lib/tts", () => ({
  playAudioOrTTS: (...args: unknown[]) => mockPlayAudioOrTTS(...args),
  playTTS: (...args: unknown[]) => mockPlayTTS(...args),
}));

const sampleReadyNotes: LessonStudyNotesResponse = {
  lessonId: "lesson-1",
  targetLanguage: "vi",
  status: "READY",
  stale: false,
  overview: {
    summaryVi: "Bài nghe chia sẻ bí quyết hình thành thói quen tốt mỗi ngày.",
    topicLabel: "Phát triển bản thân",
    registerTone: "Thân mật",
    communicativePurposeVi: "Khuyên người nghe duy trì sự nhất quán.",
  },
  vocabularies: [
    {
      id: "vocab-1",
      term: "figure out",
      lookupWord: "figure out",
      category: "PHRASAL_VERB",
      partOfSpeech: "phrasal verb",
      cefrLevel: "B1",
      ipa: "/ˈfɪɡ.jər aʊt/",
      audioUrl: "https://cdn.example.com/figure-out.mp3",
      vocabularyId: "v-1",
      meaningVi: "tìm ra, hiểu ra",
      usageNoteVi: "Dùng phổ biến trong văn nói.",
      segmentId: "seg-1",
      segmentIndex: 0,
      startTime: 1,
      endTime: 4,
      quote: "First, let us figure out what matters.",
    },
    {
      id: "vocab-2",
      term: "consistency",
      lookupWord: "consistency",
      category: "WORD",
      partOfSpeech: "noun",
      cefrLevel: "B2",
      ipa: "/kənˈsɪs.tən.si/",
      meaningVi: "tính nhất quán, sự kiên trì",
      segmentId: "seg-2",
      segmentIndex: 1,
      startTime: 5,
      endTime: 9,
      quote: "Not only does consistency matter, it builds momentum.",
    },
  ],
  structures: [
    {
      id: "struct-1",
      pattern: "Not only + auxiliary + S + V, ...",
      explanationVi: "Đảo ngữ nhấn mạnh không những... mà còn...",
      segmentId: "seg-2",
      segmentIndex: 1,
      startTime: 5,
      endTime: 9,
      quote: "Not only does consistency matter, it builds momentum.",
      examples: [
        {
          en: "Not only did he listen, he took detailed notes.",
          vi: "Anh ấy không chỉ nghe mà còn ghi chép cẩn thận.",
        },
      ],
    },
  ],
};

describe("LessonStudyNotesPanel", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockFetchCustomVocabularyLists.mockResolvedValue({
      myLists: [{ id: "list-1", title: "My Daily Vocab", wordCount: 5 }],
      sharedWithMe: [],
    });
    mockAddWordToCustomList.mockResolvedValue({ id: "item-1" });
    mockAddWordsToCustomList.mockResolvedValue([{ id: "item-1" }]);
    mockCreateCustomVocabularyList.mockResolvedValue({
      id: "list-new",
      title: "Tổng hợp: Habits",
    });
  });

  it("renders loading skeleton while GENERATING", () => {
    render(
      <LessonStudyNotesPanel
        lessonId="lesson-1"
        data={{
          lessonId: "lesson-1",
          targetLanguage: "vi",
          status: "GENERATING",
          stale: false,
          vocabularies: [],
          structures: [],
        }}
        isPolling={true}
      />
    );

    expect(screen.getByTestId("study-notes-loading")).toBeInTheDocument();
    expect(
      screen.getByText(/AI đang tổng hợp từ vựng & cấu trúc câu/i)
    ).toBeInTheDocument();
  });

  it("renders FAILED error state and invokes onRetry", () => {
    const onRetry = vi.fn();
    render(
      <LessonStudyNotesPanel
        lessonId="lesson-1"
        data={{
          lessonId: "lesson-1",
          targetLanguage: "vi",
          status: "FAILED",
          stale: false,
          vocabularies: [],
          structures: [],
          errorMessage: "Quota exceeded",
        }}
        onRetry={onRetry}
      />
    );

    expect(screen.getByTestId("study-notes-error")).toBeInTheDocument();
    expect(screen.getByText("Quota exceeded")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /thử tạo lại/i }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it("enforces progressive unlock when uncompleted and toggles Xem toàn bộ", () => {
    render(
      <LessonStudyNotesPanel
        lessonId="lesson-1"
        lessonTitle="Habits"
        data={sampleReadyNotes}
        progressiveUnlock={true}
        completedSegmentIds={new Set(["seg-1"])}
        totalSegments={2}
      />
    );

    // seg-1 item visible, seg-2 items hidden
    expect(screen.getByText("figure out")).toBeInTheDocument();
    expect(screen.queryByText("consistency")).not.toBeInTheDocument();
    expect(
      screen.queryByText(/Not only \+ auxiliary/i)
    ).not.toBeInTheDocument();
    expect(screen.getByText(/Đang ẩn 2 mục/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /xem toàn bộ/i }));

    expect(screen.getByText("consistency")).toBeInTheDocument();
    expect(screen.getByText(/Not only \+ auxiliary/i)).toBeInTheDocument();
  });

  it("highlights struggled items, filters Cần chú ý, triggers audio/lookup/replay, and saves to list", async () => {
    const onPlaySegment = vi.fn();
    const onWordClick = vi.fn();

    render(
      <LessonStudyNotesPanel
        lessonId="lesson-1"
        lessonTitle="Habits"
        data={sampleReadyNotes}
        progressiveUnlock={false}
        struggledSegmentIds={new Set(["seg-2"])}
        onPlaySegment={onPlaySegment}
        onWordClick={onWordClick}
      />
    );

    expect(screen.getAllByText("Cần chú ý").length).toBeGreaterThanOrEqual(2);

    // Filter only struggled vocab
    fireEvent.click(screen.getByRole("button", { name: "Cần chú ý" }));
    expect(screen.queryByText("figure out")).not.toBeInTheDocument();
    expect(screen.getByText("consistency")).toBeInTheDocument();

    // Reset filter to ALL
    fireEvent.click(screen.getByRole("button", { name: /^tất cả/i }));
    expect(screen.getByText("figure out")).toBeInTheDocument();

    // Pronunciation speaker
    fireEvent.click(
      screen.getByRole("button", { name: /nghe phát âm figure out/i })
    );
    expect(mockPlayAudioOrTTS).toHaveBeenCalledWith(
      "figure out",
      "https://cdn.example.com/figure-out.mp3"
    );

    // Lookup popup callback
    const lookupBtns = screen.getAllByRole("button", { name: /tra cứu/i });
    fireEvent.click(lookupBtns[0]);
    expect(onWordClick).toHaveBeenCalledWith("figure out");

    // Quote replay callback
    fireEvent.click(screen.getByText(/First, let us figure out/i));
    expect(onPlaySegment).toHaveBeenCalledWith("seg-1");

    // Bulk save to new list
    fireEvent.click(
      screen.getByRole("button", { name: /lưu tất cả thành 1 bộ từ/i })
    );
    await waitFor(() => {
      expect(mockFetchCustomVocabularyLists).toHaveBeenCalled();
    });

    fireEvent.click(screen.getByRole("button", { name: /lưu 2 từ vào bộ từ/i }));
    await waitFor(() => {
      expect(mockCreateCustomVocabularyList).toHaveBeenCalled();
      expect(mockAddWordsToCustomList).toHaveBeenCalledWith(
        "list-new",
        expect.objectContaining({
          words: ["figure out", "consistency"],
        })
      );
    });
  });
});
