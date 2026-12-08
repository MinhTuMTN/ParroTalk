-- Migration: Add reading_tests and reading_sessions tables for IELTS Reading Practice
CREATE TABLE IF NOT EXISTS reading_tests (
    id                       UUID PRIMARY KEY,
    owner_id                 UUID REFERENCES users(id) ON DELETE SET NULL,
    title                    VARCHAR(300) NOT NULL,
    description              TEXT,
    test_type                VARCHAR(32) NOT NULL DEFAULT 'ACADEMIC' CHECK (test_type IN ('ACADEMIC', 'GENERAL_TRAINING')),
    visibility               VARCHAR(16) NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    status                   VARCHAR(32) NOT NULL DEFAULT 'READY' CHECK (status IN ('PENDING_REVIEW', 'READY')),
    source_type              VARCHAR(32) NOT NULL DEFAULT 'TEXT_PASTE' CHECK (source_type IN ('SYSTEM_SEED', 'PDF_UPLOAD', 'DOCX_UPLOAD', 'TXT_UPLOAD', 'TEXT_PASTE', 'ADMIN_CREATED')),
    source_file_name         VARCHAR(255),
    passage_count            INT NOT NULL DEFAULT 1,
    total_questions          INT NOT NULL DEFAULT 0,
    recommended_time_minutes INT NOT NULL DEFAULT 60,
    answer_source            VARCHAR(32) NOT NULL DEFAULT 'MISSING' CHECK (answer_source IN ('CURATED', 'EXTRACTED', 'USER_PROVIDED', 'AI_GENERATED', 'MISSING')),
    system_seed              BOOLEAN NOT NULL DEFAULT FALSE,
    seed_slug                VARCHAR(120) UNIQUE,
    passages_json            TEXT NOT NULL,
    question_groups_json     TEXT NOT NULL,
    answer_key_json          TEXT,
    question_type_tags       VARCHAR(500),
    created_at               TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at               TIMESTAMP,
    is_deleted               BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_reading_tests_visibility_created
    ON reading_tests(visibility, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_reading_tests_owner_created
    ON reading_tests(owner_id, created_at DESC);

CREATE TABLE IF NOT EXISTS reading_sessions (
    id                      UUID PRIMARY KEY,
    user_id                 UUID REFERENCES users(id) ON DELETE CASCADE,
    guest_token             VARCHAR(120),
    test_id                 UUID NOT NULL REFERENCES reading_tests(id) ON DELETE CASCADE,
    mode                    VARCHAR(24) NOT NULL CHECK (mode IN ('EXAM', 'DICTIONARY')),
    timer_mode              VARCHAR(24) NOT NULL DEFAULT 'COUNTDOWN' CHECK (timer_mode IN ('COUNTDOWN', 'COUNTUP', 'UNTIMED')),
    selected_passages_json  TEXT NOT NULL,
    time_limit_seconds      INT,
    elapsed_seconds         INT NOT NULL DEFAULT 0,
    status                  VARCHAR(24) NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS', 'SUBMITTED', 'ABANDONED')),
    user_answers_json       TEXT,
    review_flags_json       TEXT,
    highlights_json         TEXT,
    ui_preferences_json     TEXT,
    correct_count           INT,
    total_questions         INT,
    accuracy_percent        DOUBLE PRECISION,
    estimated_band          DOUBLE PRECISION,
    grading_result_json     TEXT,
    submitted_at            TIMESTAMP,
    created_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP,
    is_deleted              BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_reading_sessions_user_created
    ON reading_sessions(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_reading_sessions_test
    ON reading_sessions(test_id);
CREATE INDEX IF NOT EXISTS idx_reading_sessions_guest
    ON reading_sessions(guest_token);
