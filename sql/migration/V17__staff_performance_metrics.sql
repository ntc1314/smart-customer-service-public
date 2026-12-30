-- V17: 客服性能指标字段（I2 动态负载均衡）
-- avg_response_time: 平均响应时长(秒)，越小越好，默认 30（中等水平）
-- satisfaction_score: 满意度评分(0-5)，越大越好，默认 3.0
-- 加权分配公式: weight = (1 / avg_response_time) * satisfaction_score
-- 定时任务每小时根据已关闭会话自动更新这两个值

SET NAMES utf8mb4;
-- initdb.d 场景无默认库，显式指定目标库，保证 DATABASE() 取到正确 schema
USE db_staff;

SELECT '=== V17: staff.avg_response_time + satisfaction_score ===' AS '';

SET @dbname = DATABASE();
SET @tablename = 'staff';

-- avg_response_time
SET @colname = 'avg_response_time';
SET @preparedStatement = (SELECT IF(
  (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @colname) > 0,
  'SELECT 1',
  'ALTER TABLE staff ADD COLUMN avg_response_time DOUBLE NOT NULL DEFAULT 30.0 COMMENT ''平均响应时长(秒),越小越快,默认30'' AFTER online_status'
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- satisfaction_score
SET @colname = 'satisfaction_score';
SET @preparedStatement = (SELECT IF(
  (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @colname) > 0,
  'SELECT 1',
  'ALTER TABLE staff ADD COLUMN satisfaction_score DOUBLE NOT NULL DEFAULT 3.0 COMMENT ''满意度评分(0-5),越高越好,默认3.0'' AFTER avg_response_time'
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- 验证
SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT, COLUMN_COMMENT
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = 'db_staff' AND TABLE_NAME = 'staff' AND COLUMN_NAME IN ('avg_response_time', 'satisfaction_score');
