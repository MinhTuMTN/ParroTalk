-- Migration: Add IELTS Writing prompts, tests, and submissions tables

CREATE TABLE IF NOT EXISTS ielts_writing_prompts (
    id                      UUID PRIMARY KEY,
    slug                    VARCHAR(120) UNIQUE,
    module                  VARCHAR(20) NOT NULL CHECK (module IN ('ACADEMIC', 'GENERAL_TRAINING')),
    task_type               VARCHAR(16) NOT NULL CHECK (task_type IN ('TASK_1', 'TASK_2')),
    question_type           VARCHAR(40) NOT NULL CHECK (question_type IN (
        'LINE_GRAPH', 'BAR_CHART', 'PIE_CHART', 'TABLE', 'PROCESS_DIAGRAM', 'MAP', 'MIXED_CHARTS',
        'FORMAL_LETTER', 'SEMI_FORMAL_LETTER', 'INFORMAL_LETTER',
        'OPINION', 'DISCUSSION', 'ADVANTAGES_DISADVANTAGES', 'PROBLEM_SOLUTION', 'TWO_PART_QUESTION'
    )),
    title                   VARCHAR(255) NOT NULL,
    topic                   VARCHAR(100) NOT NULL,
    prompt_text             TEXT NOT NULL,
    bullet_points_json      TEXT,
    expected_tone           VARCHAR(32),
    image_url               VARCHAR(1000),
    chart_config_json       TEXT,
    visual_data_spec_json   TEXT,
    min_words               INT NOT NULL,
    recommended_minutes     INT NOT NULL,
    source                  VARCHAR(24) NOT NULL DEFAULT 'CURATED' CHECK (source IN ('CURATED', 'USER_CUSTOM')),
    created_by_user_id      UUID REFERENCES users(id) ON DELETE SET NULL,
    is_published            BOOLEAN NOT NULL DEFAULT TRUE,
    difficulty_band         VARCHAR(16),
    coaching_cache_json     TEXT,
    created_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP,
    is_deleted              BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_ielts_prompts_filter
    ON ielts_writing_prompts(module, task_type, question_type, is_published);
CREATE INDEX IF NOT EXISTS idx_ielts_prompts_creator
    ON ielts_writing_prompts(created_by_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS ielts_writing_tests (
    id                      UUID PRIMARY KEY,
    user_id                 UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    module                  VARCHAR(20) NOT NULL CHECK (module IN ('ACADEMIC', 'GENERAL_TRAINING')),
    test_mode               VARCHAR(20) NOT NULL CHECK (test_mode IN ('SINGLE_TASK', 'FULL_TEST')),
    practice_mode           VARCHAR(20) NOT NULL CHECK (practice_mode IN ('PRACTICE', 'STRICT_EXAM')),
    status                  VARCHAR(24) NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS', 'GRADED')),
    time_limit_seconds      INT,
    elapsed_seconds         INT NOT NULL DEFAULT 0,
    task1_band              DOUBLE PRECISION,
    task2_band              DOUBLE PRECISION,
    overall_writing_band    DOUBLE PRECISION,
    completed_at            TIMESTAMP,
    created_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP,
    is_deleted              BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_ielts_tests_user_created
    ON ielts_writing_tests(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS ielts_writing_submissions (
    id                      UUID PRIMARY KEY,
    user_id                 UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    test_id                 UUID REFERENCES ielts_writing_tests(id) ON DELETE SET NULL,
    prompt_id               UUID NOT NULL REFERENCES ielts_writing_prompts(id) ON DELETE CASCADE,
    parent_submission_id    UUID REFERENCES ielts_writing_submissions(id) ON DELETE SET NULL,
    revision_number         INT NOT NULL DEFAULT 1,
    practice_mode           VARCHAR(20) NOT NULL DEFAULT 'PRACTICE' CHECK (practice_mode IN ('PRACTICE', 'STRICT_EXAM')),
    feedback_language       VARCHAR(8) NOT NULL DEFAULT 'vi',
    essay_text              TEXT NOT NULL DEFAULT '',
    content_hash            VARCHAR(64),
    status                  VARCHAR(24) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'GRADING', 'GRADED', 'FAILED')),
    word_count              INT NOT NULL DEFAULT 0,
    net_word_count          INT NOT NULL DEFAULT 0,
    time_spent_seconds      INT NOT NULL DEFAULT 0,
    ta_tr_band              INT,
    cc_band                 INT,
    lr_band                 INT,
    gra_band                INT,
    overall_band            DOUBLE PRECISION,
    nlp_metrics_json        TEXT,
    grading_result_json     TEXT,
    model_used              VARCHAR(120),
    billed_to_quota         BOOLEAN NOT NULL DEFAULT FALSE,
    graded_at               TIMESTAMP,
    created_at              TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP,
    is_deleted              BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_ielts_submissions_user_created
    ON ielts_writing_submissions(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_ielts_submissions_dedup
    ON ielts_writing_submissions(user_id, prompt_id, content_hash, status);
CREATE INDEX IF NOT EXISTS idx_ielts_submissions_quota
    ON ielts_writing_submissions(user_id, billed_to_quota, graded_at);
CREATE INDEX IF NOT EXISTS idx_ielts_submissions_test
    ON ielts_writing_submissions(test_id);
CREATE INDEX IF NOT EXISTS idx_ielts_submissions_parent
    ON ielts_writing_submissions(parent_submission_id);
