export type RegistrationWindowStatus = "OPEN" | "DISABLED" | "SCHEDULED" | "EXPIRED";

export interface RegistrationSettings {
  enabled: boolean;
  startAt: string | null;
  endAt: string | null;
  currentlyOpen: boolean;
  status: RegistrationWindowStatus;
  serverTime: string;
  updatedAt: string | null;
  updatedBy: string | null;
}

export interface UpdateRegistrationSettingsPayload {
  enabled: boolean;
  startAt: string | null;
  endAt: string | null;
}
