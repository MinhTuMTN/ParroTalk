-- Migration: Add sense duplicate pointer and related words JSONB (idempotent)

ALTER TABLE vocabulary_senses
    ADD COLUMN IF NOT EXISTS duplicate_of_sense_id UUID NULL
        REFERENCES vocabulary_senses(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS related_words_json JSONB NOT NULL DEFAULT '[]'::jsonb;

CREATE INDEX IF NOT EXISTS idx_vocabulary_senses_duplicate_of
    ON vocabulary_senses (duplicate_of_sense_id)
    WHERE duplicate_of_sense_id IS NOT NULL;
