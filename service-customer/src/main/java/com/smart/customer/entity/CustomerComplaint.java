package com.smart.customer.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 客户投诉记录实体（客户服务全记录 / 360° 视图）
 */
@Data
@TableName("customer_complaint")
public class CustomerComplaint implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 客户ID */
    private Long customerId;

    /** 投诉标题 */
    private String title;

    /** 投诉内容 */
    private String content;

    /** 关联会话ID（可空） */
    private String sessionId;

    /** 关联工单ID（可空） */
    private Long workorderId;

    /** 状态：pending-待处理, processing-处理中, resolved-已解决, closed-已关闭 */
    private String status;

    /** 处理人姓名 */
    private String handlerName;

    /** 处理回复 */
    private String reply;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
