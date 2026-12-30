package com.smart.workorder.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工单操作日志实体
 */
@Data
@TableName("work_order_log")
public class WorkOrderLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 工单ID */
    private Long orderId;

    /** 操作人 */
    private String operator;

    /** 操作类型 */
    private String action;

    /** 备注 */
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}