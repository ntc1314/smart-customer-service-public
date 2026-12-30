package com.smart.customer.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 客户实体
 */
@Data
@TableName("customer")
public class Customer implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联登录账号 sys_user.id（修复与认证脱钩的 bug，镜像 staff.userId） */
    private Long userId;

    /** 客户姓名 */
    private String name;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** VIP 等级：0=普通 / 1=银卡 / 2=金卡 / 3=钻石（I1 智能排队加权 FIFO 使用） */
    private Integer vipLevel;

    /** 来源 */
    private String source;

    /** 备注 */
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}