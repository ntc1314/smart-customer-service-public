package com.smart.staff.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 客服绩效实体
 */
@Data
@TableName("staff_performance")
public class StaffPerformance implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 客服ID */
    private Long staffId;

    /** 客服姓名 */
    private String staffName;

    /** 日期 */
    private LocalDate date;

    /** 会话数 */
    private Integer sessionCount;

    /** 平均响应时间（秒） */
    private BigDecimal avgResponseTime;

    /** 平均会话时长（秒） */
    private BigDecimal avgSessionDuration;

    /** 解决率 */
    private BigDecimal resolveRate;

    /** 满意度评分 */
    private BigDecimal satisfactionRate;

    /** 转人工率 */
    private BigDecimal transferToHumanRate;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}