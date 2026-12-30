-- V32: 客服排班与下班留言（非服务时间可留言待处理）
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V32__staff_schedule_offline_message.sql

SET NAMES utf8mb4;

-- ========== 1) 客服排班（db_staff）==========
USE db_staff;

CREATE TABLE IF NOT EXISTS `staff_schedule` (
    `id` BIGINT NOT NULL COMMENT '排班ID',
    `staff_id` BIGINT NOT NULL COMMENT '客服ID',
    `staff_name` VARCHAR(64) DEFAULT NULL COMMENT '客服姓名',
    `work_date` DATE NOT NULL COMMENT '排班日期',
    `shift_type` VARCHAR(16) NOT NULL DEFAULT 'day' COMMENT '班次类型：morning-早班, afternoon-中班, night-晚班, day-全天',
    `start_time` VARCHAR(5) NOT NULL COMMENT '开始时间 HH:mm',
    `end_time` VARCHAR(5) NOT NULL COMMENT '结束时间 HH:mm',
    `remark` VARCHAR(200) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_schedule_date` (`work_date`),
    KEY `idx_schedule_staff` (`staff_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客服排班表';

-- ========== 2) 下班留言（db_chat）==========
USE db_chat;

CREATE TABLE IF NOT EXISTS `offline_message` (
    `id` BIGINT NOT NULL COMMENT '留言ID',
    `customer_id` BIGINT DEFAULT NULL COMMENT '客户ID（登录客户）',
    `customer_name` VARCHAR(64) DEFAULT NULL COMMENT '客户姓名',
    `contact` VARCHAR(64) DEFAULT NULL COMMENT '联系方式（手机/邮箱）',
    `content` VARCHAR(1000) NOT NULL COMMENT '留言内容',
    `status` VARCHAR(16) NOT NULL DEFAULT 'pending' COMMENT '状态：pending-待处理, handled-已处理',
    `handler` VARCHAR(64) DEFAULT NULL COMMENT '处理人',
    `handle_remark` VARCHAR(500) DEFAULT NULL COMMENT '处理说明',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '留言时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_offline_status` (`status`),
    KEY `idx_offline_customer` (`customer_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='非服务时间客户留言表';

SELECT CONCAT('排班/留言表就绪，排班=', (SELECT COUNT(*) FROM db_staff.staff_schedule),
              '，留言=', (SELECT COUNT(*) FROM db_chat.offline_message)) AS result;
