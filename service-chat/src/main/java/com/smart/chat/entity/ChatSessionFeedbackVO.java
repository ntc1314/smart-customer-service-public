package com.smart.chat.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 满意度评价视图对象，含客服姓名和客户姓名 */
@Data
public class ChatSessionFeedbackVO implements Serializable {
    private static final long serialVersionUID = 1L;

    private String sessionId;
    private Integer satisfaction;
    private String comment;
    private LocalDateTime createTime;
    private String customerName;
    private String staffName;
}