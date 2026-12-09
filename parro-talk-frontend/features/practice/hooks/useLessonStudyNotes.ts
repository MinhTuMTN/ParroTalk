"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { lessonService } from "@/features/lesson/services/lessonService";
import type { LessonStudyNotesResponse } from "@/features/practice/types/studyNotes";

const POLL_INTERVAL_MS = 2500;
const MAX_POLL_ATTEMPTS = 24; // ~60s

export interface UseLessonStudyNotesOptions {
  lessonId: string;
  enabled?: boolean;
  isAdmin?: boolean;
  lang?: string;
}

export function useLessonStudyNotes({
  lessonId,
  enabled = true,
  isAdmin = false,
  lang = "vi",
}: UseLessonStudyNotesOptions) {
  const [data, setData] = useState<LessonStudyNotesResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [isPolling, setIsPolling] = useState(false);

  const pollTimerRef = useRef<number | null>(null);
  const pollAttemptsRef = useRef(0);
  const mountedRef = useRef(true);
  const activeKeyRef = useRef("");

  const clearPollTimer = useCallback(() => {
    if (pollTimerRef.current !== null) {
      window.clearTimeout(pollTimerRef.current);
      pollTimerRef.current = null;
    }
  }, []);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      clearPollTimer();
    };
  }, [clearPollTimer]);

  const fetchOnce = useCallback(async (): Promise<LessonStudyNotesResponse | null> => {
    if (!lessonId) return null;
    const response = isAdmin
      ? await lessonService.getAdminLessonStudyNotes(lessonId, lang)
      : await lessonService.getLessonStudyNotes(lessonId, lang);
    return response;
  }, [isAdmin, lang, lessonId]);

  const schedulePollIfNeeded = useCallback(
    (res: LessonStudyNotesResponse, requestKey: string) => {
      if (res.status !== "GENERATING") {
        setIsPolling(false);
        pollAttemptsRef.current = 0;
        clearPollTimer();
        return;
      }

      if (pollAttemptsRef.current >= MAX_POLL_ATTEMPTS) {
        setIsPolling(false);
        setError("Quá trình tổng hợp mất nhiều thời gian hơn dự kiến. Vui lòng thử lại.");
        clearPollTimer();
        return;
      }

      setIsPolling(true);
      clearPollTimer();
      pollTimerRef.current = window.setTimeout(async () => {
        if (!mountedRef.current || activeKeyRef.current !== requestKey) return;
        pollAttemptsRef.current += 1;
        try {
          const next = await fetchOnce();
          if (!mountedRef.current || activeKeyRef.current !== requestKey || !next) return;
          setData(next);
          setError(null);
          schedulePollIfNeeded(next, requestKey);
        } catch (err) {
          if (!mountedRef.current || activeKeyRef.current !== requestKey) return;
          setIsPolling(false);
          setError("Không thể tải tổng hợp kiến thức bài nghe.");
          console.warn("Polling study notes failed:", err);
        }
      }, POLL_INTERVAL_MS);
    },
    [clearPollTimer, fetchOnce]
  );

  const load = useCallback(async () => {
    if (!lessonId || !enabled) return;
    const requestKey = `${lessonId}:${isAdmin ? "admin" : "user"}:${lang}`;
    activeKeyRef.current = requestKey;
    clearPollTimer();
    pollAttemptsRef.current = 0;
    setLoading(true);
    setError(null);

    try {
      const res = await fetchOnce();
      if (!mountedRef.current || activeKeyRef.current !== requestKey || !res) return;
      setData(res);
      schedulePollIfNeeded(res, requestKey);
    } catch (err) {
      if (!mountedRef.current || activeKeyRef.current !== requestKey) return;
      setIsPolling(false);
      setError("Không thể tải tổng hợp kiến thức bài nghe.");
      console.warn("Failed fetching study notes:", err);
    } finally {
      if (mountedRef.current && activeKeyRef.current === requestKey) {
        setLoading(false);
      }
    }
  }, [clearPollTimer, enabled, fetchOnce, isAdmin, lang, lessonId, schedulePollIfNeeded]);

  useEffect(() => {
    if (!lessonId || !enabled) return;
    void load();
    return () => {
      clearPollTimer();
    };
  }, [clearPollTimer, enabled, lessonId, load]);

  const retry = useCallback(async () => {
    if (!lessonId) return;
    const requestKey = `${lessonId}:${isAdmin ? "admin" : "user"}:${lang}`;
    activeKeyRef.current = requestKey;
    clearPollTimer();
    pollAttemptsRef.current = 0;
    setLoading(true);
    setError(null);
    try {
      const res = isAdmin
        ? await lessonService.generateAdminLessonStudyNotes(lessonId, lang)
        : await lessonService.retryLessonStudyNotes(lessonId, lang);
      if (!mountedRef.current || activeKeyRef.current !== requestKey) return;
      setData(res);
      schedulePollIfNeeded(res, requestKey);
      return res;
    } catch (err) {
      if (mountedRef.current && activeKeyRef.current === requestKey) {
        setIsPolling(false);
        setError("Không thể khởi tạo lại tổng hợp kiến thức.");
      }
      console.warn("Retry study notes failed:", err);
      return null;
    } finally {
      if (mountedRef.current && activeKeyRef.current === requestKey) {
        setLoading(false);
      }
    }
  }, [clearPollTimer, isAdmin, lang, lessonId, schedulePollIfNeeded]);

  const regenerate = useCallback(async () => {
    if (!lessonId) return null;
    const requestKey = `${lessonId}:${isAdmin ? "admin" : "user"}:${lang}`;
    activeKeyRef.current = requestKey;
    clearPollTimer();
    pollAttemptsRef.current = 0;
    setLoading(true);
    setError(null);
    try {
      const res = await lessonService.generateAdminLessonStudyNotes(lessonId, lang);
      if (!mountedRef.current || activeKeyRef.current !== requestKey) return null;
      setData(res);
      schedulePollIfNeeded(res, requestKey);
      return res;
    } catch (err) {
      if (mountedRef.current && activeKeyRef.current === requestKey) {
        setIsPolling(false);
        setError("Không thể tạo lại tổng hợp kiến thức.");
      }
      console.warn("Regenerate study notes failed:", err);
      return null;
    } finally {
      if (mountedRef.current && activeKeyRef.current === requestKey) {
        setLoading(false);
      }
    }
  }, [clearPollTimer, isAdmin, lang, lessonId, schedulePollIfNeeded]);

  return {
    data,
    loading,
    error,
    isPolling,
    retry,
    regenerate,
    refetch: load,
  };
}
