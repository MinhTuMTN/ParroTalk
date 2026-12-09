-- Migration: Add lesson_study_notes table for AI-generated vocabulary & sentence structure takeaways
CREATE TABLE IF NOT EXISTS lesson_study_notes (
    id                UUID PRIMARY KEY,
    lesson_id         UUID NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
    target_language   VARCHAR(16) NOT NULL DEFAULT 'vi',
    status            VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'GENERATING', 'READY', 'FAILED', 'STALE')),
    content_json      TEXT,
    segments_checksum VARCHAR(64),
    provider          VARCHAR(64),
    model             VARCHAR(120),
    error_message     TEXT,
    generated_at      TIMESTAMP,
    created_at        TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        TIMESTAMP,
    is_deleted        BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_lesson_study_notes_lesson_lang UNIQUE (lesson_id, target_language)
);

CREATE INDEX IF NOT EXISTS idx_lesson_study_notes_lesson
    ON lesson_study_notes(lesson_id);
