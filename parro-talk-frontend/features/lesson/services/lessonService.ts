import axiosInstance from "@/lib/axios";
import {
  LessonStatus,
  type Lesson as AdminLesson,
  type Segment,
  type SegmentTranslation,
  type TranslationSummary,
} from "@/features/lesson/types/lesson";

export interface Category {
  id: string;
  name: string;
}

export interface Lesson {
  id: string;
  status: "PENDING" | "PROCESSING" | "DONE" | "FAILED";
  progress: number;
  currentStep: string;
  fileUrl: string;
  url: string;
  createdAt: string;
  mediaType?: string;
  title?: string;
  content?: string;
  thumbnail?: string;
  thumbnailUrl?: string;
  duration?: number;
  categories?: Category[];
  segments?: Sentence[];
  translationSummary?: TranslationSummary;
}

export type DictationMode = "EASY" | "MEDIUM" | "HARD" | "FULL";

export interface BlankSlot {
  wordIndex: number;
  acceptableAnswers?: string[];
}

export interface BlankAnswerItem {
  wordIndex: number;
  answer: string;
}

export interface BlankResultItem {
  wordIndex: number;
  correct: boolean;
  expectedAnswer?: string | null;
}

export interface DraftSegmentResponse {
  segmentId: string;
  userAnswer: string;
  correct: boolean;
  score: number;
  replayCount: number;
  hintCount: number;
  updatedAt?: string;
  blankResults?: BlankResultItem[];
  accuracy?: number | null;
}

export interface LessonProgressResponse {
  userId: string;
  lessonId: string;
  mode?: DictationMode;
  currentSegmentId: string;
  lastPositionSeconds: number;
  lastProgress: number;
  updatedAt: string;
  draftSegments: DraftSegmentResponse[];
}

export interface Sentence {
  id?: string | number;
  start: number;
  end: number;
  text: string;
  difficulty?: "SHORT" | "MEDIUM" | "LONG";
  translation?: SegmentTranslation | null;
  wordCount?: number;
  suitableForBlanks?: boolean;
  blanks?: Partial<Record<DictationMode, BlankSlot[]>>;
}

export interface SegmentResultRequest {
  segmentId: string | number;
  hintWords: number;
  replayCount: number;
  attempts: number;
  userAnswer: string;
}

export interface SubmitLessonRequest {
  segmentResults: SegmentResultRequest[];
  isFinished: boolean;
}

export interface SubmitLessonResponse {
  score: number;
  passed: boolean;
}

export interface UserProfileResponse {
  id: string;
  fullName: string;
  email: string;
  totalLessonsCompleted: number;
  totalScore: number;
  avgScore: number;
  currentStreak: number;
  longestStreak: number;
  activeDays: string[];
}

type BackendSegment = {
  id: string;
  text: string;
  start: number;
  end: number;
  translation?: SegmentTranslation | null;
};

type BackendCategory = {
  id: string;
  name: string;
};

type BackendLesson = {
  id: string;
  title: string;
  fileUrl?: string | null;
  source?: string | null;
  thumbnailUrl?: string | null;
  mediaType?: string | null;
  sourceType?: string | null;
  status?: "PENDING" | "PROCESSING" | "DONE" | "FAILED";
  progress?: number | null;
  totalSegments?: number | null;
  duration?: number | null;
  visibilityStatus?: LessonStatus | null;
  categories?: BackendCategory[];
  tags?: BackendCategory[];
  segments?: BackendSegment[];
  translationSummary?: TranslationSummary;
  createdAt: string;
  updatedAt: string;
};

import type { ApiResponse } from "@/types/api";

export interface LessonWithProgressDTO {
  id: string;
  title: string;
  progress: number;
  thumbnailUrl?: string | null;
  url?: string | null;
  duration?: number | null;
}

export type LibrarySectionType =
  | "IN_PROGRESS"
  | "CATEGORY"
  | "PROGRAM";

export interface LibrarySectionDTO {
  id: string;
  title: string;
  type: LibrarySectionType | string;
  categoryId?: string | null;
  categoryName?: string | null;
  categorySlug?: string | null;
  program?: string | null;
  items: LessonWithProgressDTO[];
}

export interface CategoryLessonsParams {
  page?: number;
  size?: number;
  program?: string;
  source?: string;
  sort?: string;
}

export interface SearchLessonsParams {
  q?: string;
  category?: string;
  program?: string;
  source?: string;
  sort?: string;
  page?: number;
  size?: number;
}

export type PageResponse<T> = {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type LessonListParams = {
  search?: string;
  status?: LessonStatus | "all";
  categoryId?: string;
  page?: number;
  limit?: number;
};

export type LessonListResult = {
  lessons: AdminLesson[];
  page: number;
  limit: number;
  totalItems: number;
  totalPages: number;
};

const toLessonStatus = (status: LessonStatus): LessonStatus => status;

const toBackendStatus = (status: LessonStatus): LessonStatus => status;

const mapSegment = (segment: BackendSegment): Segment => ({
  id: segment.id,
  text: segment.text,
  startTime: segment.start,
  endTime: segment.end,
  translation: segment.translation ?? null,
});

const mapLesson = (lesson: BackendLesson): AdminLesson => ({
  id: lesson.id,
  title: lesson.title,
  source: lesson.source ?? lesson.fileUrl ?? "",
  duration: lesson.duration ?? 0,
  status: lesson.visibilityStatus
    ? toLessonStatus(lesson.visibilityStatus)
    : LessonStatus.HIDDEN,
  thumbnailUrl: lesson.thumbnailUrl ?? null,
  mediaType: lesson.mediaType ?? undefined,
  sourceType: lesson.sourceType ?? undefined,
  processingStatus: lesson.status ?? undefined,
  progress: lesson.progress ?? undefined,
  totalSegments: lesson.totalSegments ?? undefined,
  categories: lesson.categories ?? [],
  tags: lesson.tags ?? [],
  createdAt: lesson.createdAt,
  updatedAt: lesson.updatedAt,
  segments: (lesson.segments ?? []).map(mapSegment),
  translationSummary: lesson.translationSummary,
});

const mapSegmentsPayload = (segments: Segment[]) => ({
  segments: segments.map((segment, index) => ({
    id: segment.id.startsWith("seg-") ? null : segment.id,
    text: segment.text,
    startTime: segment.startTime,
    endTime: segment.endTime,
    order: index,
  })),
});

export interface FeaturedLesson {
  id: string;
  title: string;
  duration?: number;
  thumbnailUrl?: string;
  fileUrl?: string;
  categories?: string[];
  mediaType?: string;
}

export const lessonService = {
  async getFeaturedLessons() {
    const response =
      await axiosInstance.get<FeaturedLesson[]>(`/lessons/featured`);
    return response.data;
  },

  async getMyLessons(page = 0, size = 10, query?: string) {
    let url = `/lessons/mine?page=${page}&size=${size}`;
    if (query) url += `&query=${encodeURIComponent(query)}`;
    const response = await axiosInstance.get<PageResponse<Lesson>>(url);

    return response.data;
  },

  async getLessonById(lessonId: string) {
    const response = await axiosInstance.get<Lesson>(`/lessons/${lessonId}`);
    return response.data;
  },

  async getCategories(query?: string, page = 0, size = 10) {
    let url = `/categories?page=${page}&size=${size}`;
    if (query) url += `&query=${encodeURIComponent(query)}`;
    const response = await axiosInstance.get<PageResponse<Category>>(url);
    return response.data;
  },

  async createCategory(name: string) {
    const response = await axiosInstance.post<Category>("/categories", {
      name,
    });
    return response.data;
  },

  async getUserProfile() {
    const response =
      await axiosInstance.get<UserProfileResponse>("/users/profile");
    return response.data;
  },

  async getLessonProgress(lessonId: string, mode?: DictationMode) {
    const response = await axiosInstance.get<LessonProgressResponse>(
      `/lessons/${lessonId}/progress`,
      {
        params: mode ? { mode } : undefined,
      },
    );
    return response.data;
  },

  async submitAnswer(
    lessonId: string,
    segmentId: string | number,
    userAnswer: string,
    studySecondsDelta = 0,
    options?: {
      mode?: DictationMode;
      blankAnswers?: BlankAnswerItem[];
    },
  ) {
    const response = await axiosInstance.post<DraftSegmentResponse>(
      `/lessons/${lessonId}/answer`,
      {
        segmentId,
        userAnswer,
        studySecondsDelta,
        ...(options?.mode ? { mode: options.mode } : {}),
        ...(options?.blankAnswers ? { blankAnswers: options.blankAnswers } : {}),
      },
    );
    return response.data;
  },

  async incrementReplay(
    lessonId: string,
    segmentId: string | number,
    mode?: DictationMode,
  ) {
    await axiosInstance.post(
      `/lessons/${lessonId}/segments/${segmentId}/replay`,
      undefined,
      {
        params: mode ? { mode } : undefined,
      },
    );
  },

  async incrementHint(
    lessonId: string,
    segmentId: string | number,
    mode?: DictationMode,
  ) {
    await axiosInstance.post(
      `/lessons/${lessonId}/segments/${segmentId}/hint`,
      undefined,
      {
        params: mode ? { mode } : undefined,
      },
    );
  },

  async finalLessonSubmit(lessonId: string, mode?: DictationMode) {
    const response = await axiosInstance.post<SubmitLessonResponse>(
      `/lessons/${lessonId}/submit-lesson`,
      undefined,
      {
        params: mode ? { mode } : undefined,
      },
    );
    return response.data;
  },

  async resetProgress(lessonId: string, mode?: DictationMode) {
    await axiosInstance.get(`/lessons/${lessonId}/progress/reset`, {
      params: mode ? { mode } : undefined,
    });
  },

  async retryLesson(lessonId: string) {
    const response = await axiosInstance.get<{
      lessonId: string;
      message: string;
    }>(`/audio/retry/${lessonId}`);
    return response.data;
  },

  async uploadAudio(
    file: File,
    title: string,
    onProgress?: (progress: number) => void,
  ) {
    const formData = new FormData();
    formData.append("file", file);
    formData.append("title", title);
    const response = await axiosInstance.post<{
      lessonId: string;
      message: string;
    }>("/audio/upload", formData, {
      headers: {
        "Content-Type": "multipart/form-data",
      },
      onUploadProgress: (progressEvent) => {
        if (onProgress && progressEvent.total) {
          const progress = Math.round(
            (progressEvent.loaded * 100) / progressEvent.total,
          );
          onProgress(progress);
        }
      },
    });
    return response.data;
  },

  async processYoutube(url: string, title: string) {
    const response = await axiosInstance.post<{
      lessonId: string;
      message: string;
    }>("/audio/youtube", { url, title });
    return response.data;
  },

  async getLessons(params: LessonListParams = {}): Promise<LessonListResult> {
    const response = await axiosInstance.get<
      PageResponse<BackendLesson> | { result?: PageResponse<BackendLesson> }
    >("/admin/lessons", {
      params: {
        search: params.search?.trim() || undefined,
        status:
          params.status && params.status !== "all"
            ? toBackendStatus(params.status)
            : undefined,
        categoryId:
          params.categoryId && params.categoryId !== "all"
            ? params.categoryId
            : undefined,
        page: params.page ?? 0,
        limit: params.limit ?? 10,
      },
    });

    const pageData =
      (response.data as { result?: PageResponse<BackendLesson> })?.result ??
      (response.data as PageResponse<BackendLesson>);

    return {
      lessons: (pageData?.content ?? []).map(mapLesson),
      page: pageData?.page ?? 0,
      limit: pageData?.size ?? params.limit ?? 10,
      totalItems: pageData?.totalElements ?? 0,
      totalPages: pageData?.totalPages ?? 0,
    };
  },

  async getAdminLessonById(id: string): Promise<AdminLesson> {
    const response = await axiosInstance.get<BackendLesson>(
      `/admin/lessons/${id}`,
    );
    return mapLesson(response.data);
  },

  async generateAdminTranslations(id: string) {
    const response = await axiosInstance.post<TranslationSummary>(
      `/admin/lessons/${id}/translations/generate`,
    );
    return response.data;
  },

  async generateAdminSegmentTranslation(id: string, segmentId: string) {
    const response = await axiosInstance.post<SegmentTranslation>(
      `/admin/lessons/${id}/segments/${segmentId}/translation/generate`,
    );
    return response.data;
  },

  async updateLesson(
    id: string,
    data: Pick<AdminLesson, "title" | "source" | "status"> & {
      categoryIds?: string[];
    },
  ): Promise<AdminLesson> {
    const response = await axiosInstance.put<BackendLesson>(
      `/admin/lessons/${id}`,
      {
        title: data.title,
        source: data.source,
        status: toBackendStatus(data.status),
        categoryIds: data.categoryIds,
      },
    );

    return mapLesson(response.data);
  },

  async deleteLesson(id: string): Promise<void> {
    await axiosInstance.delete(`/admin/lessons/${id}`);
  },

  async updateLessonStatus(
    id: string,
    status: LessonStatus,
  ): Promise<AdminLesson> {
    const response = await axiosInstance.patch<BackendLesson>(
      `/admin/lessons/${id}/status`,
      {
        status: toBackendStatus(status),
      },
    );

    return mapLesson(response.data);
  },

  async updateSegments(
    id: string,
    segments: Segment[],
    deletedSegmentIds: string[] = [],
  ): Promise<Segment[]> {
    const response = await axiosInstance.put<BackendLesson>(
      `/admin/lessons/${id}/segments`,
      {
        ...mapSegmentsPayload(segments),
        deletedSegmentIds,
      },
    );

    return (response.data.segments ?? []).map(mapSegment);
  },
  async getLibrarySections(signal?: AbortSignal): Promise<LibrarySectionDTO[]> {
    const response = await axiosInstance.get<ApiResponse<LibrarySectionDTO[]>>(
      "/library",
      {
        signal,
      },
    );

    return response.data.result ?? [];
  },

  async getCategoryLessons(
    categorySlug: string,
    params: CategoryLessonsParams = {},
  ): Promise<PageResponse<LessonWithProgressDTO>> {
    const response = await axiosInstance.get<
      ApiResponse<PageResponse<LessonWithProgressDTO>>
    >(`/library/categories/${encodeURIComponent(categorySlug)}/lessons`, {
      params: {
        page: params.page ?? 0,
        size: params.size ?? 12,
        program: params.program?.trim() || undefined,
        source: params.source?.trim() || undefined,
        sort: params.sort?.trim() || "latest",
      },
    });
    return response.data.result;
  },

  async searchLibraryLessons(
    params: SearchLessonsParams = {},
  ): Promise<PageResponse<LessonWithProgressDTO>> {
    const trimmedQuery = params.q?.trim() || undefined;
    const response = await axiosInstance.get<
      ApiResponse<PageResponse<LessonWithProgressDTO>>
    >("/library/search/semantic", {
      params: {
        q: trimmedQuery,
        category: params.category?.trim() || undefined,
        program: params.program?.trim() || undefined,
        source: params.source?.trim() || undefined,
        sort: params.sort?.trim() || (trimmedQuery ? "relevance" : "latest"),
        page: params.page ?? 0,
        size: params.size ?? 12,
      },
    });
    return response.data.result;
  },

  async getLessonHistory(
    params: LessonHistoryQueryParams = {},
  ): Promise<PageResponse<LessonHistorySummary>> {
    const response = await axiosInstance.get<
      ApiResponse<PageResponse<LessonHistorySummary>>
    >("/lessons/history", {
      params: {
        q: params.q?.trim() || undefined,
        mode: params.mode || undefined,
        sort: params.sort || "latest",
        page: params.page ?? 0,
        size: params.size ?? 12,
      },
    });
    return response.data.result;
  },

  async getLessonHistoryDetail(
    lessonId: string,
    attemptId?: string,
  ): Promise<LessonHistoryDetailResponse> {
    const response = await axiosInstance.get<
      ApiResponse<LessonHistoryDetailResponse>
    >(`/lessons/history/lesson/${encodeURIComponent(lessonId)}`, {
      params: attemptId ? { attemptId } : undefined,
    });
    return response.data.result;
  },

  async deleteLessonHistoryAttempt(historyId: string): Promise<void> {
    await axiosInstance.delete(
      `/lessons/history/${encodeURIComponent(historyId)}`,
    );
  },
};

export type LessonHistorySort = "latest" | "highest_score" | "lowest_score";

export interface LessonHistoryQueryParams {
  q?: string;
  mode?: DictationMode;
  sort?: LessonHistorySort;
  page?: number;
  size?: number;
}

export interface LessonHistorySummary {
  lessonId: string;
  lessonTitle: string | null;
  thumbnailUrl: string | null;
  duration: number | null;
  program: string | null;
  source: string | null;
  sourceType: "CLOUDINARY" | "YOUTUBE" | string | null;
  mediaType: "AUDIO" | "VIDEO" | string | null;
  attemptCount: number;
  bestScore: number;
  latestScore: number;
  latestHistoryId: string;
  latestDictationMode: DictationMode;
  lastSubmittedAt: string;
  modesPracticed: DictationMode[];
}

export interface LessonHistoryAttemptSummary {
  historyId: string;
  attemptNumber: number;
  dictationMode: DictationMode;
  overallScore: number;
  totalTimeSpent: number | null;
  submittedAt: string;
}

export interface LessonHistoryAnswerDetail {
  id: string;
  segmentId: string;
  displayOrder: number;
  startTime: number;
  endTime: number;
  referenceText: string;
  userAnswer: string | null;
  score: number;
}

export interface LessonHistoryDetailResponse {
  lesson: {
    id: string;
    title: string | null;
    thumbnailUrl: string | null;
    fileUrl: string;
    duration: number | null;
    program: string | null;
    source: string | null;
    sourceType: "CLOUDINARY" | "YOUTUBE" | string | null;
    mediaType: "AUDIO" | "VIDEO" | string | null;
  };
  attempts: LessonHistoryAttemptSummary[];
  selectedAttemptId: string;
  answers: LessonHistoryAnswerDetail[];
}

