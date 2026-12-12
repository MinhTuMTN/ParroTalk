-- Production DB Cleanup Script: Stale In-Progress Drafts on Retried Lessons
--
-- Purpose:
--   Clean up stale user_lesson_draft_segment rows and reset unsubmitted
--   user_lesson_progress rows for lessons that have been retried/re-transcribed
--   (identified by having at least one soft-deleted row in transcription_segments
--   where is_deleted = TRUE).
--
-- Why we check drafts AND user_lesson_history (not just last_progress < 1.0):
--   - In LessonProgressService.submitLesson(), all user_lesson_draft_segment rows
--     are deleted upon successful lesson submission.
--   - A user who reached 100% (last_progress = 1.0) on an old lesson OR after
--     migration without submitting still has rows in user_lesson_draft_segment.
--   - Any row in user_lesson_draft_segment on a retried lesson is therefore an
--     unsubmitted attempt and should be cleared.
--
-- Safety guarantees:
--   - NEVER modifies user_lesson_history or user_lesson_answer_detail.
--   - NEVER resets user_lesson_progress rows that have last_progress >= 1.0
--     and have NO unsubmitted drafts (or already have a user_lesson_history record).
--
-- Usage:
--   1. Run Section 1 (Read-Only Preview) first to inspect affected row counts.
--   2. Run Section 2 (Transaction-Wrapped Cleanup) once preview counts look expected.

-- ============================================================================
-- Section 1: Read-Only Preview (safe to run without modifying any data)
-- ============================================================================
WITH retried_lessons AS (
    SELECT DISTINCT lesson_id
    FROM transcription_segments
    WHERE is_deleted = TRUE
),
stale_drafts AS (
    SELECT ulds.user_id, ulds.lesson_id, ulds.dictation_mode
    FROM user_lesson_draft_segment ulds
    INNER JOIN retried_lessons rl
        ON rl.lesson_id = ulds.lesson_id
),
stale_progress AS (
    SELECT
        ulp.user_id,
        ulp.lesson_id,
        ulp.dictation_mode
    FROM user_lesson_progress ulp
    INNER JOIN retried_lessons rl
        ON rl.lesson_id = ulp.lesson_id
    WHERE ulp.last_progress < 1.0
       OR (
           EXISTS (
               SELECT 1
               FROM stale_drafts sd
               WHERE sd.user_id = ulp.user_id
                 AND sd.lesson_id = ulp.lesson_id
                 AND sd.dictation_mode = ulp.dictation_mode
           )
           AND NOT EXISTS (
               SELECT 1
               FROM user_lesson_history ulh
               WHERE ulh.user_id = ulp.user_id
                 AND ulh.lesson_id = ulp.lesson_id
                 AND ulh.dictation_mode = ulp.dictation_mode
           )
       )
)
SELECT
    (SELECT COUNT(*) FROM retried_lessons) AS retried_lesson_count,
    (SELECT COUNT(*) FROM stale_progress) AS affected_in_progress_rows,
    (SELECT COUNT(*) FROM stale_drafts) AS affected_draft_segment_rows;

-- ============================================================================
-- Section 2: Transaction-Wrapped Cleanup
-- ============================================================================
BEGIN;

-- 1) Reset unsubmitted user_lesson_progress rows on retried lessons to the first
--    active segment (run BEFORE deleting drafts so we can detect last_progress = 1.0
--    rows that still have unsubmitted drafts and no completion history).
WITH retried_lessons AS (
    SELECT DISTINCT lesson_id
    FROM transcription_segments
    WHERE is_deleted = TRUE
),
first_active_segment AS (
    SELECT DISTINCT ON (ts.lesson_id)
        ts.lesson_id,
        ts.id AS first_segment_id
    FROM transcription_segments ts
    INNER JOIN retried_lessons rl
        ON rl.lesson_id = ts.lesson_id
    WHERE ts.is_deleted = FALSE
    ORDER BY ts.lesson_id, ts.display_order ASC, ts.created_at ASC
)
UPDATE user_lesson_progress ulp
SET
    last_progress = 0.0,
    total_segments_completed = 0,
    current_segment_id = fas.first_segment_id,
    updated_at = NOW()
FROM retried_lessons rl
LEFT JOIN first_active_segment fas
    ON fas.lesson_id = rl.lesson_id
WHERE ulp.lesson_id = rl.lesson_id
  AND (
      ulp.last_progress < 1.0
      OR (
          EXISTS (
              SELECT 1
              FROM user_lesson_draft_segment ulds
              WHERE ulds.user_id = ulp.user_id
                AND ulds.lesson_id = ulp.lesson_id
                AND ulds.dictation_mode = ulp.dictation_mode
          )
          AND NOT EXISTS (
              SELECT 1
              FROM user_lesson_history ulh
              WHERE ulh.user_id = ulp.user_id
                AND ulh.lesson_id = ulp.lesson_id
                AND ulh.dictation_mode = ulp.dictation_mode
          )
      )
  );

-- 2) Delete ALL stale draft segments on retried lessons (any remaining draft row
--    is an unsubmitted attempt; submitted lessons already had drafts cleared).
WITH retried_lessons AS (
    SELECT DISTINCT lesson_id
    FROM transcription_segments
    WHERE is_deleted = TRUE
)
DELETE FROM user_lesson_draft_segment ulds
USING retried_lessons rl
WHERE ulds.lesson_id = rl.lesson_id;

COMMIT;
