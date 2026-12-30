-- V27: 客户服务全记录（360° 视图）——投诉记录 + 回访记录
-- 库: db_customer（由 service-customer 提供接口）
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 -D db_customer < sql/migration/V27__customer_service_records.sql

SET NAMES utf8mb4;
USE db_customer;

-- 客户投诉记录表
CREATE TABLE IF NOT EXISTS `customer_complaint` (
    `id` BIGINT NOT NULL COMMENT '投诉ID（雪花ID）',
    `customer_id` BIGINT NOT NULL COMMENT '客户ID',
    `title` VARCHAR(128) NOT NULL COMMENT '投诉标题',
    `content` VARCHAR(1000) NOT NULL COMMENT '投诉内容',
    `session_id` VARCHAR(64) DEFAULT NULL COMMENT '关联会话ID（可空）',
    `workorder_id` BIGINT DEFAULT NULL COMMENT '关联工单ID（可空）',
    `status` VARCHAR(20) NOT NULL DEFAULT 'pending' COMMENT '状态：pending-待处理, processing-处理中, resolved-已解决, closed-已关闭',
    `handler_name` VARCHAR(64) DEFAULT NULL COMMENT '处理人姓名',
    `reply` VARCHAR(1000) DEFAULT NULL COMMENT '处理回复',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_complaint_customer_id` (`customer_id`),
    KEY `idx_complaint_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户投诉记录表';

-- 客户回访记录表
CREATE TABLE IF NOT EXISTS `customer_follow_up` (
    `id` BIGINT NOT NULL COMMENT '回访ID（雪花ID）',
    `customer_id` BIGINT NOT NULL COMMENT '客户ID',
    `related_type` VARCHAR(20) DEFAULT NULL COMMENT '关联类型：session-会话, workorder-工单, complaint-投诉',
    `related_id` VARCHAR(64) DEFAULT NULL COMMENT '关联对象ID（会话UUID/工单ID/投诉ID）',
    `content` VARCHAR(1000) NOT NULL COMMENT '回访内容',
    `result` VARCHAR(500) DEFAULT NULL COMMENT '回访结果',
    `status` VARCHAR(20) NOT NULL DEFAULT 'planned' COMMENT '状态：planned-待回访, done-已完成',
    `visitor_name` VARCHAR(64) DEFAULT NULL COMMENT '回访人姓名',
    `visit_time` DATETIME DEFAULT NULL COMMENT '回访时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_followup_customer_id` (`customer_id`),
    KEY `idx_followup_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户回访记录表';
