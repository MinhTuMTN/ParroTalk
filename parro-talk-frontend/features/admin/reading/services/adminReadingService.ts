import axiosInstance from "@/lib/axios";
import type {
  PageResponse,
  ReadingSessionStatus,
  ReadingStructureVerificationDto,
  ReadingTestDetailDto,
  ReadingTestStatus,
  ReadingTestVisibility,
} from "@/features/reading/types/reading";
import type {
  AdminReadingBulkActionRequest,
  AdminReadingBulkActionResponse,
  AdminReadingPasteUploadPayload,
  AdminReadingSessionDto,
  AdminReadingStatsDto,
  AdminReadingTestListParams,
  AdminReadingTestSummaryDto,
  AdminReadingTestUpdatePayload,
  AdminReadingUploadFilePayload,
} from "../types";

interface ApiResponse<T> {
  code?: number;
  success?: boolean;
  message?: string;
  result: T;
}

function cleanParams<T extends Record<string, unknown>>(params?: T): Record<string, unknown> | undefined {
  if (!params) return undefined;
  const cleaned: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      cleaned[key] = value;
    }
  }
  return cleaned;
}

export const adminReadingService = {
  async getStats(): Promise<AdminReadingStatsDto> {
    const res = await axiosInstance.get<ApiResponse<AdminReadingStatsDto>>("/admin/reading/stats");
    return res.data.result;
  },

  async listTests(
    params?: AdminReadingTestListParams
  ): Promise<PageResponse<AdminReadingTestSummaryDto>> {
    const res = await axiosInstance.get<ApiResponse<PageResponse<AdminReadingTestSummaryDto>>>(
      "/admin/reading/tests",
      { params: cleanParams(params as Record<string, unknown>) }
    );
    return res.data.result;
  },

  async listCategories(): Promise<string[]> {
    const res = await axiosInstance.get<ApiResponse<string[]>>("/admin/reading/categories");
    return res.data.result ?? [];
  },

  async uploadFile(
    payload: AdminReadingUploadFilePayload
  ): Promise<ReadingStructureVerificationDto> {
    const formData = new FormData();
    formData.append("file", payload.file);
    if (payload.title?.trim()) formData.append("title", payload.title.trim());
    if (payload.testType) formData.append("testType", payload.testType);
    if (payload.category?.trim()) formData.append("category", payload.category.trim());
    if (payload.cefrLevel?.trim()) formData.append("cefrLevel", payload.cefrLevel.trim());
    if (payload.visibility) formData.append("visibility", payload.visibility);
    if (payload.rawAnswerKey?.trim()) {
      formData.append("rawAnswerKey", payload.rawAnswerKey.trim());
    }

    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      "/admin/reading/tests/upload",
      formData,
      {
        headers: { "Content-Type": "multipart/form-data" },
        timeout: 180000,
      }
    );
    return res.data.result;
  },

  async uploadPastedText(
    payload: AdminReadingPasteUploadPayload
  ): Promise<ReadingStructureVerificationDto> {
    const body: AdminReadingPasteUploadPayload = {
      rawText: payload.rawText,
      visibility: payload.visibility ?? "PUBLIC",
      ...(payload.title?.trim() ? { title: payload.title.trim() } : {}),
      ...(payload.testType ? { testType: payload.testType } : {}),
      ...(payload.category?.trim() ? { category: payload.category.trim() } : {}),
      ...(payload.cefrLevel?.trim() ? { cefrLevel: payload.cefrLevel.trim() } : {}),
      ...(payload.rawAnswerKey?.trim() ? { rawAnswerKey: payload.rawAnswerKey.trim() } : {}),
    };

    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      "/admin/reading/tests/upload-text",
      body,
      { timeout: 180000 }
    );
    return res.data.result;
  },

  async getTestDetail(testId: string): Promise<ReadingTestDetailDto> {
    const res = await axiosInstance.get<ApiResponse<ReadingTestDetailDto>>(
      `/admin/reading/tests/${testId}`
    );
    return res.data.result;
  },

  async updateTest(
    testId: string,
    payload: AdminReadingTestUpdatePayload
  ): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.put<ApiResponse<ReadingStructureVerificationDto>>(
      `/admin/reading/tests/${testId}`,
      payload
    );
    return res.data.result;
  },

  async updateVisibility(
    testId: string,
    visibility: ReadingTestVisibility
  ): Promise<AdminReadingTestSummaryDto> {
    const res = await axiosInstance.patch<ApiResponse<AdminReadingTestSummaryDto>>(
      `/admin/reading/tests/${testId}/visibility`,
      { visibility }
    );
    return res.data.result;
  },

  async updateStatus(
    testId: string,
    status: ReadingTestStatus
  ): Promise<AdminReadingTestSummaryDto> {
    const res = await axiosInstance.patch<ApiResponse<AdminReadingTestSummaryDto>>(
      `/admin/reading/tests/${testId}/status`,
      { status }
    );
    return res.data.result;
  },

  async bulkAction(
    payload: AdminReadingBulkActionRequest
  ): Promise<AdminReadingBulkActionResponse> {
    const res = await axiosInstance.post<ApiResponse<AdminReadingBulkActionResponse>>(
      "/admin/reading/tests/bulk-action",
      payload
    );
    return res.data.result;
  },

  async deleteTest(testId: string): Promise<void> {
    await axiosInstance.delete(`/admin/reading/tests/${testId}`);
  },

  async listTestSessions(
    testId: string,
    params?: {
      status?: ReadingSessionStatus | "";
      page?: number;
      size?: number;
    }
  ): Promise<PageResponse<AdminReadingSessionDto>> {
    const res = await axiosInstance.get<ApiResponse<PageResponse<AdminReadingSessionDto>>>(
      `/admin/reading/tests/${testId}/sessions`,
      { params: cleanParams(params as Record<string, unknown>) }
    );
    return res.data.result;
  },

  async deleteSession(sessionId: string): Promise<void> {
    await axiosInstance.delete(`/admin/reading/sessions/${sessionId}`);
  },

  async parseAnswers(
    testId: string,
    rawAnswerText: string
  ): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}/parse-answers`,
      { rawAnswerText },
      { timeout: 120000 }
    );
    return res.data.result;
  },

  async generateAnswersWithAi(testId: string): Promise<ReadingStructureVerificationDto> {
    const res = await axiosInstance.post<ApiResponse<ReadingStructureVerificationDto>>(
      `/reading/tests/${testId}/generate-answers`,
      {},
      { timeout: 180000 }
    );
    return res.data.result;
  },
};
