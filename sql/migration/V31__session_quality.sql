-- V31: 会话质检与评分卡（规则质检 + 人工复核）
-- 库: db_chat
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V31__session_quality.sql

SET NAMES utf8mb4;
USE db_chat;

CREATE TABLE IF NOT EXISTS `session_quality` (
    `id` BIGINT NOT NULL COMMENT '质检记录ID',
    `session_id` VARCHAR(64) NOT NULL COMMENT '会话UUID',
    `staff_id` BIGINT DEFAULT NULL COMMENT '客服ID',
    `staff_name` VARCHAR(64) DEFAULT NULL COMMENT '客服姓名',
    `customer_id` BIGINT DEFAULT NULL COMMENT '客户ID',
    `customer_name` VARCHAR(64) DEFAULT NULL COMMENT '客户姓名',
    `total_score` INT NOT NULL DEFAULT 100 COMMENT '质检总分（0-100）',
    `grade` VARCHAR(16) DEFAULT NULL COMMENT '等级：excellent/good/pass/fail',
    `issue_count` INT NOT NULL DEFAULT 0 COMMENT '问题项数量',
    `issues` TEXT COMMENT '问题项（JSON数组，含 messageId 可定位到具体消息）',
    `satisfaction` INT DEFAULT NULL COMMENT '客户满意度（1-5，可空）',
    `review_status` VARCHAR(16) NOT NULL DEFAULT 'pending' COMMENT '复核状态：pending-待复核, reviewed-已复核',
    `reviewer` VARCHAR(64) DEFAULT NULL COMMENT '复核人',
    `review_remark` VARCHAR(500) DEFAULT NULL COMMENT '复核意见',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '质检时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_quality_session` (`session_id`),
    KEY `idx_quality_staff` (`staff_id`),
    KEY `idx_quality_status` (`review_status`),
    KEY `idx_quality_score` (`total_score`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话质检评分表';

SELECT CONCAT('质检表就绪，现有质检记录=', COUNT(*)) AS result FROM `session_quality`;
