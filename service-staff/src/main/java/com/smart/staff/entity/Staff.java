package com.smart.staff.entity;

import com.baomidou.mybatisplus.annotation.*;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 客服人员实体
 */
@Data
@TableName("staff")
public class Staff implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联系统用户ID */
    private Long userId;

    /** 用户名（上限与登录端保持一致，最小长度不限制） */
    @Size(max = 20, message = "用户名长度不能超过 20 个字符")
    private String username;

    /** 真实姓名 */
    private String realName;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 状态：1-启用，0-禁用 */
    private Integer status;

    /** 技能组 */
    private String skillGroup;

    /** 最大会话数 */
    private Integer maxSessionCount;

    /** 当前会话数 */
    private Integer currentSessionCount;

    /**
     * 最近一次被分配会话的时间。
     * 多客服排队分配时用来挑「空闲等待最久」的客服：该时间越早（或从未分配过）越优先。
     */
    private LocalDateTime lastAssignTime;

    /**
     * 最近一次心跳上报时间。
     * 客服端登录后定时上报，用于判定客服是否「真实在线」：
     * 手动置为 online 后直接关闭浏览器的情况，只能靠心跳超时发现。
     */
    private LocalDateTime lastHeartbeat;

    /** 在线状态：online, offline, busy */
    private String onlineStatus;

    /**
     * 自动接单开关：true-开启，系统把转人工会话自动分配给该客服；
     * false-关闭，该客服只从排队队列手动点「接待新客户」接入，不参与自动分配。
     * 默认开启（与企业一致：客服默认自动接单，想自己挑再关）。
     */
    private Boolean autoAccept;

    /** 平均响应时长(秒)，越小越快（I2 动态负载均衡使用，每小时定时更新） */
    private Double avgResponseTime;

    /** 满意度评分(0-5)，越大越好（I2 动态负载均衡使用，每小时定时更新） */
    private Double satisfactionScore;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}