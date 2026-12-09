package com.parrotalk.backend.constant;

/**
 * Lifecycle status for AI-generated lesson study notes.
 */
public enum LessonStudyNoteStatus {
    PENDING,
    GENERATING,
    READY,
    FAILED,
    STALE
}
