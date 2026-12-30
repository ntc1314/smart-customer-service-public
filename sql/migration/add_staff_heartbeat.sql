-- 客服在线状态心跳机制（2026-09-02）
--
-- 背景：online_status 只由客服手动切换，客服直接关闭浏览器时状态会一直停留在 online，
--       新的客户会话仍会被分配给一个已经离开的客服。
-- 方案：客服端登录后每 30 秒上报一次心跳，写入 last_heartbeat；
--       后端判定心跳超过 90 秒视为离线：
--         1) 查询可用客服池时过滤掉心跳过期的（实时生效，不等定时任务）；
--         2) 定时任务把心跳过期的 online 客服自动置为 offline（让前端显示与真实一致）。
--
-- 说明：MySQL 8 不支持 ADD COLUMN IF NOT EXISTS（那是 MariaDB 语法），
--       这里改用 information_schema 判断 + 动态 SQL，保证可重复执行。
-- 执行方式（注意字符集）：
--   docker cp sql/migration/add_staff_heartbeat.sql scs-mysql:/tmp/
--   docker exec scs-mysql sh -c 'mysql --default-character-set=utf8mb4 -uroot -proot123 -D db_staff < /tmp/add_staff_heartbeat.sql'

SET @db_name := 'db_staff';
SET @tbl_name := 'staff';

-- 1) 新增 last_heartbeat 字段
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = @tbl_name AND COLUMN_NAME = 'last_heartbeat');
SET @sql_add_col := IF(@col_exists = 0,
    'ALTER TABLE `staff` ADD COLUMN `last_heartbeat` datetime DEFAULT NULL COMMENT ''最近一次心跳时间，用于判定客服是否真实在线'' AFTER `last_assign_time`',
    'SELECT ''last_heartbeat 已存在，跳过'' AS skip_reason');
PREPARE stmt1 FROM @sql_add_col;
EXECUTE stmt1;
DEALLOCATE PREPARE stmt1;

-- 2) 新增索引，便于定时任务按「在线状态 + 心跳时间」扫描
SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = @tbl_name AND INDEX_NAME = 'idx_staff_heartbeat');
SET @sql_add_idx := IF(@idx_exists = 0,
    'ALTER TABLE `staff` ADD INDEX `idx_staff_heartbeat` (`online_status`, `last_heartbeat`)',
    'SELECT ''idx_staff_heartbeat 已存在，跳过'' AS skip_reason');
PREPARE stmt2 FROM @sql_add_idx;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;
