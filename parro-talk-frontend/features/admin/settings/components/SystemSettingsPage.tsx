"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import axios from "axios";
import { AlertCircle, RefreshCw, SlidersHorizontal } from "lucide-react";
import { useAuth } from "@/features/auth/hooks/useAuth";
import { systemSettingsService } from "../services/systemSettingsService";
import type {
  RegistrationSettings,
  UpdateRegistrationSettingsPayload,
} from "../types/systemSettings";
import RegistrationSettingsCard from "./RegistrationSettingsCard";

function extractErrorMessage(err: unknown, fallback: string): string {
  if (axios.isAxiosError<{ message?: string }>(err)) {
    return err.response?.data?.message || fallback;
  }
  return fallback;
}

export default function SystemSettingsPage() {
  const router = useRouter();
  const { user, isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const isAdmin = user?.role === "ADMIN";

  const [registrationSettings, setRegistrationSettings] =
    useState<RegistrationSettings | null>(null);
  const [syncVersion, setSyncVersion] = useState(0);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (!isAuthLoading && !isAuthenticated) {
      router.replace("/login");
    }
  }, [isAuthenticated, isAuthLoading, router]);

  const fetchSettings = useCallback(async (isRefresh = false) => {
    if (isRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setLoadError(null);
    setSaveError(null);
    setSaveSuccess(null);
    try {
      const data = await systemSettingsService.getRegistrationSettings();
      setRegistrationSettings(data);
      setSyncVersion((version) => version + 1);
    } catch (err: unknown) {
      setLoadError(
        extractErrorMessage(err, "Không thể tải cấu hình hệ thống. Vui lòng thử lại.")
      );
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    if (!isAuthLoading && isAdmin) {
      fetchSettings();
    }
  }, [fetchSettings, isAdmin, isAuthLoading]);

  const handleSaveRegistration = async (
    payload: UpdateRegistrationSettingsPayload
  ) => {
    setIsSaving(true);
    setSaveError(null);
    setSaveSuccess(null);
    try {
      const updated = await systemSettingsService.updateRegistrationSettings(payload);
      setRegistrationSettings(updated);
      setSyncVersion((version) => version + 1);
      setSaveSuccess("Đã lưu cấu hình đăng ký và làm mới cache Redis thành công.");
    } catch (err: unknown) {
      setSaveError(
        extractErrorMessage(err, "Không thể lưu cấu hình đăng ký. Vui lòng thử lại.")
      );
    } finally {
      setIsSaving(false);
    }
  };

  if (isAuthLoading || (!isAuthenticated && !user)) {
    return (
      <div className="mx-auto max-w-5xl rounded-2xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 shadow-2xs">
        Đang kiểm tra quyền truy cập cài đặt hệ thống...
      </div>
    );
  }

  if (!isAdmin) {
    return (
      <div className="mx-auto max-w-5xl rounded-2xl border border-rose-100 bg-white p-10 text-center shadow-2xs">
        <h1 className="text-2xl font-bold text-slate-900">Forbidden</h1>
        <p className="mt-2 text-sm text-slate-500">
          Only admin users can access system settings.
        </p>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2.5 text-2xl font-bold text-slate-900">
            <SlidersHorizontal aria-hidden="true" className="h-6 w-6 text-emerald-600" />
            Cài đặt hệ thống
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Quản lý các tham số vận hành toàn hệ thống lưu trong cơ sở dữ liệu và được cache lâu dài trên Redis.
          </p>
        </div>

        <button
          type="button"
          onClick={() => fetchSettings(true)}
          disabled={loading || refreshing || isSaving}
          className="inline-flex min-h-10 items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-semibold text-slate-700 shadow-2xs transition hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-600 disabled:opacity-50"
        >
          <RefreshCw
            aria-hidden="true"
            className={`h-4 w-4 ${loading || refreshing ? "animate-spin" : ""}`}
          />
          Làm mới
        </button>
      </div>

      {loadError ? (
        <div
          role="alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-rose-200 bg-rose-50 px-5 py-4 text-sm font-medium text-rose-800"
        >
          <div className="flex items-center gap-2">
            <AlertCircle aria-hidden="true" className="h-4 w-4 shrink-0" />
            <span>{loadError}</span>
          </div>
          <button
            type="button"
            onClick={() => fetchSettings()}
            className="rounded-xl border border-rose-200 bg-white px-3 py-1.5 text-xs font-bold text-rose-700 transition hover:bg-rose-100"
          >
            Thử lại
          </button>
        </div>
      ) : null}

      {loading && !registrationSettings ? (
        <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-2xs">
          <div className="h-6 w-56 animate-pulse rounded-lg bg-slate-200" />
          <div className="h-16 w-full animate-pulse rounded-xl bg-slate-100" />
          <div className="grid gap-4 md:grid-cols-2">
            <div className="h-14 animate-pulse rounded-xl bg-slate-100" />
            <div className="h-14 animate-pulse rounded-xl bg-slate-100" />
          </div>
        </div>
      ) : registrationSettings ? (
        <div className="space-y-6">
          <RegistrationSettingsCard
            key={syncVersion}
            settings={registrationSettings}
            isSaving={isSaving}
            onSave={handleSaveRegistration}
            saveError={saveError}
            saveSuccess={saveSuccess}
            onClearFeedback={() => {
              setSaveError(null);
              setSaveSuccess(null);
            }}
          />
        </div>
      ) : null}
    </div>
  );
}
