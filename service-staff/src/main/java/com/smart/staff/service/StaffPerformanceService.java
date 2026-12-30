package com.smart.staff.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.staff.entity.StaffPerformance;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 客服绩效服务接口
 */
public interface StaffPerformanceService extends IService<StaffPerformance> {

    /**
     * 添加绩效记录
     */
    boolean addPerformance(StaffPerformance performance);

    /**
     * 查询客服绩效
     */
    Map<String, Object> queryPerformance(Long staffId, LocalDate startDate, LocalDate endDate, long current, long size);

    /**
     * 获取客服绩效汇总
     */
    List<Map<String, Object>> getPerformanceSummary(LocalDate startDate, LocalDate endDate);

    /**
     * 导出绩效报表
     */
    List<StaffPerformance> exportPerformance(LocalDate startDate, LocalDate endDate);
}