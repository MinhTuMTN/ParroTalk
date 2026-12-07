package com.parrotalk.backend.constant.ielts;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum IeltsTaskType {
    TASK_1(150, 20),
    TASK_2(250, 40);

    private final int minWords;
    private final int recommendedMinutes;
}
