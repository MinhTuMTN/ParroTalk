package com.parrotalk.backend.constant.ielts;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum IeltsQuestionType {
    // Task 1 Academic
    LINE_GRAPH(IeltsTaskType.TASK_1, true, false),
    BAR_CHART(IeltsTaskType.TASK_1, true, false),
    PIE_CHART(IeltsTaskType.TASK_1, true, false),
    TABLE(IeltsTaskType.TASK_1, true, false),
    PROCESS_DIAGRAM(IeltsTaskType.TASK_1, true, false),
    MAP(IeltsTaskType.TASK_1, true, false),
    MIXED_CHARTS(IeltsTaskType.TASK_1, true, false),

    // Task 1 General Training
    FORMAL_LETTER(IeltsTaskType.TASK_1, false, true),
    SEMI_FORMAL_LETTER(IeltsTaskType.TASK_1, false, true),
    INFORMAL_LETTER(IeltsTaskType.TASK_1, false, true),

    // Task 2 (Both Academic & General Training)
    OPINION(IeltsTaskType.TASK_2, true, true),
    DISCUSSION(IeltsTaskType.TASK_2, true, true),
    ADVANTAGES_DISADVANTAGES(IeltsTaskType.TASK_2, true, true),
    PROBLEM_SOLUTION(IeltsTaskType.TASK_2, true, true),
    TWO_PART_QUESTION(IeltsTaskType.TASK_2, true, true);

    private final IeltsTaskType taskType;
    private final boolean academicAllowed;
    private final boolean generalTrainingAllowed;

    public boolean isValidFor(IeltsModule module, IeltsTaskType targetTaskType) {
        if (module == null || targetTaskType == null || this.taskType != targetTaskType) {
            return false;
        }
        return module == IeltsModule.ACADEMIC ? academicAllowed : generalTrainingAllowed;
    }
}
