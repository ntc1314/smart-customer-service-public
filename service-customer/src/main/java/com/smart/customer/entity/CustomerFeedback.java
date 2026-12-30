package com.smart.customer.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 客户满意度评价实体
 */
@Data
@TableName("customer_feedback")
public class CustomerFeedback implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联会话ID */
    private String sessionId;

    /** 关联工单ID */
    private Long workorderId;

    /** 客户ID */
    private Long customerId;

    /** 被评价客服ID */
    private Long staffId;

    /** 评分：1-5 */
    private Integer rating;

    /** 评价内容 */
    private String comment;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
