-- V16: 客户 VIP 等级字段（I1 智能排队加权 FIFO）
-- 0=普通客户(默认) / 1=银卡 / 2=金卡 / 3=钻石
-- 加权打分公式: score = waitSeconds * 1.0 + vipLevel * 60
-- 即钻石等同多等 3 分钟、金卡 2 分钟、银卡 1 分钟

SET NAMES utf8mb4;
-- initdb.d 场景无默认库，显式指定目标库，保证 DATABASE() 取到正确 schema
USE db_customer;

SELECT '=== V16: customer.vip_level ===' AS '';

-- 仅当列不存在时添加（幂等）
SET @dbname = DATABASE();
SET @tablename = 'customer';

SET @colname = 'vip_level';
SET @preparedStatement = (SELECT IF(
  (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @colname) > 0,
  'SELECT 1',
  'ALTER TABLE customer ADD COLUMN vip_level TINYINT NOT NULL DEFAULT 0 COMMENT ''VIP等级:0普通/1银/2金/3钻石'' AFTER email'
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- 验证
SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT, COLUMN_COMMENT
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = 'db_customer' AND TABLE_NAME = 'customer' AND COLUMN_NAME = 'vip_level';
