-- Migration: Drop unused description column from reading_tests
ALTER TABLE reading_tests
    DROP COLUMN IF EXISTS description;
