import axios from "axios";
import axiosInstance, { API_URL, clearAuthStorage } from "@/lib/axios";
import type {
  LookupAuthRequiredPayload,
  LookupErrorPayload,
  LookupNotFoundPayload,
  LookupProgressEvent,
  LookupRateLimitedPayload,
  SaveLookupVocabularyRequest,
  SaveLookupVocabularyResponse,
  VocabularyLookupResponse,
} from "../types/lookup";

interface ApiResponse<T> {
  code: number;
  message?: string;
  result: T;
}

export interface StreamVocabularyLookupOptions {
  listId?: string;
  signal?: AbortSignal;
  onProgress?: (event: LookupProgressEvent) => void;
  onResult?: (result: VocabularyLookupResponse) => void;
  onNotFound?: (payload: LookupNotFoundPayload) => void;
  onAuthRequired?: (payload: LookupAuthRequiredPayload) => void;
  onRateLimited?: (payload: LookupRateLimitedPayload) => void;
  onError?: (payload: LookupErrorPayload) => void;
}

async function refreshAccessToken(): Promise<string | null> {
  if (typeof window === "undefined") return null;
  const refreshToken = localStorage.getItem("refreshToken");
  if (!refreshToken) return null;

  try {
    const response = await axios.post(`${API_URL}/auth/refresh`, { refreshToken });
    const newToken = response.data?.result?.token as string | undefined;
    if (!newToken) return null;
    localStorage.setItem("token", newToken);
    axiosInstance.defaults.headers.common["Authorization"] = `Bearer ${newToken}`;
    return newToken;
  } catch {
    return null;
  }
}

function buildLookupStreamUrl(word: string, listId?: string): string {
  const params = new URLSearchParams({ word: word.trim() });
  if (listId?.trim()) {
    params.set("listId", listId.trim());
  }
  return `${API_URL}/vocabulary/lookup/stream?${params.toString()}`;
}

function dispatchSseEvent(
  eventName: string,
  rawData: string,
  word: string,
  callbacks: StreamVocabularyLookupOptions
): void {
  if (!rawData) return;

  let parsed: unknown;
  try {
    parsed = JSON.parse(rawData);
  } catch {
    if (eventName === "error") {
      callbacks.onError?.({ message: rawData });
    }
    return;
  }

  switch (eventName) {
    case "progress":
      callbacks.onProgress?.(parsed as LookupProgressEvent);
      break;
    case "result":
      callbacks.onResult?.(parsed as VocabularyLookupResponse);
      break;
    case "not_found": {
      const payload = parsed as Partial<LookupNotFoundPayload>;
      callbacks.onNotFound?.({
        word: payload.word ?? word,
        message: payload.message ?? `Không tìm thấy từ "${word}".`,
        suggestions: Array.isArray(payload.suggestions) ? payload.suggestions : [],
      });
      break;
    }
    case "auth_required": {
      const payload = parsed as Partial<LookupAuthRequiredPayload>;
      callbacks.onAuthRequired?.({
        word: payload.word ?? word,
        message:
          payload.message ??
          "Vui lòng đăng nhập để hệ thống tra cứu và phân tích AI cho từ mới này.",
      });
      break;
    }
    case "rate_limited": {
      const payload = parsed as Partial<LookupRateLimitedPayload>;
      callbacks.onRateLimited?.({
        message:
          payload.message ??
          "Bạn đang tra cứu quá nhanh. Vui lòng thử lại sau ít giây.",
        retryAfterSeconds: payload.retryAfterSeconds,
      });
      break;
    }
    case "error": {
      const payload = parsed as Partial<LookupErrorPayload>;
      callbacks.onError?.({
        code: payload.code,
        message: payload.message ?? "Đã xảy ra lỗi trong quá trình tra cứu.",
      });
      break;
    }
    default:
      break;
  }
}

function processSseBlock(
  block: string,
  word: string,
  callbacks: StreamVocabularyLookupOptions
): void {
  const trimmed = block.trim();
  if (!trimmed) return;

  let eventName = "message";
  const dataLines: string[] = [];

  for (const line of block.split("\n")) {
    if (!line || line.startsWith(":")) continue;
    if (line.startsWith("event:")) {
      eventName = line.slice(6).trim();
    } else if (line.startsWith("data:")) {
      // Per SSE spec, strip only a single leading space after "data:"
      const value = line.slice(5);
      dataLines.push(value.startsWith(" ") ? value.slice(1) : value);
    }
  }

  if (dataLines.length > 0) {
    dispatchSseEvent(eventName, dataLines.join("\n"), word, callbacks);
  }
}

async function openLookupStream(
  url: string,
  token: string | null,
  signal?: AbortSignal
): Promise<Response> {
  const headers: Record<string, string> = {
    Accept: "text/event-stream",
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return fetch(url, {
    method: "GET",
    headers,
    signal,
  });
}

export async function streamVocabularyLookup(
  word: string,
  options: StreamVocabularyLookupOptions
): Promise<void> {
  const trimmedWord = word.trim();
  if (!trimmedWord) return;

  const url = buildLookupStreamUrl(trimmedWord, options.listId);
  const initialToken =
    typeof window !== "undefined" ? localStorage.getItem("token") : null;

  let response: Response;
  try {
    response = await openLookupStream(url, initialToken, options.signal);

    if (response.status === 401) {
      const newToken = await refreshAccessToken();
      if (newToken) {
        response = await openLookupStream(url, newToken, options.signal);
      } else {
        clearAuthStorage();
        // Retry once without Authorization header so guest DB lookup can still work
        response = await openLookupStream(url, null, options.signal);
      }
    }
  } catch (err: unknown) {
    if ((err as { name?: string })?.name === "AbortError") {
      return;
    }
    options.onError?.({
      message:
        err instanceof Error
          ? err.message
          : "Không thể kết nối tới máy chủ tra cứu từ điển.",
    });
    return;
  }

  if (response.status === 401) {
    options.onAuthRequired?.({
      word: trimmedWord,
      message: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại để tiếp tục.",
    });
    return;
  }

  if (response.status === 429) {
    let payload: {
      message?: string;
      retryAfterSeconds?: number;
      result?: { retryAfterSeconds?: number };
    } = {};
    try {
      payload = (await response.json()) as typeof payload;
    } catch {
      // ignore non-JSON body
    }
    options.onRateLimited?.({
      message:
        payload.message ??
        "Bạn đã đạt giới hạn tra cứu tạm thời. Vui lòng thử lại sau.",
      retryAfterSeconds:
        payload.result?.retryAfterSeconds ?? payload.retryAfterSeconds,
    });
    return;
  }

  if (!response.ok) {
    let message = `Tra cứu thất bại (HTTP ${response.status}).`;
    try {
      const errJson = (await response.json()) as { message?: string };
      if (errJson?.message) message = errJson.message;
    } catch {
      // ignore non-JSON error body
    }
    options.onError?.({
      code: String(response.status),
      message,
    });
    return;
  }

  const body = response.body;
  if (!body) {
    options.onError?.({
      message: "Trình duyệt không hỗ trợ đọc luồng dữ liệu tra cứu.",
    });
    return;
  }

  const reader = body.getReader();
  const decoder = new TextDecoder("utf-8");
  let buffer = "";

  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;

      buffer += decoder.decode(value, { stream: true });
      // Normalize CRLF first, then standalone CR not at buffer end (so split \r + \n across chunks won't become \n\n)
      buffer = buffer.replace(/\r\n/g, "\n").replace(/\r(?!$)/g, "\n");

      let separatorIndex = buffer.indexOf("\n\n");
      while (separatorIndex !== -1) {
        const block = buffer.slice(0, separatorIndex);
        buffer = buffer.slice(separatorIndex + 2);
        processSseBlock(block, trimmedWord, options);
        separatorIndex = buffer.indexOf("\n\n");
      }
    }

    buffer += decoder.decode();
    buffer = buffer.replace(/\r\n/g, "\n").replace(/\r/g, "\n");
    if (buffer.trim()) {
      processSseBlock(buffer, trimmedWord, options);
    }
  } catch (err: unknown) {
    if ((err as { name?: string })?.name === "AbortError") {
      return;
    }
    options.onError?.({
      message:
        err instanceof Error
          ? err.message
          : "Kết nối tra cứu bị gián đoạn giữa chừng.",
    });
  } finally {
    try {
      reader.releaseLock();
    } catch {
      // ignore
    }
  }
}

export async function saveLookedUpVocabulary(
  req: SaveLookupVocabularyRequest
): Promise<SaveLookupVocabularyResponse> {
  const res = await axiosInstance.post<ApiResponse<SaveLookupVocabularyResponse>>(
    "/vocabulary/lookup/save",
    req
  );
  return res.data.result;
}
