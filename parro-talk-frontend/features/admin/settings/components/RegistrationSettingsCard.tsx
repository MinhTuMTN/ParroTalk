"use client";

import { useMemo, useState } from "react";
import {
  AlertCircle,
  CalendarClock,
  CheckCircle2,
  Clock,
  DatabaseZap,
  Lock,
  RotateCcw,
  Save,
  ShieldCheck,
  X,
} from "lucide-react";
import Button from "@/components/ui/Button";
import Switch from "@/components/ui/Switch";
import type {
  RegistrationSettings,
  RegistrationWindowStatus,
  UpdateRegistrationSettingsPayload,
} from "../types/systemSettings";
import {
  formatLocalDateTime,
  getBrowserTimeZoneLabel,
  isoToLocalDateTimeInput,
  localDateTimeInputToIso,
} from "../utils/datetime";

interface RegistrationSettingsCardProps {
  settings: RegistrationSettings;
  isSaving: boolean;
  onSave: (payload: UpdateRegistrationSettingsPayload) => Promise<void>;
  saveError?: string | null;
  saveSuccess?: string | null;
  onClearFeedback?: () => void;
}

function StatusBadge({ status }: { status: RegistrationWindowStatus }) {
  switch (status) {
    case "OPEN":
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-200 bg-emerald-50 px-3 py-1 text-xs font-bold text-emerald-700">
          <CheckCircle2 aria-hidden="true" className="h-3.5 w-3.5" />
          Đang mở
        </span>
      );
    case "SCHEDULED":
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-amber-200 bg-amber-50 px-3 py-1 text-xs font-bold text-amber-800">
          <Clock aria-hidden="true" className="h-3.5 w-3.5" />
          Chờ mở
        </span>
      );
    case "EXPIRED":
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-rose-200 bg-rose-50 px-3 py-1 text-xs font-bold text-rose-700">
          <AlertCircle aria-hidden="true" className="h-3.5 w-3.5" />
          Đã hết hạn
        </span>
      );
    default:
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-slate-100 px-3 py-1 text-xs font-bold text-slate-700">
          <Lock aria-hidden="true" className="h-3.5 w-3.5" />
          Đang đóng
        </span>
      );
  }
}

export default function RegistrationSettingsCard({
  settings,
  isSaving,
  onSave,
  saveError,
  saveSuccess,
  onClearFeedback,
}: RegistrationSettingsCardProps) {
  const initialStartInput = useMemo(
    () => isoToLocalDateTimeInput(settings.startAt),
    [settings.startAt]
  );
  const initialEndInput = useMemo(
    () => isoToLocalDateTimeInput(settings.endAt),
    [settings.endAt]
  );

  const [enabled, setEnabled] = useState(settings.enabled);
  const [startInput, setStartInput] = useState(initialStartInput);
  const [endInput, setEndInput] = useState(initialEndInput);
  const [validationError, setValidationError] = useState<string | null>(null);

  const timeZoneLabel = useMemo(() => getBrowserTimeZoneLabel(), []);

  const isDirty =
    enabled !== settings.enabled ||
    startInput !== initialStartInput ||
    endInput !== initialEndInput;

  const startIsoPreview = localDateTimeInputToIso(startInput);
  const endIsoPreview = localDateTimeInputToIso(endInput);

  const previewSummary = useMemo(() => {
    if (!enabled) {
      return "Đăng ký đang tắt. Cả đăng ký Email/Password lẫn tạo tài khoản mới qua Google OAuth đều sẽ bị chặn (người dùng đã có tài khoản vẫn đăng nhập bình thường).";
    }
    if (
      startIsoPreview &&
      endIsoPreview &&
      new Date(startIsoPreview).getTime() >= new Date(endIsoPreview).getTime()
    ) {
      return "Khoảng thời gian chưa hợp lệ: thời gian bắt đầu phải nhỏ hơn thời gian kết thúc.";
    }
    if (startIsoPreview && endIsoPreview) {
      return `Đăng ký sẽ mở từ ${formatLocalDateTime(startIsoPreview)} đến ${formatLocalDateTime(endIsoPreview)}.`;
    }
    if (startIsoPreview) {
      return `Đăng ký sẽ mở từ ${formatLocalDateTime(startIsoPreview)} và không giới hạn thời điểm kết thúc.`;
    }
    if (endIsoPreview) {
      return `Đăng ký mở ngay từ bây giờ cho đến ${formatLocalDateTime(endIsoPreview)}.`;
    }
    return "Đăng ký đang mở vô thời hạn cho tới khi admin tắt hoặc đặt thời gian kết thúc.";
  }, [enabled, startIsoPreview, endIsoPreview]);

  const handleReset = () => {
    setEnabled(settings.enabled);
    setStartInput(initialStartInput);
    setEndInput(initialEndInput);
    setValidationError(null);
    onClearFeedback?.();
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    onClearFeedback?.();
    setValidationError(null);

    const trimmedStart = startInput.trim();
    const trimmedEnd = endInput.trim();
    const startAt = localDateTimeInputToIso(trimmedStart);
    const endAt = localDateTimeInputToIso(trimmedEnd);

    if (trimmedStart && !startAt) {
      setValidationError("Thời gian bắt đầu không hợp lệ.");
      return;
    }

    if (trimmedEnd && !endAt) {
      setValidationError("Thời gian kết thúc không hợp lệ.");
      return;
    }

    if (startAt && endAt && new Date(startAt).getTime() >= new Date(endAt).getTime()) {
      setValidationError("Thời gian bắt đầu phải nhỏ hơn thời gian kết thúc.");
      return;
    }

    await onSave({
      enabled,
      startAt,
      endAt,
    });
  };

  const displayedError = validationError || saveError;

  return (
    <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 bg-slate-50/70 px-6 py-4">
        <div className="flex items-start gap-3">
          <div className="mt-0.5 flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-emerald-100 text-emerald-700">
            <ShieldCheck aria-hidden="true" className="h-5 w-5" />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2.5">
              <h2 className="text-base font-bold text-slate-900">
                Đăng ký tài khoản mới
              </h2>
              <StatusBadge status={settings.status} />
            </div>
            <p className="mt-1 text-xs text-slate-600">
              Kiểm soát thời gian cho phép người dùng tạo tài khoản mới qua Email/Password và Google OAuth.
            </p>
          </div>
        </div>

        <div className="text-right text-xs text-slate-500">
          <div>
            Cập nhật lần cuối:{" "}
            <strong className="font-semibold text-slate-700">
              {formatLocalDateTime(settings.updatedAt)}
            </strong>
          </div>
          <div className="mt-0.5 flex items-center justify-end gap-1 text-[11px] text-emerald-700">
            <DatabaseZap aria-hidden="true" className="h-3.5 w-3.5" />
            <span>Cache Redis vĩnh viễn • Tự động làm mới khi lưu</span>
          </div>
        </div>
      </div>

      <form onSubmit={handleSubmit} className="space-y-6 p-6">
        {displayedError ? (
          <div
            id="registration-window-error"
            role="alert"
            className="flex items-center gap-2 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm font-medium text-rose-800"
          >
            <AlertCircle aria-hidden="true" className="h-4 w-4 shrink-0" />
            <span>{displayedError}</span>
          </div>
        ) : null}

        {saveSuccess && !displayedError ? (
          <div
            role="status"
            aria-live="polite"
            className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800"
          >
            <CheckCircle2 aria-hidden="true" className="h-4 w-4 shrink-0" />
            <span>{saveSuccess}</span>
          </div>
        ) : null}

        <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-slate-50/60 p-4">
          <div className="space-y-1">
            <p className="text-sm font-bold text-slate-900">
              Cho phép đăng ký tài khoản mới
            </p>
            <p className="text-xs text-slate-600">
              Khi tắt, mọi lượt đăng ký mới (Email &amp; Google OAuth) đều bị chặn ngay lập tức. Tài khoản đã tồn tại vẫn đăng nhập bình thường.
            </p>
          </div>
          <Switch
            checked={enabled}
            onCheckedChange={(next) => {
              setEnabled(next);
              setValidationError(null);
              onClearFeedback?.();
            }}
            disabled={isSaving}
            aria-label="Cho phép đăng ký tài khoản mới"
          />
        </div>

        <div className="grid gap-5 md:grid-cols-2">
          <div className="space-y-2">
            <div className="flex items-center justify-between gap-2">
              <label
                htmlFor="registration-start-at"
                className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wide text-slate-600"
              >
                <CalendarClock aria-hidden="true" className="h-3.5 w-3.5 text-emerald-600" />
                Thời gian bắt đầu (tùy chọn)
              </label>
              {startInput ? (
                <button
                  type="button"
                  aria-label="Xóa thời gian bắt đầu"
                  onClick={() => {
                    setStartInput("");
                    setValidationError(null);
                    onClearFeedback?.();
                  }}
                  disabled={isSaving}
                  className="inline-flex items-center gap-1 rounded-lg px-2 py-0.5 text-xs font-semibold text-slate-500 transition hover:bg-slate-100 hover:text-slate-700 disabled:opacity-50"
                >
                  <X aria-hidden="true" className="h-3 w-3" />
                  Xóa
                </button>
              ) : null}
            </div>
            <input
              id="registration-start-at"
              type="datetime-local"
              value={startInput}
              aria-invalid={Boolean(validationError)}
              aria-describedby={validationError ? "registration-window-error" : undefined}
              onChange={(e) => {
                setStartInput(e.target.value);
                setValidationError(null);
                onClearFeedback?.();
              }}
              disabled={isSaving}
              className="w-full rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-sm font-medium text-slate-900 shadow-2xs transition focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:cursor-not-allowed disabled:bg-slate-50"
            />
            <p className="text-xs text-slate-500">
              Để trống nếu cho phép mở ngay khi bật công tắc.
            </p>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between gap-2">
              <label
                htmlFor="registration-end-at"
                className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wide text-slate-600"
              >
                <CalendarClock aria-hidden="true" className="h-3.5 w-3.5 text-emerald-600" />
                Thời gian kết thúc (tùy chọn)
              </label>
              {endInput ? (
                <button
                  type="button"
                  aria-label="Xóa thời gian kết thúc"
                  onClick={() => {
                    setEndInput("");
                    setValidationError(null);
                    onClearFeedback?.();
                  }}
                  disabled={isSaving}
                  className="inline-flex items-center gap-1 rounded-lg px-2 py-0.5 text-xs font-semibold text-slate-500 transition hover:bg-slate-100 hover:text-slate-700 disabled:opacity-50"
                >
                  <X aria-hidden="true" className="h-3 w-3" />
                  Xóa
                </button>
              ) : null}
            </div>
            <input
              id="registration-end-at"
              type="datetime-local"
              value={endInput}
              aria-invalid={Boolean(validationError)}
              aria-describedby={validationError ? "registration-window-error" : undefined}
              onChange={(e) => {
                setEndInput(e.target.value);
                setValidationError(null);
                onClearFeedback?.();
              }}
              disabled={isSaving}
              className="w-full rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-sm font-medium text-slate-900 shadow-2xs transition focus:border-emerald-500 focus:outline-none focus:ring-2 focus:ring-emerald-500/20 disabled:cursor-not-allowed disabled:bg-slate-50"
            />
            <p className="text-xs text-slate-500">
              Để trống nếu không giới hạn thời điểm đóng.
            </p>
          </div>
        </div>

        <div className="rounded-xl border border-slate-200/80 bg-slate-50 px-4 py-3 text-xs text-slate-600 space-y-1.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-bold text-slate-700">Xem trước quy tắc áp dụng</span>
            <span className="rounded-md bg-white px-2 py-0.5 font-mono text-[11px] text-slate-600 border border-slate-200">
              Múi giờ trình duyệt: {timeZoneLabel}
            </span>
          </div>
          <p className="text-sm font-medium text-slate-800">{previewSummary}</p>
          <p className="text-[11px] text-slate-500">
            Thời gian nhập theo giờ địa phương trên trình duyệt và được lưu thống nhất ở chuẩn UTC ISO-8601 trong bảng{" "}
            <code className="rounded bg-slate-200/70 px-1 py-0.5">system_settings</code>.
          </p>
        </div>

        <div className="flex flex-wrap items-center justify-end gap-3 border-t border-slate-100 pt-4">
          <Button
            type="button"
            variant="secondary"
            size="default"
            onClick={handleReset}
            disabled={!isDirty || isSaving}
            leftIcon={<RotateCcw className="h-4 w-4" />}
          >
            Đặt lại
          </Button>
          <Button
            type="submit"
            variant="primary"
            size="default"
            isLoading={isSaving}
            leftIcon={<Save className="h-4 w-4" />}
          >
            Lưu cấu hình
          </Button>
        </div>
      </form>
    </section>
  );
}
