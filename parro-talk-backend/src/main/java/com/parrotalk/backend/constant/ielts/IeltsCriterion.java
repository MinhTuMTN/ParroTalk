package com.parrotalk.backend.constant.ielts;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum IeltsCriterion {
    TA_TR("Task Achievement / Task Response", "Đáp ứng yêu cầu đề bài"),
    CC("Coherence & Cohesion", "Mạch lạc và liên kết"),
    LR("Lexical Resource", "Vốn từ vựng"),
    GRA("Grammatical Range & Accuracy", "Đa dạng và chính xác ngữ pháp");

    private final String nameEn;
    private final String nameVn;
}
