import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import SystemSettingsPage from "../components/SystemSettingsPage";
import type { RegistrationSettings } from "../types/systemSettings";

const mockReplace = vi.fn();
let mockAuthState: {
  user: { role: string } | null;
  isAuthenticated: boolean;
  isLoading: boolean;
} = {
  user: { role: "ADMIN" },
  isAuthenticated: true,
  isLoading: false,
};

const mockGetRegistrationSettings = vi.fn();
const mockUpdateRegistrationSettings = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: mockReplace }),
}));

vi.mock("@/features/auth/hooks/useAuth", () => ({
  useAuth: () => mockAuthState,
}));

vi.mock("../services/systemSettingsService", () => ({
  systemSettingsService: {
    getRegistrationSettings: (...args: unknown[]) =>
      mockGetRegistrationSettings(...args),
    updateRegistrationSettings: (...args: unknown[]) =>
      mockUpdateRegistrationSettings(...args),
  },
}));

const defaultSettings: RegistrationSettings = {
  enabled: false,
  startAt: null,
  endAt: null,
  currentlyOpen: false,
  status: "DISABLED",
  serverTime: "2026-12-14T12:00:00Z",
  updatedAt: "2026-12-14T11:00:00Z",
  updatedBy: null,
};

describe("SystemSettingsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockAuthState = {
      user: { role: "ADMIN" },
      isAuthenticated: true,
      isLoading: false,
    };
  });

  it("redirects unauthenticated visitors to /login without fetching admin settings", async () => {
    mockAuthState = { user: null, isAuthenticated: false, isLoading: false };

    render(<SystemSettingsPage />);

    await waitFor(() => {
      expect(mockReplace).toHaveBeenCalledWith("/login");
    });
    expect(mockGetRegistrationSettings).not.toHaveBeenCalled();
  });

  it("renders Forbidden for non-admin users without calling admin API", () => {
    mockAuthState = {
      user: { role: "USER" },
      isAuthenticated: true,
      isLoading: false,
    };

    render(<SystemSettingsPage />);

    expect(screen.getByText("Forbidden")).toBeInTheDocument();
    expect(
      screen.getByText("Only admin users can access system settings.")
    ).toBeInTheDocument();
    expect(mockGetRegistrationSettings).not.toHaveBeenCalled();
  });

  it("resets dirty draft and clears validation error when admin clicks Làm mới even if server payload is unchanged", async () => {
    mockGetRegistrationSettings.mockResolvedValue(defaultSettings);

    render(<SystemSettingsPage />);

    const toggle = await screen.findByRole("switch", {
      name: /cho phép đăng ký tài khoản mới/i,
    });
    expect(toggle).toHaveAttribute("aria-checked", "false");

    // Mutate local draft and trigger validation error
    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute("aria-checked", "true");

    fireEvent.change(screen.getByLabelText(/thời gian bắt đầu/i), {
      target: { value: "2026-12-20T12:00" },
    });
    fireEvent.change(screen.getByLabelText(/thời gian kết thúc/i), {
      target: { value: "2026-12-19T12:00" },
    });
    fireEvent.click(screen.getByRole("button", { name: /lưu cấu hình/i }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Thời gian bắt đầu phải nhỏ hơn thời gian kết thúc."
    );

    // Click Refresh ("Làm mới") returning identical server settings
    fireEvent.click(screen.getByRole("button", { name: /làm mới/i }));

    await waitFor(() => {
      expect(mockGetRegistrationSettings).toHaveBeenCalledTimes(2);
    });

    await waitFor(() => {
      expect(
        screen.getByRole("switch", { name: /cho phép đăng ký tài khoản mới/i })
      ).toHaveAttribute("aria-checked", "false");
    });
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    expect(screen.getByLabelText(/thời gian bắt đầu/i)).toHaveValue("");
  });

  it("saves updated settings and renders success banner", async () => {
    mockGetRegistrationSettings.mockResolvedValue(defaultSettings);
    mockUpdateRegistrationSettings.mockResolvedValue({
      ...defaultSettings,
      enabled: true,
      currentlyOpen: true,
      status: "OPEN",
      updatedAt: "2026-12-14T12:05:00Z",
    });

    render(<SystemSettingsPage />);

    const toggle = await screen.findByRole("switch", {
      name: /cho phép đăng ký tài khoản mới/i,
    });
    fireEvent.click(toggle);
    fireEvent.click(screen.getByRole("button", { name: /lưu cấu hình/i }));

    await waitFor(() => {
      expect(mockUpdateRegistrationSettings).toHaveBeenCalledWith({
        enabled: true,
        startAt: null,
        endAt: null,
      });
    });

    expect(await screen.findByRole("status")).toHaveTextContent(
      "Đã lưu cấu hình đăng ký và làm mới cache Redis thành công."
    );
    expect(screen.getByText("Đang mở")).toBeInTheDocument();
  });
});
