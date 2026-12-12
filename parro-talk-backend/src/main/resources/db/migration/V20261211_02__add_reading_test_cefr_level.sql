ALTER TABLE reading_tests
    ADD COLUMN IF NOT EXISTS cefr_level VARCHAR(16);

CREATE INDEX IF NOT EXISTS idx_reading_tests_public_cefr
    ON reading_tests(visibility, status, cefr_level, created_at DESC);
