import axiosInstance from "@/lib/axios";
import type {
  IeltsAnalytics,
  IeltsChartUploadResponse,
  IeltsModule,
  IeltsPracticeMode,
  IeltsPrompt,
  IeltsPromptCoaching,
  IeltsPromptCreatePayload,
  IeltsPromptSource,
  IeltsQuestionType,
  IeltsSubmissionDetail,
  IeltsSubmissionStatus,
  IeltsSubmissionSummary,
  IeltsTaskType,
  IeltsTestMode,
  IeltsTestResponse,
  PageResponse,
} from "../types";

export const ieltsWritingService = {
  async listPrompts(params: {
    source?: IeltsPromptSource;
    module?: IeltsModule;
    taskType?: IeltsTaskType;
    questionType?: IeltsQuestionType;
    search?: string;
    page?: number;
    size?: number;
  }): Promise<PageResponse<IeltsPrompt>> {
    const res = await axiosInstance.get("/ielts-writing/prompts", { params });
    return res.data.result;
  },

  async getPrompt(promptId: string): Promise<IeltsPrompt> {
    const res = await axiosInstance.get(`/ielts-writing/prompts/${promptId}`);
    return res.data.result;
  },

  async createCustomPrompt(payload: IeltsPromptCreatePayload): Promise<IeltsPrompt> {
    const res = await axiosInstance.post("/ielts-writing/prompts/custom", payload);
    return res.data.result;
  },

  async uploadChartImage(file: File, promptText?: string): Promise<IeltsChartUploadResponse> {
    const form = new FormData();
    form.append("file", file);
    if (promptText?.trim()) {
      form.append("promptText", promptText.trim());
    }
    const res = await axiosInstance.post("/ielts-writing/prompts/upload-chart", form, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    return res.data.result;
  },

  async getCoaching(promptId: string, lang?: string): Promise<IeltsPromptCoaching> {
    const res = await axiosInstance.post(
      `/ielts-writing/prompts/${promptId}/coaching`,
      null,
      { params: lang ? { lang } : undefined }
    );
    return res.data.result;
  },

  async startTest(payload: {
    module: IeltsModule;
    testMode: IeltsTestMode;
    practiceMode: IeltsPracticeMode;
    promptId?: string;
    task1PromptId?: string;
    task2PromptId?: string;
    feedbackLanguage?: string;
  }): Promise<IeltsTestResponse> {
    const res = await axiosInstance.post("/ielts-writing/tests", payload);
    return res.data.result;
  },

  async getTest(testId: string): Promise<IeltsTestResponse> {
    const res = await axiosInstance.get(`/ielts-writing/tests/${testId}`);
    return res.data.result;
  },

  async completeFullTest(
    testId: string,
    payload: {
      task1EssayText: string;
      task1TimeSpentSeconds?: number;
      task2EssayText: string;
      task2TimeSpentSeconds?: number;
      testElapsedSeconds?: number;
      feedbackLanguage?: string;
    }
  ): Promise<IeltsTestResponse> {
    const res = await axiosInstance.post(`/ielts-writing/tests/${testId}/complete`, payload);
    return res.data.result;
  },

  async saveDraft(
    submissionId: string,
    payload: {
      essayText: string;
      timeSpentSeconds?: number;
      testElapsedSeconds?: number;
    }
  ): Promise<IeltsSubmissionDetail> {
    const res = await axiosInstance.put(`/ielts-writing/submissions/${submissionId}/draft`, payload);
    return res.data.result;
  },

  async gradeSubmission(
    submissionId: string,
    payload?: {
      essayText?: string;
      timeSpentSeconds?: number;
      feedbackLanguage?: string;
    }
  ): Promise<IeltsSubmissionDetail> {
    const res = await axiosInstance.post(`/ielts-writing/submissions/${submissionId}/grade`, payload ?? {});
    return res.data.result;
  },

  async reviseSubmission(submissionId: string): Promise<IeltsSubmissionDetail> {
    const res = await axiosInstance.post(`/ielts-writing/submissions/${submissionId}/revise`);
    return res.data.result;
  },

  async listSubmissions(params?: {
    module?: IeltsModule;
    taskType?: IeltsTaskType;
    status?: IeltsSubmissionStatus;
    page?: number;
    size?: number;
  }): Promise<PageResponse<IeltsSubmissionSummary>> {
    const res = await axiosInstance.get("/ielts-writing/submissions", { params });
    return res.data.result;
  },

  async getSubmissionDetail(submissionId: string): Promise<IeltsSubmissionDetail> {
    const res = await axiosInstance.get(`/ielts-writing/submissions/${submissionId}`);
    return res.data.result;
  },

  async getAnalytics(): Promise<IeltsAnalytics> {
    const res = await axiosInstance.get("/ielts-writing/analytics");
    return res.data.result;
  },
};

export const adminIeltsPromptService = {
  async listPrompts(params?: {
    module?: IeltsModule;
    taskType?: IeltsTaskType;
    questionType?: IeltsQuestionType;
    published?: boolean;
    search?: string;
    page?: number;
    size?: number;
  }): Promise<PageResponse<IeltsPrompt>> {
    const res = await axiosInstance.get("/admin/ielts-writing/prompts", { params });
    return res.data.result;
  },

  async createPrompt(payload: IeltsPromptCreatePayload): Promise<IeltsPrompt> {
    const res = await axiosInstance.post("/admin/ielts-writing/prompts", payload);
    return res.data.result;
  },

  async updatePrompt(id: string, payload: Partial<IeltsPromptCreatePayload>): Promise<IeltsPrompt> {
    const res = await axiosInstance.put(`/admin/ielts-writing/prompts/${id}`, payload);
    return res.data.result;
  },

  async togglePublish(id: string, published: boolean): Promise<IeltsPrompt> {
    const res = await axiosInstance.patch(`/admin/ielts-writing/prompts/${id}/publish`, { published });
    return res.data.result;
  },

  async deletePrompt(id: string): Promise<void> {
    await axiosInstance.delete(`/admin/ielts-writing/prompts/${id}`);
  },

  async uploadChartImage(file: File, promptText?: string): Promise<IeltsChartUploadResponse> {
    const form = new FormData();
    form.append("file", file);
    if (promptText?.trim()) {
      form.append("promptText", promptText.trim());
    }
    const res = await axiosInstance.post("/admin/ielts-writing/prompts/upload-chart", form, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    return res.data.result;
  },
};
