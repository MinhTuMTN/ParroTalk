ALTER TABLE reading_tests
    ADD COLUMN IF NOT EXISTS category VARCHAR(120);

CREATE INDEX IF NOT EXISTS idx_reading_tests_public_category
    ON reading_tests(visibility, status, category, created_at DESC);
