-- V3 工单转派：为 work_order 增加转派原因列
-- MySQL 8.0 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 守卫保证可重复执行

USE db_workorder;

SET @col_exists = (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_workorder'
      AND TABLE_NAME = 'work_order'
      AND COLUMN_NAME = 'transfer_reason'
);

SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE work_order ADD COLUMN transfer_reason VARCHAR(500) NULL COMMENT ''转派原因''',
    'SELECT ''transfer_reason 已存在，跳过'' AS msg'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
