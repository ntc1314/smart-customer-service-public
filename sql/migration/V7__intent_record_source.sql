-- V7: add source column to intent_record to distinguish LLM answers from TF-IDF fallback
-- Task: TASK-007 (LLM + TF-IDF dual channel with automatic degradation)
--
-- Idempotent by design. Safe to run repeatedly, and safe on both execution paths:
--   Path A (fresh init): mounted into /docker-entrypoint-initdb.d/ via docker-compose.yml
--   Path B (existing volume): run manually with
--     docker exec -i scs-mysql mysql -uroot -proot123 db_ai < sql/migration/V7__intent_record_source.sql
--   NOTE: use Git Bash shell redirection (<). Do NOT use PowerShell Get-Content pipes.

USE db_ai;

-- add column only when absent
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_ai'
      AND TABLE_NAME = 'intent_record'
      AND COLUMN_NAME = 'source'
);

SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE intent_record ADD COLUMN source VARCHAR(16) NULL COMMENT ''answer channel: LLM or TFIDF''',
    'SELECT 1');

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- add index only when absent
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_ai'
      AND TABLE_NAME = 'intent_record'
      AND INDEX_NAME = 'idx_intent_record_source'
);

SET @idx_ddl := IF(@idx_exists = 0,
    'CREATE INDEX idx_intent_record_source ON intent_record (source)',
    'SELECT 1');

PREPARE stmt2 FROM @idx_ddl;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;
