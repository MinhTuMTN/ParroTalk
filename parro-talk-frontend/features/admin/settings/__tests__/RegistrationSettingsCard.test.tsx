import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import RegistrationSettingsCard from "../components/RegistrationSettingsCard";
import type { RegistrationSettings } from "../types/systemSettings";
import { localDateTimeInputToIso } from "../utils/datetime";

const baseSettings: RegistrationSettings = {
  enabled: false,
  startAt: null,
  endAt: null,
  currentlyOpen: false,
  status: "DISABLED",
  serverTime: "2026-12-14T12:00:00Z",
  updatedAt: "2026-12-14T11:00:00Z",
  updatedBy: null,
};

describe("RegistrationSettingsCard", () => {
  it("renders status badges across DISABLED, SCHEDULED, EXPIRED, and OPEN", () => {
    const { rerender } = render(
      <RegistrationSettingsCard
        settings={baseSettings}
        isSaving={false}
        onSave={vi.fn()}
      />
    );
    expect(screen.getByText("Đang đóng")).toBeInTheDocument();

    rerender(
      <RegistrationSettingsCard
        settings={{ ...baseSettings, enabled: true, status: "SCHEDULED" }}
        isSaving={false}
        onSave={vi.fn()}
      />
    );
    expect(screen.getByText("Chờ mở")).toBeInTheDocument();

    rerender(
      <RegistrationSettingsCard
        settings={{ ...baseSettings, enabled: true, status: "EXPIRED" }}
        isSaving={false}
        onSave={vi.fn()}
      />
    );
    expect(screen.getByText("Đã hết hạn")).toBeInTheDocument();

    rerender(
      <RegistrationSettingsCard
        settings={{ ...baseSettings, enabled: true, status: "OPEN", currentlyOpen: true }}
        isSaving={false}
        onSave={vi.fn()}
      />
    );
    expect(screen.getByText("Đang mở")).toBeInTheDocument();
  });

  it("renders saveError and saveSuccess banners appropriately", () => {
    const { rerender } = render(
      <RegistrationSettingsCard
        settings={baseSettings}
        isSaving={false}
        onSave={vi.fn()}
        saveError="Redis cache refresh failed."
        saveSuccess="Ignored when error present"
      />
    );
    expect(screen.getByRole("alert")).toHaveTextContent("Redis cache refresh failed.");
    expect(screen.queryByRole("status")).not.toBeInTheDocument();

    rerender(
      <RegistrationSettingsCard
        settings={baseSettings}
        isSaving={false}
        onSave={vi.fn()}
        saveError={null}
        saveSuccess="Đã lưu cấu hình đăng ký."
      />
    );
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    expect(screen.getByRole("status")).toHaveTextContent("Đã lưu cấu hình đăng ký.");
  });

  it("blocks submit and marks inputs aria-invalid when startAt >= endAt (equal or inverted)", () => {
    const onSave = vi.fn();
    render(
      <RegistrationSettingsCard
        settings={{ ...baseSettings, enabled: true, status: "OPEN", currentlyOpen: true }}
        isSaving={false}
        onSave={onSave}
      />
    );

    const startField = screen.getByLabelText(/thời gian bắt đầu/i);
    const endField = screen.getByLabelText(/thời gian kết thúc/i);

    // Inverted
    fireEvent.change(startField, { target: { value: "2026-12-20T12:00" } });
    fireEvent.change(endField, { target: { value: "2026-12-19T12:00" } });
    expect(
      screen.getByText(
        "Khoảng thời gian chưa hợp lệ: thời gian bắt đầu phải nhỏ hơn thời gian kết thúc."
      )
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /lưu cấu hình/i }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Thời gian bắt đầu phải nhỏ hơn thời gian kết thúc."
    );
    expect(startField).toHaveAttribute("aria-invalid", "true");
    expect(endField).toHaveAttribute("aria-invalid", "true");
    expect(onSave).not.toHaveBeenCalled();

    // Equal
    fireEvent.change(endField, { target: { value: "2026-12-20T12:00" } });
    fireEvent.click(screen.getByRole("button", { name: /lưu cấu hình/i }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Thời gian bắt đầu phải nhỏ hơn thời gian kết thúc."
    );
    expect(onSave).not.toHaveBeenCalled();
  });

  it("submits converted UTC ISO timestamps and uses distinct accessible clear buttons and reset", async () => {
    const onSave = vi.fn().mockResolvedValue(undefined);
    render(
      <RegistrationSettingsCard
        settings={baseSettings}
        isSaving={false}
        onSave={onSave}
      />
    );

    const toggle = screen.getByRole("switch", {
      name: /cho phép đăng ký tài khoản mới/i,
    });
    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute("aria-checked", "true");

    const startInput = "2026-12-15T08:00";
    const endInput = "2026-12-20T23:30";

    fireEvent.change(screen.getByLabelText(/thời gian bắt đầu/i), {
      target: { value: startInput },
    });
    fireEvent.change(screen.getByLabelText(/thời gian kết thúc/i), {
      target: { value: endInput },
    });

    fireEvent.click(screen.getByRole("button", { name: /lưu cấu hình/i }));

    await waitFor(() => {
      expect(onSave).toHaveBeenCalledWith({
        enabled: true,
        startAt: localDateTimeInputToIso(startInput),
        endAt: localDateTimeInputToIso(endInput),
      });
    });

    fireEvent.click(screen.getByRole("button", { name: "Xóa thời gian kết thúc" }));
    expect(screen.getByLabelText(/thời gian kết thúc/i)).toHaveValue("");

    fireEvent.click(screen.getByRole("button", { name: "Xóa thời gian bắt đầu" }));
    expect(screen.getByLabelText(/thời gian bắt đầu/i)).toHaveValue("");

    fireEvent.click(screen.getByRole("button", { name: /đặt lại/i }));
    expect(toggle).toHaveAttribute("aria-checked", "false");
  });
});
