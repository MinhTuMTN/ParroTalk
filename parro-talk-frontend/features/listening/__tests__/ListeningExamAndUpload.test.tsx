import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { ListeningExamRoom } from "../components/exam/ListeningExamRoom";
import { ListeningUploadWizard } from "../components/upload/ListeningUploadWizard";
import { listeningService } from "../services/listeningService";
import type { ListeningSessionResponseDto } from "../types/listening";

const mockPush = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: mockPush, replace: vi.fn() }),
  usePathname: () => "/listening",
  useSearchParams: () => new URLSearchParams(),
}));

vi.mock("@/features/auth/hooks/useAuth", () => ({
  useAuth: () => ({ isAuthenticated: true, isLoading: false, user: { id: "u1", role: "USER" } }),
}));

vi.mock("@/hooks/useUI", () => ({
  useUI: () => ({ openMobileMenu: vi.fn() }),
}));

vi.mock("@/components/common/UserMenu", () => ({
  default: () => <div data-testid="user-menu" />,
}));

vi.mock("../services/listeningService", () => ({
  listeningService: {
    getSession: vi.fn(),
    saveSessionProgress: vi.fn().mockResolvedValue({}),
    submitSession: vi.fn(),
    explainQuestion: vi.fn(),
    contextualLookup: vi.fn(),
    uploadFiles: vi.fn(),
  },
}));

function buildMockSession(overrides: Partial<ListeningSessionResponseDto> = {}): ListeningSessionResponseDto {
  return {
    sessionId: "s-1",
    testId: "t-1",
    testTitle: "IDP Listening Showcase",
    audioMode: "PER_PART",
    audioDurationSeconds: 120,
    answerSource: "CURATED",
    transcriptStatus: "READY",
    mode: "EXAM",
    timerMode: "COUNTDOWN",
    selectedParts: [1, 2],
    timeLimitSeconds: 240,
    elapsedSeconds: 0,
    audioPositionSeconds: 0,
    activePartNumber: 1,
    audioCompleted: false,
    status: "IN_PROGRESS",
    parts: [
      {
        partNumber: 1,
        title: "Part 1: Booking",
        audioUrl: "/audio/p1.wav",
        durationSeconds: 60,
        transcriptSegments: [
          { id: "p1-s1", speaker: "Agent", text: "Check-in is 2:30 p.m.", startTime: 0, endTime: 10 },
        ],
        diagrams: [],
      },
      {
        partNumber: 2,
        title: "Part 2: Orientation",
        audioUrl: "/audio/p2.wav",
        durationSeconds: 60,
        transcriptSegments: [
          { id: "p2-s1", speaker: "Guide", text: "North-West Wing is Ceramics Studio.", startTime: 0, endTime: 12 },
        ],
        diagrams: [
          {
            id: "map-1",
            caption: "Floor Plan",
            imageDataUrl: "/images/listening/arts-centre-map.svg",
            hotspots: [{ questionNumber: 3, xPercent: 20, yPercent: 25, widthPercent: 18, label: "NW" }],
          },
        ],
      },
    ],
    questionGroups: [
      {
        groupId: "g1",
        partNumber: 1,
        questionType: "FORM_COMPLETION",
        startQuestion: 1,
        endQuestion: 1,
        instruction: "Complete the form.",
        wordLimitInstruction: "ONE WORD AND/OR A NUMBER",
        allowOptionReuse: false,
        sharedOptions: [],
        contentTemplate: "Check-in: {{1}}",
        flowChartSteps: [],
        questions: [{ questionNumber: 1, prompt: "Check-in", options: [], linkedQuestionNumbers: [] }],
      },
      {
        groupId: "g2",
        partNumber: 1,
        questionType: "MATCHING",
        startQuestion: 2,
        endQuestion: 2,
        instruction: "Match person to duty.",
        allowOptionReuse: false,
        sharedOptions: [
          { key: "A", text: "Photography" },
          { key: "B", text: "Lighting" },
        ],
        flowChartSteps: [],
        questions: [{ questionNumber: 2, prompt: "Clara", options: [], linkedQuestionNumbers: [] }],
      },
      {
        groupId: "g3",
        partNumber: 2,
        questionType: "MAP_PLAN_DIAGRAM_LABELLING",
        startQuestion: 3,
        endQuestion: 3,
        instruction: "Label the map.",
        diagramAssetId: "map-1",
        allowOptionReuse: false,
        sharedOptions: [{ key: "A", text: "Ceramics Studio" }],
        flowChartSteps: [],
        questions: [{ questionNumber: 3, prompt: "NW Wing", options: [], linkedQuestionNumbers: [] }],
      },
      {
        groupId: "g4",
        partNumber: 2,
        questionType: "FLOW_CHART_COMPLETION",
        startQuestion: 4,
        endQuestion: 4,
        instruction: "Complete the flow-chart.",
        allowOptionReuse: false,
        sharedOptions: [],
        flowChartSteps: [{ id: "st-1", title: "Step 1", content: "Collect water in {{4}}." }],
        questions: [{ questionNumber: 4, prompt: "Container", options: [], linkedQuestionNumbers: [] }],
      },
    ],
    userAnswers: {},
    reviewFlags: [],
    highlights: [],
    freeNotes: [],
    uiPreferences: {
      fontSize: "standard",
      contrastTheme: "black-on-white",
      splitRatio: 0.45,
      volume: 0.9,
      playbackRate: 1.0,
    },
    createdAt: "2026-12-20T00:00:00Z",
    ...overrides,
  };
}

describe("IDP Listening Exam Room & Upload Wizard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    HTMLMediaElement.prototype.play = vi.fn().mockResolvedValue(undefined);
    HTMLMediaElement.prototype.pause = vi.fn();
  });

  it("Mode 1 (EXAM) shows Headphone Gate, blocks full audio controls/transcript, and supports Notes drawer", async () => {
    vi.mocked(listeningService.getSession).mockResolvedValue(buildMockSession({ mode: "EXAM" }));
    render(<ListeningExamRoom sessionId="s-1" />);

    await waitFor(() => expect(screen.getByText(/Kiểm tra tai nghe/i)).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Tạm dừng audio" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Transcript/i })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Play" }));
    await waitFor(() => expect(screen.queryByText(/Kiểm tra tai nghe/i)).not.toBeInTheDocument());

    // Inspera bottom nav: Part 1 expanded, Part 2 collapsed as "0 of 2"
    expect(screen.getByText("0 of 2")).toBeInTheDocument();

    // Open Notes drawer & add a quick note
    fireEvent.click(screen.getByRole("button", { name: /Show notes/i }));
    const noteArea = screen.getByPlaceholderText(/Ghi chú nhanh/i);
    fireEvent.change(noteArea, { target: { value: "Check spelling of Bennett" } });
    fireEvent.click(screen.getByRole("button", { name: /Thêm ghi chú/i }));
    expect(screen.getByText("Check spelling of Bennett")).toBeInTheDocument();
  });

  it("Mode 2 (PRACTICE) exposes full audio controls, Transcript split-pane, click-to-place Matching, Map hotspots, and Flow-chart", async () => {
    vi.mocked(listeningService.getSession).mockResolvedValue(buildMockSession({ mode: "PRACTICE" }));
    render(<ListeningExamRoom sessionId="s-1" />);

    await waitFor(() => expect(screen.getByRole("button", { name: /Phát audio/i })).toBeInTheDocument());
    expect(screen.getByLabelText("Tốc độ phát")).toBeInTheDocument();

    // Toggle Transcript panel
    fireEvent.click(screen.getByRole("button", { name: /Transcript/i }));
    await waitFor(() => expect(screen.getByText(/Check-in is 2:30 p.m./i)).toBeInTheDocument());

    // Click chip -> click dropzone in Matching (pool depletes placed chip)
    fireEvent.click(screen.getByText("Photography"));
    fireEvent.click(screen.getByTestId("dropzone-2"));
    expect(screen.getByTestId("dropzone-2")).toHaveTextContent("A. Photography");

    // Switch to Part 2 -> Map overlay hotspot & Flow-chart step cards render
    fireEvent.click(screen.getByRole("button", { name: /Part 2/i }));
    await waitFor(() => expect(screen.getByTestId("dropzone-3")).toBeInTheDocument());
    expect(screen.getByText("Step 1")).toBeInTheDocument();
  });

  it("Post-submit shows Result Banner and locates audio/transcript evidence", async () => {
    vi.mocked(listeningService.getSession).mockResolvedValue(
      buildMockSession({
        status: "SUBMITTED",
        correctCount: 1,
        totalQuestions: 4,
        accuracyPercent: 25,
        estimatedBand: 4.0,
        gradingResult: {
          correctCount: 1,
          totalQuestions: 4,
          accuracyPercent: 25,
          estimatedBand: 4.0,
          questionResults: [
            {
              questionNumber: 1,
              questionType: "FORM_COMPLETION",
              userAnswer: "2.30",
              correctAnswer: "2:30",
              acceptableAnswers: [],
              correct: true,
              skipped: false,
              evidenceSegmentId: "p1-s1",
              evidenceTimestampSec: 0,
              evidenceQuote: "2:30 p.m.",
              explanationVn: "Giờ nhận phòng là 2:30 chiều.",
              aiGenerated: false,
            },
          ],
          typeBreakdown: [{ questionType: "FORM_COMPLETION", correctCount: 1, totalCount: 1, accuracyPercent: 100 }],
        },
      })
    );
    render(<ListeningExamRoom sessionId="s-1" />);

    await waitFor(() => expect(screen.getByText("Band 4.0")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: /Định vị dẫn chứng/i }));
    await waitFor(() => expect(screen.getByText("2:30 p.m.")).toBeInTheDocument());
  });

  it("Upload Wizard switches between single combined audio and 4 per-Part audio files", () => {
    render(<ListeningUploadWizard />);
    expect(screen.getByText(/Chọn file MP3 \/ WAV \/ M4A/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Tách riêng từng Part/i }));
    expect(screen.getByText("Chọn audio Part 1")).toBeInTheDocument();
    expect(screen.getByText("Chọn audio Part 4")).toBeInTheDocument();
  });

  it("renders question highlights as <mark> elements and removes them on click", async () => {
    vi.mocked(listeningService.getSession).mockResolvedValue(
      buildMockSession({
        mode: "PRACTICE",
        highlights: [
          {
            id: "hl-q1",
            targetType: "QUESTION",
            targetId: "g1:ins",
            startOffset: 0,
            endOffset: 8,
            quote: "Complete",
            color: "yellow",
            noteText: "Remember spelling",
          },
        ],
      })
    );
    render(<ListeningExamRoom sessionId="s-1" />);

    const mark = await waitFor(() => screen.getByText("Complete"));
    expect(mark.tagName).toBe("MARK");
    expect(mark).toHaveAttribute("title", "Ghi chú: Remember spelling (Click để xóa)");

    fireEvent.click(mark);
    await waitFor(() => {
      expect(screen.queryByText("Complete")).not.toBeInTheDocument();
      expect(screen.getByText("Complete the form.")).toBeInTheDocument();
    });
  });
});
