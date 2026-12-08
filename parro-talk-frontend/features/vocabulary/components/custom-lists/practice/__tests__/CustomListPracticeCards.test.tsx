import React from "react";
import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { CustomFlashcardView } from "../CustomFlashcardView";
import { CustomMcqView } from "../CustomMcqView";
import { CustomFillBlankView } from "../CustomFillBlankView";
import type {
  CustomListPracticeCardResponse,
  SubmitCustomListAnswerResponse,
} from "../../../../types/customList";

describe("CustomListPracticeCards", () => {
  it("CustomMcqView hides targetWord before answering and reveals feedback + nextReviewLabel after grading", () => {
    const onSubmitAnswer = vi.fn();
    const onNext = vi.fn();

    const card: CustomListPracticeCardResponse = {
      cardId: "card-mcq-1",
      listItemId: "item-1",
      senseId: "sense-1",
      mcqQuestionId: "q-1",
      cardType: "MULTIPLE_CHOICE",
      source: "AI_BANK",
      questionCategory: "CONTEXTUAL_CLOZE",
      generationSource: "USER_LIST_FINALIZE_AI",
      difficulty: "B2",
      partOfSpeech: "adjective",
      promptText: "The community remained ____ after the storm.",
      options: ["resilient", "brittle", "fragile", "weak"],
      masteryLevel: "LEARNING",
    };

    const { rerender } = render(
      <CustomMcqView
        card={card}
        submitting={false}
        feedback={null}
        isLastCard={false}
        onSubmitAnswer={onSubmitAnswer}
        onNext={onNext}
      />
    );

    // Must not render targetWord spoiler badge before answering
    expect(screen.queryByText(/Từ mục tiêu/i)).not.toBeInTheDocument();

    // Select an option
    fireEvent.click(screen.getByText("resilient"));
    expect(onSubmitAnswer).toHaveBeenCalledWith("resilient");

    const feedback: SubmitCustomListAnswerResponse = {
      isCorrect: true,
      listItemId: "item-1",
      targetWord: "resilient",
      correctAnswer: "resilient",
      completedSentence: "The community remained resilient after the storm.",
      explanationEn: "Resilient means recovering quickly.",
      explanationVn: "Kiên cường, hồi phục nhanh sau biến cố.",
      masteryLevel: "REVIEWING",
      easeFactor: 2.5,
      intervalDays: 6,
      repetitions: 2,
      lapses: 0,
      correctCount: 2,
      wrongCount: 0,
      nextReviewLabel: "Ôn lại sau 6 ngày",
      srsUpdated: true,
    };

    rerender(
      <CustomMcqView
        card={card}
        submitting={false}
        feedback={feedback}
        isLastCard={false}
        onSubmitAnswer={onSubmitAnswer}
        onNext={onNext}
      />
    );

    expect(screen.getByText(/Chính xác!/i)).toBeInTheDocument();
    expect(
      screen.getByText(/Kiên cường, hồi phục nhanh sau biến cố\./i)
    ).toBeInTheDocument();
    expect(screen.getByText(/Ôn lại sau 6 ngày/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Câu tiếp theo/i }));
    expect(onNext).toHaveBeenCalledTimes(1);
  });

  it("CustomFillBlankView tracks usedHint when hint button is clicked and submits typed answer", () => {
    const onSubmitAnswer = vi.fn();
    const onNext = vi.fn();

    const card: CustomListPracticeCardResponse = {
      cardId: "card-fb-1",
      listItemId: "item-2",
      senseId: "sense-2",
      cardType: "FILL_BLANK",
      source: "DETERMINISTIC",
      deterministicSubtype: "EXAMPLE_CLOZE",
      questionCategory: "CONTEXTUAL_CLOZE",
      generationSource: "DETERMINISTIC_CURATED",
      difficulty: "B2",
      partOfSpeech: "noun",
      promptText: "Her ____ helped the team recover.",
      promptMeaningVn: "sự kiên cường",
      promptMeaningEn: "ability to recover quickly",
      options: [],
      maskedWordHint: "r _ _ _ _ _ _ _ _ e (10 chữ cái)",
      masteryLevel: "NEW",
    };

    render(
      <CustomFillBlankView
        card={card}
        submitting={false}
        feedback={null}
        isLastCard={true}
        onSubmitAnswer={onSubmitAnswer}
        onNext={onNext}
      />
    );

    // Click hint button once
    fireEvent.click(screen.getByRole("button", { name: /Gợi ý chữ cái/i }));
    expect(
      screen.getByText(/r _ _ _ _ _ _ _ _ e \(10 chữ cái\)/i)
    ).toBeInTheDocument();

    const input = screen.getByPlaceholderText(/Nhập từ cần điền/i);
    fireEvent.change(input, { target: { value: "resilience" } });
    fireEvent.click(screen.getByRole("button", { name: /Kiểm tra/i }));

    expect(onSubmitAnswer).toHaveBeenCalledWith("resilience", true);
  });

  it("CustomFlashcardView ignores Space shortcut when focus is on a button and flips card when Space is pressed outside buttons", () => {
    const onRate = vi.fn();
    const card: CustomListPracticeCardResponse = {
      cardId: "card-fc-1",
      listItemId: "item-3",
      cardType: "FLASHCARD",
      source: "DETERMINISTIC",
      difficulty: "B2",
      partOfSpeech: "adjective",
      phoneticUk: "/rɪˈzɪl.i.ənt/",
      promptText: "resilient",
      options: [],
      masteryLevel: "NEW",
      flashcardBack: {
        targetWord: "resilient",
        definitionEn: "able to recover quickly",
        definitionVn: "kiên cường",
        projectedIntervals: {
          AGAIN: "4 giờ",
          HARD: "1 ngày",
          GOOD: "1 ngày",
          EASY: "4 ngày",
        },
      },
    };

    render(
      <CustomFlashcardView card={card} submitting={false} onRate={onRate} />
    );

    const ukBtn = screen.getByText(/\/rɪˈzɪl\.i\.ənt\//i).closest("button");
    expect(ukBtn).not.toBeNull();
    fireEvent.keyDown(ukBtn!, { code: "Space", key: " " });
    expect(screen.queryByText("kiên cường")).not.toBeInTheDocument();

    fireEvent.keyDown(document.body, { code: "Space", key: " " });
    expect(screen.getByText(/kiên cường/i)).toBeInTheDocument();
  });
});
