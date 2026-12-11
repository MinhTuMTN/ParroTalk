import axiosInstance from "@/lib/axios";
import type {
  PageResponse,
  ReadingAnswerSpecDto,
  ReadingCategoryCountDto,
  ReadingContextualLookupRequestDto,
  ReadingContextualLookupResponseDto,
  ReadingPracticeMode,
  ReadingSessionResponseDto,
  ReadingSessionSaveRequestPayload,
  ReadingSessionSummaryDto,
  ReadingStructureVerificationDto,
  ReadingTestDetailDto,
  ReadingTestSummaryDto,
  ReadingTestType,
  ReadingTestVisibility,
  ReadingTimerMode,
  ReadingPassageDto,
  ReadingQuestionGroupDto,
} from "../types/reading";

// Re-declare clean save request interface if needed without circular issues
interface ApiResponse<T> {
  code: number;
  message?: string;
  result: T;
}

const GUEST_TOKENS_STORAGE_KEY = "parrotalk_reading_guest_tokens";

function readGuestTokensMap(): Record<string, string> {
  if (typeof window === "undefined") return {};
  try {
    const raw = localStorage.getItem(GUEST_TOKENS_STORAGE_KEY);
    return raw ? (JSON.parse(raw) as Record<string, string>) : {};
  } catch {
    return {};
  }
}

export function saveReadingGuestToken(sessionId: string, token: string | null | undefined): void {
  if (typeof window === "undefined" || !token) return;
  try {
    const map = readGuestTokensMap();
    map[sessionId] = token;
    localStorage.setItem(GUEST_TOKENS_STORAGE_KEY, JSON.stringify(map));
  } catch {
    // Ignore storage quota errors
  }
}

export function getReadingGuestToken(sessionId: string): string | undefined {
  const map = readGuestTokensMap();
  return map[sessionId];
}

function guestHeader(sessionId: string): Record<string, string> {
  const token = getReadingGuestToken(sessionId);
  return token ? { "X-Reading-Guest-Token": token } : {};
}

export const readingService = {
  async listPublicTests(params?: {
    testType?: ReadingTestType;
    passageCount?: number;
    questionType?: string;
    category?: string;
    cefrLevel?: string;
    search?: string;
    page?: number;
    size?: number;
  }): Promise<PageResponse<ReadingTestSummaryDto>> {
    const res = await axiosInstance.get<ApiResponse<PageResponse<ReadingTestSummaryDto>>>(
      "/reading/tests",
      { params }
    );
    return res.data.result;
  },

  async listPublicCategories(testType?: ReadingTestType): Promise<ReadingCategoryCountDto[]> {
    const res = await axiosInstance.get<ApiResponse<ReadingCategoryCountDto[]>>(
      "/reading/categories",
      { params: testType ? { testType } : undefined }
    );
    return res.data.result ?? [];
  },

  async listMyTests(page = 0, size = 20): Promise<PageResponse<ReadingTestSummaryDto>> {
    const res = await axiosInstance.get<ApiResponse<PageResponse<ReadingTestSummaryDto>>>(
      "/reading/my-tests",
      { params: { page, size } }
    );
    return res.data.result;
  },

  async uploadFile(payload: {
    file: File;
    title?: string;
    testType?: ReadingTestType;
    rawAnswerKey?: string;
  }): Promise<ReadingStructureVerificationDto> {
    const formData = new FormData();
    formData.append("file", payload.file);
    if (payload.title?.trim()) formData.append("title", payload.title.trim());
    if (payload.testType) formData.append("testType", payload.testType);
    if (payload.rawAnswerKey?.trim()) formData.append("rawAnswerKey", payload.rawAnswerKey.trim());

    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      "/reading/upload",
      formData,
      { headers: { "Content-Type": "multipart/form-data" } }
    );
    return res.data.result;
  },

  async uploadPastedText(payload: {
    title?: string;
    testType?: ReadingTestType;
    rawText: string;
    rawAnswerKey?: string;
  }): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      "/reading/upload-text",
      payload
    );
    return res.data.result;
  },

  async getVerificationSummary(testId: string): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.get<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}/verification`
    );
    return res.data.result;
  },

  async getTestDetail(testId: string, includeAnswers = false): Promise<ReadingTestDetailDto> {
    const res = await axiosInstance.get<ApiResponse<ReadingTestDetailDto>>(
      `/reading/tests/${testId}`,
      { params: { includeAnswers } }
    );
    return res.data.result;
  },

  async updateTest(
    testId: string,
    payload: {
      title: string;
      description?: string | null;
      testType?: ReadingTestType;
      visibility?: ReadingTestVisibility;
      recommendedTimeMinutes?: number;
      passages: ReadingPassageDto[];
      questionGroups: ReadingQuestionGroupDto[];
      answerKey?: ReadingAnswerSpecDto[] | null;
    }
  ): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.put<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}`,
      payload
    );
    return res.data.result;
  },

  async confirmTest(testId: string): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}/confirm`
    );
    return res.data.result;
  },

  async deleteTest(testId: string): Promise<void> {
    await axiosInstance.delete(`/reading/tests/${testId}`);
  },

  async parseAnswers(testId: string, rawAnswerText: string): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}/parse-answers`,
      { rawAnswerText }
    );
    return res.data.result;
  },

  async generateAnswersWithAi(testId: string): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}/generate-answers`
    );
    return res.data.result;
  },

  async explainQuestion(testId: string, questionNumber: number): Promise<ReadingAnswerSpecDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingAnswerSpecDto>>(
      `/reading/tests/${testId}/explain-question`,
      { questionNumber }
    );
    return res.data.result;
  },

  async contextualLookup(
    payload: ReadingContextualLookupRequestDto
  ): Promise<ReadingContextualLookupResponseDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingContextualLookupResponseDto>>(
      "/reading/contextual-lookup",
      payload
    );
    return res.data.result;
  },

  async startSession(payload: {
    testId: string;
    mode: ReadingPracticeMode;
    timerMode?: ReadingTimerMode;
    customTimeMinutes?: number;
    selectedPassageNumbers?: number[];
  }): Promise<ReadingSessionResponseDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingSessionResponseDto>>(
      "/reading/sessions",
      payload
    );
    const result = res.data.result;
    if (result.guestToken) {
      saveReadingGuestToken(result.sessionId, result.guestToken);
    }
    return result;
  },

  async listMySessions(page = 0, size = 15): Promise<PageResponse<ReadingSessionSummaryDto>> {
    const res = await axiosInstance.get<ApiResponse<PageResponse<ReadingSessionSummaryDto>>>(
      "/reading/sessions",
      { params: { page, size } }
    );
    return res.data.result;
  },

  async listActiveSessions(): Promise<ReadingSessionSummaryDto[]> {
    const res = await axiosInstance.get<ApiResponse<ReadingSessionSummaryDto[]>>(
      "/reading/sessions/active"
    );
    return res.data.result ?? [];
  },

  async getSession(sessionId: string): Promise<ReadingSessionResponseDto> {
    const res = await axiosInstance.get<ApiResponse<ReadingSessionResponseDto>>(
      `/reading/sessions/${sessionId}`,
      { headers: guestHeader(sessionId) }
    );
    return res.data.result;
  },

  async saveSessionProgress(
    sessionId: string,
    payload: ReadingSessionSaveRequestPayload
  ): Promise<ReadingSessionResponseDto> {
    const res = await axiosInstance.patch<ApiResponse<ReadingSessionResponseDto>>(
      `/reading/sessions/${sessionId}`,
      payload,
      { headers: guestHeader(sessionId) }
    );
    return res.data.result;
  },

  async submitSession(
    sessionId: string,
    finalState?: ReadingSessionSaveRequestPayload
  ): Promise<ReadingSessionResponseDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingSessionResponseDto>>(
      `/reading/sessions/${sessionId}/submit`,
      finalState ?? {},
      { headers: guestHeader(sessionId) }
    );
    return res.data.result;
  },
};
