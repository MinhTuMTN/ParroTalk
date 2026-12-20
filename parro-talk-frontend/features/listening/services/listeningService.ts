import api from "@/lib/axios";
import type { ApiResponse } from "@/types/api";
import type {
  ListeningAnswerSpecDto,
  ListeningAudioMode,
  ListeningCategoryCountDto,
  ListeningContextualLookupResponseDto,
  ListeningDiagramAssetDto,
  ListeningPartDto,
  ListeningPracticeMode,
  ListeningQuestionGroupDto,
  ListeningSessionResponseDto,
  ListeningSessionSavePayload,
  ListeningSessionSummaryDto,
  ListeningStructureVerificationDto,
  ListeningTestDetailDto,
  ListeningTestSummaryDto,
  ListeningTimerMode,
  PageResponse,
} from "../types/listening";

export const listeningService = {
  async listPublicTests(params: {
    search?: string;
    category?: string;
    cefrLevel?: string;
    partCount?: number;
    questionType?: string;
    page?: number;
    size?: number;
  }): Promise<PageResponse<ListeningTestSummaryDto>> {
    const res = await api.get<ApiResponse<PageResponse<ListeningTestSummaryDto>>>(
      "/listening/tests",
      { params }
    );
    return res.data.result;
  },

  async listPublicCategories(): Promise<ListeningCategoryCountDto[]> {
    const res = await api.get<ApiResponse<ListeningCategoryCountDto[]>>(
      "/listening/categories"
    );
    return res.data.result ?? [];
  },

  async listMyTests(page = 0, size = 12): Promise<PageResponse<ListeningTestSummaryDto>> {
    const res = await api.get<ApiResponse<PageResponse<ListeningTestSummaryDto>>>(
      "/listening/my-tests",
      { params: { page, size } }
    );
    return res.data.result;
  },

  async uploadFiles(payload: {
    questionFile?: File | null;
    rawQuestionText?: string;
    combinedAudioFile?: File | null;
    audioUrl?: string;
    partAudioFiles?: (File | null)[];
    partAudioUrls?: string[];
    title?: string;
    audioMode?: ListeningAudioMode;
    audioDurationSeconds?: number;
    rawTranscript?: string;
    rawAnswerKey?: string;
    autoTranscribe?: boolean;
  }): Promise<ListeningStructureVerificationDto> {
    const formData = new FormData();
    if (payload.questionFile) formData.append("questionFile", payload.questionFile);
    if (payload.rawQuestionText?.trim()) formData.append("rawQuestionText", payload.rawQuestionText);
    if (payload.combinedAudioFile) formData.append("combinedAudioFile", payload.combinedAudioFile);
    if (payload.audioUrl?.trim()) formData.append("audioUrl", payload.audioUrl.trim());
    if (payload.partAudioFiles) {
      payload.partAudioFiles.forEach((f, idx) => {
        if (f) {
          formData.append("partAudioFiles", f);
          formData.append("partAudioIndices", String(idx + 1));
        }
      });
    }
    if (payload.partAudioUrls) {
      payload.partAudioUrls.forEach((u) => {
        formData.append("partAudioUrls", u.trim());
      });
    }
    if (payload.title?.trim()) formData.append("title", payload.title.trim());
    if (payload.audioMode) formData.append("audioMode", payload.audioMode);
    if (typeof payload.audioDurationSeconds === "number" && payload.audioDurationSeconds > 0) {
      formData.append("audioDurationSeconds", String(payload.audioDurationSeconds));
    }
    if (payload.rawTranscript?.trim()) formData.append("rawTranscript", payload.rawTranscript);
    if (payload.rawAnswerKey?.trim()) formData.append("rawAnswerKey", payload.rawAnswerKey);
    if (payload.autoTranscribe) formData.append("autoTranscribe", "true");

    const res = await api.post<ApiResponse<ListeningStructureVerificationDto>>(
      "/listening/upload",
      formData,
      { headers: { "Content-Type": "multipart/form-data" } }
    );
    return res.data.result;
  },

  async uploadPastedText(payload: {
    title?: string;
    audioMode?: ListeningAudioMode;
    audioUrl?: string;
    partAudioUrls?: string[];
    audioDurationSeconds?: number;
    rawText: string;
    rawTranscript?: string;
    rawAnswerKey?: string;
    autoTranscribe?: boolean;
  }): Promise<ListeningStructureVerificationDto> {
    const res = await api.post<ApiResponse<ListeningStructureVerificationDto>>(
      "/listening/upload-text",
      payload
    );
    return res.data.result;
  },

  async triggerTranscription(testId: string): Promise<ListeningStructureVerificationDto> {
    const res = await api.post<ApiResponse<ListeningStructureVerificationDto>>(
      `/listening/tests/${testId}/transcribe`
    );
    return res.data.result;
  },

  async uploadDiagramImage(
    testId: string,
    partNumber: number,
    file: File,
    caption?: string
  ): Promise<ListeningDiagramAssetDto> {
    const formData = new FormData();
    formData.append("partNumber", String(partNumber));
    if (caption) formData.append("caption", caption);
    formData.append("file", file);
    const res = await api.post<ApiResponse<ListeningDiagramAssetDto>>(
      `/listening/tests/${testId}/upload-diagram`,
      formData,
      { headers: { "Content-Type": "multipart/form-data" } }
    );
    return res.data.result;
  },

  async getVerificationSummary(testId: string): Promise<ListeningStructureVerificationDto> {
    const res = await api.get<ApiResponse<ListeningStructureVerificationDto>>(
      `/listening/tests/${testId}/verification`
    );
    return res.data.result;
  },

  async getTestDetail(
    testId: string,
    includeAnswers = false
  ): Promise<ListeningTestDetailDto> {
    const res = await api.get<ApiResponse<ListeningTestDetailDto>>(
      `/listening/tests/${testId}`,
      { params: { includeAnswers } }
    );
    return res.data.result;
  },

  async updateTest(
    testId: string,
    payload: {
      title?: string;
      audioMode?: ListeningAudioMode;
      audioUrl?: string;
      audioDurationSeconds?: number;
      category?: string;
      cefrLevel?: string;
      parts?: ListeningPartDto[];
      questionGroups?: ListeningQuestionGroupDto[];
      answerKey?: ListeningAnswerSpecDto[];
    }
  ): Promise<ListeningStructureVerificationDto> {
    const res = await api.put<ApiResponse<ListeningStructureVerificationDto>>(
      `/listening/tests/${testId}`,
      payload
    );
    return res.data.result;
  },

  async confirmTest(testId: string): Promise<ListeningStructureVerificationDto> {
    const res = await api.post<ApiResponse<ListeningStructureVerificationDto>>(
      `/listening/tests/${testId}/confirm`
    );
    return res.data.result;
  },

  async deleteTest(testId: string): Promise<void> {
    await api.delete(`/listening/tests/${testId}`);
  },

  async parseAnswers(
    testId: string,
    rawAnswerKey: string
  ): Promise<ListeningStructureVerificationDto> {
    const res = await api.post<ApiResponse<ListeningStructureVerificationDto>>(
      `/listening/tests/${testId}/parse-answers`,
      { rawAnswerKey }
    );
    return res.data.result;
  },

  async generateAnswers(testId: string): Promise<ListeningStructureVerificationDto> {
    const res = await api.post<ApiResponse<ListeningStructureVerificationDto>>(
      `/listening/tests/${testId}/generate-answers`
    );
    return res.data.result;
  },

  async explainQuestion(
    testId: string,
    questionNumber: number
  ): Promise<ListeningAnswerSpecDto> {
    const res = await api.post<ApiResponse<ListeningAnswerSpecDto>>(
      `/listening/tests/${testId}/explain-question`,
      { questionNumber }
    );
    return res.data.result;
  },

  async contextualLookup(payload: {
    selectionText: string;
    contextSentence?: string;
    partTitle?: string;
  }): Promise<ListeningContextualLookupResponseDto> {
    const res = await api.post<ApiResponse<ListeningContextualLookupResponseDto>>(
      "/listening/contextual-lookup",
      payload
    );
    return res.data.result;
  },

  async startSession(payload: {
    testId: string;
    mode: ListeningPracticeMode;
    timerMode?: ListeningTimerMode;
    customTimeMinutes?: number;
    selectedPartNumbers?: number[];
  }): Promise<ListeningSessionResponseDto> {
    const res = await api.post<ApiResponse<ListeningSessionResponseDto>>(
      "/listening/sessions",
      payload
    );
    return res.data.result;
  },

  async listMySessions(page = 0, size = 10): Promise<PageResponse<ListeningSessionSummaryDto>> {
    const res = await api.get<ApiResponse<PageResponse<ListeningSessionSummaryDto>>>(
      "/listening/sessions",
      { params: { page, size } }
    );
    return res.data.result;
  },

  async listActiveSessions(): Promise<ListeningSessionSummaryDto[]> {
    const res = await api.get<ApiResponse<ListeningSessionSummaryDto[]>>(
      "/listening/sessions/active"
    );
    return res.data.result ?? [];
  },

  async getSession(sessionId: string): Promise<ListeningSessionResponseDto> {
    const res = await api.get<ApiResponse<ListeningSessionResponseDto>>(
      `/listening/sessions/${sessionId}`
    );
    return res.data.result;
  },

  async saveSessionProgress(
    sessionId: string,
    payload: ListeningSessionSavePayload
  ): Promise<ListeningSessionResponseDto> {
    const res = await api.patch<ApiResponse<ListeningSessionResponseDto>>(
      `/listening/sessions/${sessionId}`,
      payload
    );
    return res.data.result;
  },

  async submitSession(
    sessionId: string,
    finalState?: ListeningSessionSavePayload
  ): Promise<ListeningSessionResponseDto> {
    const res = await api.post<ApiResponse<ListeningSessionResponseDto>>(
      `/listening/sessions/${sessionId}/submit`,
      finalState ?? {}
    );
    return res.data.result;
  },
};
