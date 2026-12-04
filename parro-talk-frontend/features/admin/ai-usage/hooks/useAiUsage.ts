"use client";

import { useEffect, useMemo, useState } from "react";
import { useDebounce } from "use-debounce";
import { aiUsageService } from "../services/aiUsageService";
import type {
  AiUsageByFeature,
  AiUsageByModel,
  AiUsageByUser,
  AiUsageDailyPoint,
  AiUsageFilters,
  AiUsageSummary,
  PagedResult,
} from "../types/aiUsage";

export const MAX_RANGE_DAYS = 30;
export const USERS_PAGE_SIZE = 10;
export const DEFAULT_TZ = "Asia/Ho_Chi_Minh";
export type Preset = 7 | 14 | 30 | "custom";

export function toIsoDate(d: Date): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: DEFAULT_TZ,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(d);
}

function rangeForPreset(days: number) {
  const now = new Date();
  const from = new Date(now.getTime() - (days - 1) * 86_400_000);
  return { from: toIsoDate(from), to: toIsoDate(now) };
}

const ISO_DATE_RE = /^(\d{4})-(\d{2})-(\d{2})$/;

function parseIsoDateUtc(value: string): number {
  const m = ISO_DATE_RE.exec(value);
  if (!m) return Number.NaN;
  const y = Number(m[1]);
  const mo = Number(m[2]);
  const d = Number(m[3]);
  const dt = new Date(Date.UTC(y, mo - 1, d));
  if (
    dt.getUTCFullYear() !== y ||
    dt.getUTCMonth() !== mo - 1 ||
    dt.getUTCDate() !== d
  ) {
    return Number.NaN;
  }
  return dt.getTime();
}

export function daysBetween(from: string, to: string): number {
  const a = parseIsoDateUtc(from);
  const b = parseIsoDateUtc(to);
  if (!Number.isFinite(a) || !Number.isFinite(b)) return Number.NaN;
  return Math.round((b - a) / 86_400_000) + 1;
}

export const MODEL_KEY_SEP = "\u0000";
export function encodeModelKey(provider: string, model: string): string {
  return `${provider}${MODEL_KEY_SEP}${model}`;
}
export function decodeModelKey(key: string): {
  provider?: string;
  model?: string;
} {
  if (!key) return {};
  const idx = key.indexOf(MODEL_KEY_SEP);
  if (idx === -1) return { model: key };
  const provider = key.slice(0, idx) || undefined;
  const model = key.slice(idx + 1) || undefined;
  return { provider, model };
}

interface Async<T> {
  data: T | null;
  loading: boolean;
  error: string | null;
  retry: () => void;
}

/** Fetch keyed by `key`; preserves last data while loading and ignores aborted completions. */
function useAsync<T>(
  key: string,
  fetcher: (signal: AbortSignal) => Promise<T>,
  enabled = true
): Async<T> {
  const [nonce, setNonce] = useState(0);
  const fullKey = `${key}#${nonce}`;
  const [state, setState] = useState<{
    key: string;
    data: T | null;
    error: string | null;
  }>({ key: "", data: null, error: null });

  useEffect(() => {
    if (!enabled) return;
    const ctrl = new AbortController();
    fetcher(ctrl.signal)
      .then((data) => {
        if (ctrl.signal.aborted) return;
        setState({ key: fullKey, data, error: null });
      })
      .catch((err: unknown) => {
        if (ctrl.signal.aborted) return;
        const msg = (err as { response?: { data?: { message?: string } } })
          ?.response?.data?.message;
        setState((prev) => ({
          key: fullKey,
          data: prev.data,
          error: msg || "Không thể tải dữ liệu AI usage.",
        }));
      });
    return () => ctrl.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [fullKey, enabled]);

  const settled = !enabled || state.key === fullKey;
  return {
    data: state.data,
    loading: !settled,
    error: enabled && settled ? state.error : null,
    retry: () => setNonce((n) => n + 1),
  };
}

export function useAiUsage() {
  const [preset, setPreset] = useState<Preset>(7);
  const [range, setRange] = useState(() => rangeForPreset(7));
  const [modelKey, setModelKey] = useState("");
  const [userId, setUserId] = useState("");
  const [userLabel, setUserLabel] = useState("");
  const [system, setSystem] = useState(false);
  const [userSearchInput, setUserSearchInput] = useState("");
  const [userSearch] = useDebounce(userSearchInput.trim(), 350);
  const [pageState, setPageState] = useState({ page: 0, search: "" });
  const userPage = pageState.search === userSearch ? pageState.page : 0;
  const setUserPage = (page: number) =>
    setPageState({ page, search: userSearch });

  const rangeDays = daysBetween(range.from, range.to);
  const rangeError =
    !Number.isFinite(rangeDays)
      ? "Vui lòng chọn đầy đủ ngày bắt đầu và ngày kết thúc."
      : rangeDays < 1
        ? "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc."
        : rangeDays > MAX_RANGE_DAYS
          ? `Khoảng thời gian tối đa ${MAX_RANGE_DAYS} ngày.`
          : null;

  const { provider, model } = useMemo(
    () => decodeModelKey(modelKey),
    [modelKey]
  );

  const filters: AiUsageFilters = useMemo(
    () => ({
      from: range.from,
      to: range.to,
      model,
      provider,
      userId: userId || undefined,
      system,
      tz: DEFAULT_TZ,
    }),
    [range, model, provider, userId, system]
  );
  // For the model dropdown options we ignore the model/provider filter itself.
  const optionFilters: AiUsageFilters = useMemo(
    () => ({ ...filters, model: undefined, provider: undefined }),
    [filters]
  );

  const baseKey = JSON.stringify(filters);
  const enabled = rangeError === null;

  const summary = useAsync<AiUsageSummary>(
    `s${baseKey}`,
    (s) => aiUsageService.summary(filters, s),
    enabled
  );
  const timeseries = useAsync<AiUsageDailyPoint[]>(
    `t${baseKey}`,
    (s) => aiUsageService.timeseries(filters, s),
    enabled
  );
  const models = useAsync<AiUsageByModel[]>(
    `m${baseKey}`,
    (s) => aiUsageService.models(filters, s),
    enabled
  );
  const separateModelOptions = useAsync<AiUsageByModel[]>(
    `o${JSON.stringify(optionFilters)}`,
    (s) => aiUsageService.models(optionFilters, s),
    enabled && Boolean(modelKey)
  );
  const modelOptions = modelKey ? separateModelOptions : models;
  const features = useAsync<AiUsageByFeature[]>(
    `f${baseKey}`,
    (s) => aiUsageService.features(filters, s),
    enabled
  );
  const users = useAsync<PagedResult<AiUsageByUser>>(
    `u${baseKey}|${userSearch}|${userPage}`,
    (s) =>
      aiUsageService.users(filters, userPage, USERS_PAGE_SIZE, userSearch, s),
    enabled
  );

  const selectPreset = (p: Preset) => {
    setPreset(p);
    setUserPage(0);
    if (p !== "custom") setRange(rangeForPreset(p));
  };
  const setCustomRange = (next: { from: string; to: string }) => {
    setPreset("custom");
    setRange(next);
    setUserPage(0);
  };
  const changeModel = (m: string) => {
    setModelKey(m);
    setUserPage(0);
  };
  const selectUser = (id: string, label: string) => {
    setSystem(false);
    setUserId(id);
    setUserLabel(label);
    setUserPage(0);
  };
  const selectSystem = (on: boolean) => {
    setSystem(on);
    setUserId("");
    setUserLabel("");
    setUserPage(0);
  };
  const clearUser = () => selectSystem(false);
  const changeUserSearch = (v: string) => {
    setUserSearchInput(v);
  };

  return {
    preset,
    range,
    rangeError,
    model: modelKey,
    userId,
    userLabel,
    system,
    userSearchInput,
    userPage,
    setUserPage,
    selectPreset,
    setCustomRange,
    changeModel,
    selectUser,
    selectSystem,
    clearUser,
    changeUserSearch,
    summary,
    timeseries,
    models,
    modelOptions,
    features,
    users,
  };
}
