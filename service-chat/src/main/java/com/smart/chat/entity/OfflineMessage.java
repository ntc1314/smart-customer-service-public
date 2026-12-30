package com.smart.chat.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 非服务时间客户留言（#10 下班留言）
 */
@Data
@TableName("offline_message")
public class OfflineMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long customerId;

    private String customerName;

    /** 联系方式（手机/邮箱） */
    private String contact;

    /** 留言内容 */
    private String content;

    /** 状态：pending-待处理, handled-已处理 */
    private String status;

    /** 处理人 */
    private String handler;

    /** 处理说明 */
    private String handleRemark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
