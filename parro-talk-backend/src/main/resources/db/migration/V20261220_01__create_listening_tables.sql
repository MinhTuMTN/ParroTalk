-- Migration: Add listening_tests and listening_sessions tables for IDP/Inspera-style IELTS Listening Practice
CREATE TABLE IF NOT EXISTS listening_tests (
    id                       UUID PRIMARY KEY,
    owner_id                 UUID REFERENCES users(id) ON DELETE SET NULL,
    title                    VARCHAR(300) NOT NULL,
    visibility               VARCHAR(16) NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    status                   VARCHAR(32) NOT NULL DEFAULT 'READY' CHECK (status IN ('PENDING_REVIEW', 'READY')),
    source_type              VARCHAR(32) NOT NULL DEFAULT 'AUDIO_UPLOAD' CHECK (source_type IN ('SYSTEM_SEED', 'AUDIO_UPLOAD', 'PDF_UPLOAD', 'DOCX_UPLOAD', 'TXT_UPLOAD', 'TEXT_PASTE', 'ADMIN_CREATED')),
    source_file_name         VARCHAR(255),
    audio_mode               VARCHAR(24) NOT NULL DEFAULT 'SINGLE_COMBINED' CHECK (audio_mode IN ('SINGLE_COMBINED', 'PER_PART')),
    audio_url                TEXT,
    audio_duration_seconds   INT NOT NULL DEFAULT 0,
    part_count               INT NOT NULL DEFAULT 4,
    total_questions          INT NOT NULL DEFAULT 0,
    recommended_time_minutes INT NOT NULL DEFAULT 32,
    answer_source            VARCHAR(32) NOT NULL DEFAULT 'MISSING' CHECK (answer_source IN ('CURATED', 'EXTRACTED', 'USER_PROVIDED', 'AI_GENERATED', 'MISSING')),
    transcript_status        VARCHAR(24) NOT NULL DEFAULT 'NONE' CHECK (transcript_status IN ('NONE', 'PROCESSING', 'READY', 'FAILED')),
    system_seed              BOOLEAN NOT NULL DEFAULT FALSE,
    seed_slug                VARCHAR(120) UNIQUE,
    parts_json               TEXT NOT NULL,
    question_groups_json     TEXT NOT NULL,
    answer_key_json          TEXT,
    question_type_tags       VARCHAR(500),
    category                 VARCHAR(120),
    cefr_level               VARCHAR(16),
    created_at               TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at               TIMESTAMP,
    is_deleted               BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_listening_tests_visibility_created
    ON listening_tests(visibility, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_listening_tests_owner_created
    ON listening_tests(owner_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_listening_tests_public_category
    ON listening_tests(visibility, status, category, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_listening_tests_public_cefr
    ON listening_tests(visibility, status, cefr_level, created_at DESC);

CREATE TABLE IF NOT EXISTS listening_sessions (
    id                     UUID PRIMARY KEY,
    user_id                UUID REFERENCES users(id) ON DELETE CASCADE,
    test_id                UUID NOT NULL REFERENCES listening_tests(id) ON DELETE CASCADE,
    mode                   VARCHAR(24) NOT NULL CHECK (mode IN ('EXAM', 'PRACTICE')),
    timer_mode             VARCHAR(24) NOT NULL DEFAULT 'COUNTDOWN' CHECK (timer_mode IN ('COUNTDOWN', 'COUNTUP', 'UNTIMED')),
    selected_parts_json    TEXT NOT NULL,
    time_limit_seconds     INT,
    elapsed_seconds        INT NOT NULL DEFAULT 0,
    audio_position_seconds DOUBLE PRECISION NOT NULL DEFAULT 0,
    active_part_number     INT NOT NULL DEFAULT 1,
    audio_completed        BOOLEAN NOT NULL DEFAULT FALSE,
    status                 VARCHAR(24) NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS', 'SUBMITTED', 'ABANDONED')),
    user_answers_json      TEXT,
    review_flags_json      TEXT,
    highlights_json        TEXT,
    free_notes_json        TEXT,
    ui_preferences_json    TEXT,
    correct_count          INT,
    total_questions        INT,
    accuracy_percent       DOUBLE PRECISION,
    estimated_band         DOUBLE PRECISION,
    grading_result_json    TEXT,
    submitted_at           TIMESTAMP,
    created_at             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at             TIMESTAMP,
    is_deleted             BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_listening_sessions_user_created
    ON listening_sessions(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_listening_sessions_test
    ON listening_sessions(test_id);
