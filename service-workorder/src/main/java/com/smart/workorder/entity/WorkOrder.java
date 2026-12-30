package com.smart.workorder.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工单实体
 */
@Data
@TableName("work_order")
public class WorkOrder implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 工单编号 */
    private String orderNo;

    /** 客户ID */
    private Long customerId;

    /** 客户姓名 */
    private String customerName;

    /** 工单标题 */
    private String title;

    /** 工单分类 */
    private String category;

    /** 优先级：low, medium, high, urgent */
    private String priority;

    /** 问题描述 */
    private String description;

    /** 关联聊天会话ID */
    private String relatedChatId;

    /** 处理人 */
    private String handler;

    private String transferReason;

    /** 状态：pending, processing, transferred, resolved, closed */
    private String status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 解决时间 */
    private LocalDateTime resolveTime;

    /** 关闭时间 */
    private LocalDateTime closeTime;

    /** 首次响应截止时间（SLA，按优先级在建单时计算） */
    private LocalDateTime responseDeadline;

    /** 解决截止时间（SLA） */
    private LocalDateTime resolveDeadline;

    /** SLA 状态：normal-正常, warning-临近超时, overdue-已超时 */
    private String slaStatus;

    /** 是否已超时升级通知管理员：0-否, 1-是 */
    private Integer escalated;
}

