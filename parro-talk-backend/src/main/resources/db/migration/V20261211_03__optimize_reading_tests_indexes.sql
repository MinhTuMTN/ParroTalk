CREATE INDEX IF NOT EXISTS idx_reading_tests_public_ready_created
    ON reading_tests (created_at DESC, id DESC)
    WHERE is_deleted = FALSE AND visibility = 'PUBLIC' AND status = 'READY';

CREATE INDEX IF NOT EXISTS idx_reading_tests_public_ready_category
    ON reading_tests (category, created_at DESC, id DESC)
    WHERE is_deleted = FALSE AND visibility = 'PUBLIC' AND status = 'READY';

CREATE INDEX IF NOT EXISTS idx_reading_tests_public_ready_cefr
    ON reading_tests (UPPER(cefr_level), created_at DESC, id DESC)
    WHERE is_deleted = FALSE AND visibility = 'PUBLIC' AND status = 'READY';

CREATE INDEX IF NOT EXISTS idx_reading_tests_public_ready_type
    ON reading_tests (test_type, created_at DESC, id DESC)
    WHERE is_deleted = FALSE AND visibility = 'PUBLIC' AND status = 'READY';
