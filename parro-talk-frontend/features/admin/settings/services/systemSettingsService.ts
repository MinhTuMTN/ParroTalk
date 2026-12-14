import axiosInstance from "@/lib/axios";
import type { ApiResponse } from "@/types/api";
import type {
  RegistrationSettings,
  UpdateRegistrationSettingsPayload,
} from "../types/systemSettings";

const BASE = "/admin/settings";

export const systemSettingsService = {
  async getRegistrationSettings(): Promise<RegistrationSettings> {
    const res = await axiosInstance.get<ApiResponse<RegistrationSettings>>(
      `${BASE}/registration`
    );
    return res.data.result;
  },

  async updateRegistrationSettings(
    payload: UpdateRegistrationSettingsPayload
  ): Promise<RegistrationSettings> {
    const res = await axiosInstance.put<ApiResponse<RegistrationSettings>>(
      `${BASE}/registration`,
      payload
    );
    return res.data.result;
  },
};
