import { describe, expect, it } from "vitest";
import {
  formatLocalDateTime,
  getBrowserTimeZoneLabel,
  isoToLocalDateTimeInput,
  localDateTimeInputToIso,
} from "../utils/datetime";

describe("admin settings datetime utilities", () => {
  it("handles null and invalid values gracefully", () => {
    expect(isoToLocalDateTimeInput(null)).toBe("");
    expect(isoToLocalDateTimeInput("not-a-date")).toBe("");
    expect(localDateTimeInputToIso("")).toBeNull();
    expect(localDateTimeInputToIso("   ")).toBeNull();
    expect(localDateTimeInputToIso("2026-02-31T10:00")).toBeNull();
    expect(localDateTimeInputToIso("invalid")).toBeNull();
    expect(formatLocalDateTime(null)).toBe("—");
    expect(formatLocalDateTime("invalid")).toBe("invalid");
  });

  it("round-trips datetime-local input to ISO-8601 UTC and back cleanly", () => {
    const localInput = "2026-12-14T15:30";
    const iso = localDateTimeInputToIso(localInput);
    expect(iso).not.toBeNull();
    expect(iso).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/);
    expect(isoToLocalDateTimeInput(iso)).toBe(localInput);
  });

  it("returns a non-empty browser timezone label", () => {
    const label = getBrowserTimeZoneLabel();
    expect(label).toMatch(/UTC[+-]\d+/);
  });
});
