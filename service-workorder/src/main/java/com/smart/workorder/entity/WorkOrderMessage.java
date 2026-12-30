package com.smart.workorder.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工单对话消息：对客可见回复 + 客户留言会话线程
 */
@Data
@TableName("work_order_message")
public class WorkOrderMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 工单ID */
    private Long orderId;

    /** 发送方：CUSTOMER / STAFF / AI / SYSTEM */
    private String senderType;

    /** 发送方用户ID */
    private String senderId;

    /** 发送方名称 */
    private String senderName;

    /** 消息内容。文本消息存放正文；图片消息存放图片访问 URL */
    private String content;

    /** 消息类型：TEXT=纯文本（默认）；IMAGE=图片消息 */
    private String contentType;

    /** 图片消息的访问地址（content_type=IMAGE 时有效，与 content 冗余存储同一 URL） */
    private String mediaUrl;

    /** 是否内部备注：0=对客可见，1=仅客服可见 */
    private Integer isInternal;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
