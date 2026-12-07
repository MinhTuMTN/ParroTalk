import { describe, expect, it } from "vitest";
import {
  countEssayParagraphs,
  countEssayWords,
  formatBand,
  formatBandDelta,
  formatCountdown,
} from "../ieltsFormatting";

describe("ieltsFormatting", () => {
  it("counts words and paragraphs accurately including hyphenated and contracted forms", () => {
    expect(countEssayWords("")).toBe(0);
    expect(countEssayWords("   \n\t ")).toBe(0);
    expect(
      countEssayWords("Well-known universities don't ignore first-year students' research.")
    ).toBe(7);

    const essay = "First paragraph sentence one.\n\nSecond paragraph.\nThird paragraph line.";
    expect(countEssayParagraphs(essay)).toBe(3);
    expect(countEssayParagraphs("   ")).toBe(0);
  });

  it("formats IELTS bands, deltas, and mm:ss countdown timers", () => {
    expect(formatBand(null)).toBe("—");
    expect(formatBand(undefined)).toBe("—");
    expect(formatBand(7)).toBe("7.0");
    expect(formatBand(6.5)).toBe("6.5");

    expect(formatBandDelta(0.5)).toBe("+0.5");
    expect(formatBandDelta(1)).toBe("+1");
    expect(formatBandDelta(-0.5)).toBe("-0.5");
    expect(formatBandDelta(0)).toBe("0");
    expect(formatBandDelta(null)).toBe("");

    expect(formatCountdown(0)).toBe("00:00");
    expect(formatCountdown(-15)).toBe("00:00");
    expect(formatCountdown(65)).toBe("01:05");
    expect(formatCountdown(3600)).toBe("60:00");
  });
});
