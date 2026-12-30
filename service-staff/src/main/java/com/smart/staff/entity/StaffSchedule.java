package com.smart.staff.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 客服排班（#10 客服排班与下班留言）
 */
@Data
@TableName("staff_schedule")
public class StaffSchedule implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long staffId;

    private String staffName;

    /** 排班日期 */
    private LocalDate workDate;

    /** 班次类型：morning/afternoon/night/day */
    private String shiftType;

    /** 开始时间 HH:mm */
    private String startTime;

    /** 结束时间 HH:mm */
    private String endTime;

    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
