-- V29: 知识审核流与版本管理
-- 库: db_ai
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V29__knowledge_review_version.sql
-- 说明: review_status 默认 published，保证历史知识条目行为不变（仍可被 RAG 检索）。

SET NAMES utf8mb4;
USE db_ai;

-- 1) 审核状态
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_ai' AND TABLE_NAME = 'knowledge_base' AND COLUMN_NAME = 'review_status');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `knowledge_base` ADD COLUMN `review_status` VARCHAR(16) NOT NULL DEFAULT ''published'' COMMENT ''审核状态：draft-草稿, pending-待审核, published-已发布'' AFTER `status`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2) 当前版本号
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_ai' AND TABLE_NAME = 'knowledge_base' AND COLUMN_NAME = 'version');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `knowledge_base` ADD COLUMN `version` INT NOT NULL DEFAULT 1 COMMENT ''当前版本号'' AFTER `review_status`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3) 审核意见（驳回原因）
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_ai' AND TABLE_NAME = 'knowledge_base' AND COLUMN_NAME = 'review_remark');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `knowledge_base` ADD COLUMN `review_remark` VARCHAR(500) DEFAULT NULL COMMENT ''审核意见/驳回原因'' AFTER `version`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 4) 版本历史表（每次发布/回滚都留一份快照）
CREATE TABLE IF NOT EXISTS `knowledge_version` (
    `id` BIGINT NOT NULL COMMENT '版本记录ID',
    `knowledge_id` BIGINT NOT NULL COMMENT '知识条目ID',
    `version` INT NOT NULL COMMENT '版本号',
    `question` VARCHAR(500) DEFAULT NULL COMMENT '标准问法（快照）',
    `answer` TEXT COMMENT '答案（快照）',
    `category` VARCHAR(64) DEFAULT NULL COMMENT '分类（快照）',
    `keywords` VARCHAR(500) DEFAULT NULL COMMENT '关键词（快照）',
    `status` INT DEFAULT NULL COMMENT '启用状态（快照）',
    `review_status` VARCHAR(16) DEFAULT NULL COMMENT '审核状态（快照）',
    `change_type` VARCHAR(16) DEFAULT NULL COMMENT '变更类型：publish-发布, rollback-回滚',
    `operator` VARCHAR(64) DEFAULT NULL COMMENT '操作人',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
    PRIMARY KEY (`id`),
    KEY `idx_kv_knowledge_id` (`knowledge_id`),
    KEY `idx_kv_version` (`knowledge_id`, `version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识条目版本历史表';

-- 5) 存量已发布条目补一条 v1 快照（幂等：有快照则跳过）
INSERT INTO `knowledge_version`
    (`id`, `knowledge_id`, `version`, `question`, `answer`, `category`, `keywords`, `status`, `review_status`, `change_type`, `operator`)
SELECT k.`id` + 900000000000000000, k.`id`, 1, k.`question`, k.`answer`, k.`category`, k.`keywords`,
       k.`status`, k.`review_status`, 'publish', 'system'
FROM `knowledge_base` k
WHERE NOT EXISTS (SELECT 1 FROM `knowledge_version` v WHERE v.`knowledge_id` = k.`id`);

SELECT CONCAT('知识审核字段就绪，知识条目总数=', COUNT(*)) AS result FROM `knowledge_base`;
