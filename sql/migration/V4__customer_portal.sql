-- V4 客户门户查询索引
-- 注意：两个索引分别在 db_workorder 和 db_chat 两个库，必须各自 USE
-- MySQL 8.0 不支持 CREATE INDEX IF NOT EXISTS，用 information_schema 守卫保证可重复执行

-- ---------- db_workorder.work_order ----------
USE db_workorder;

SET @idx_exists = (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_workorder'
      AND TABLE_NAME = 'work_order'
      AND INDEX_NAME = 'idx_work_order_customer_id'
);

SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_work_order_customer_id ON work_order (customer_id)',
    'SELECT ''idx_work_order_customer_id 已存在，跳过'' AS msg'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- db_chat.chat_session ----------
USE db_chat;

SET @idx_exists = (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND INDEX_NAME = 'idx_chat_session_customer_id'
);

SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_chat_session_customer_id ON chat_session (customer_id)',
    'SELECT ''idx_chat_session_customer_id 已存在，跳过'' AS msg'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
