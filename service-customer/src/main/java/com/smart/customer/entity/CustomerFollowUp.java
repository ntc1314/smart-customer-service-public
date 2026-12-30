package com.smart.customer.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 客户回访记录实体（客户服务全记录 / 360° 视图）
 */
@Data
@TableName("customer_follow_up")
public class CustomerFollowUp implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 客户ID */
    private Long customerId;

    /** 关联类型：session-会话, workorder-工单, complaint-投诉 */
    private String relatedType;

    /** 关联对象ID（会话UUID/工单ID/投诉ID） */
    private String relatedId;

    /** 回访内容 */
    private String content;

    /** 差评/问题原因（回访时向客户了解） */
    private String reason;

    /** 处理措施 */
    private String measure;

    /** 回访结果 */
    private String result;

    /** 状态：planned-待回访, done-已完成 */
    private String status;

    /** 来源：manual-手动创建, bad_review-差评自动生成 */
    private String source;

    /** 回访人姓名 */
    private String visitorName;

    /** 回访时间 */
    private LocalDateTime visitTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
