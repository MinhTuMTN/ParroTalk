-- Migration: Add SM-2 SRS columns to user_vocabulary_list_progress

ALTER TABLE user_vocabulary_list_progress
    ADD COLUMN IF NOT EXISTS ease_factor DOUBLE PRECISION NOT NULL DEFAULT 2.5,
    ADD COLUMN IF NOT EXISTS interval_days INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS repetitions INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS lapses INTEGER NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_user_vocab_list_progress_user_next_review
    ON user_vocabulary_list_progress(user_id, list_id, next_review_at);
