import React from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { InlineAnnotatedEssay } from "../InlineAnnotatedEssay";
import type { InlineIssue } from "../../types";

describe("InlineAnnotatedEssay", () => {
  it("renders exact-offset issue highlights, switches active issue on click, and handles overlapping or out-of-bounds offsets safely", () => {
    const essay = "Many peoples agrees that remote work are efficient.";
    const peoplesIdx = essay.indexOf("peoples");
    const areIdx = essay.indexOf("are");

    const issues: InlineIssue[] = [
      {
        id: "ai-1",
        source: "AI",
        type: "GRAMMAR",
        criterion: "GRA",
        severity: "MAJOR",
        offset: peoplesIdx,
        length: "peoples".length,
        original: "peoples",
        suggestion: "people",
        explanation: "'People' is already plural in general contexts.",
      },
      {
        id: "lt-1",
        source: "LANGUAGETOOL",
        type: "GRAMMAR",
        criterion: "GRA",
        severity: "MAJOR",
        offset: areIdx,
        length: "are".length,
        original: "are",
        suggestion: "is",
        explanation: "Singular subject 'remote work' takes 'is'.",
      },
      {
        // Deliberately overlaps lt-1 to verify non-crashing unlocated fallback handling
        id: "overlap-1",
        source: "AI",
        type: "WORD_CHOICE",
        criterion: "LR",
        severity: "MINOR",
        offset: areIdx,
        length: 6,
        original: "are ef",
        suggestion: "is very",
        explanation: "Overlap fallback test.",
      },
      {
        // Out of bounds offset
        id: "oob-1",
        source: "AI",
        type: "TASK_DATA",
        criterion: "TA_TR",
        severity: "MINOR",
        offset: 9999,
        length: 5,
        original: "ghost",
        suggestion: "clarify",
        explanation: "Out-of-bounds fallback test.",
      },
    ];

    render(<InlineAnnotatedEssay essayText={essay} issues={issues} isEn={true} />);

    expect(screen.getByText("Detected Issues (4)")).toBeInTheDocument();
    expect(
      screen.getByText("2 general/span-unmatched note(s) shown in the list on the right.")
    ).toBeInTheDocument();

    const peoplesBtn = screen.getByRole("button", { name: "peoples" });
    const areBtn = screen.getByRole("button", { name: "are" });

    expect(peoplesBtn.className).toContain("ring-2");
    expect(areBtn.className).not.toContain("ring-2");

    fireEvent.click(areBtn);
    expect(areBtn.className).toContain("ring-2");
    expect(peoplesBtn.className).not.toContain("ring-2");
  });

  it("renders positive empty-error state when no issues exist", () => {
    render(
      <InlineAnnotatedEssay
        essayText="Clean academic prose without grammatical faults."
        issues={[]}
        isEn={true}
      />
    );
    expect(
      screen.getByText("No major surface errors detected across grammar, spelling, or punctuation.")
    ).toBeInTheDocument();
  });
});
