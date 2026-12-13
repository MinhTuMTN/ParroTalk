-- Migration: Deduplicate existing IN_PROGRESS reading sessions and enforce one active session per (user_id, test_id)
DELETE FROM reading_sessions
WHERE id IN (
    SELECT id
    FROM (
        SELECT id,
               ROW_NUMBER() OVER (
                   PARTITION BY user_id, test_id
                   ORDER BY COALESCE(updated_at, created_at) DESC, id DESC
               ) AS rn
        FROM reading_sessions
        WHERE status = 'IN_PROGRESS'
          AND is_deleted = false
          AND user_id IS NOT NULL
    ) ranked
    WHERE ranked.rn > 1
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_reading_sessions_user_test_in_progress
    ON reading_sessions (user_id, test_id)
    WHERE status = 'IN_PROGRESS' AND is_deleted = false AND user_id IS NOT NULL;
