package com.smart.staff.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.staff.entity.StaffPerformance;
import com.smart.staff.mapper.StaffPerformanceMapper;
import com.smart.staff.service.StaffPerformanceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * 客服绩效服务实现
 */
@Slf4j
@Service
public class StaffPerformanceServiceImpl extends ServiceImpl<StaffPerformanceMapper, StaffPerformance> implements StaffPerformanceService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean addPerformance(StaffPerformance performance) {
        boolean result = this.save(performance);
        if (result) {
            log.info("添加绩效记录成功: staffId={}, date={}", performance.getStaffId(), performance.getDate());
        }
        return result;
    }

    @Override
    public Map<String, Object> queryPerformance(Long staffId, LocalDate startDate, LocalDate endDate, long current, long size) {
        Page<StaffPerformance> page = new Page<>(current, size);
        LambdaQueryWrapper<StaffPerformance> wrapper = new LambdaQueryWrapper<>();

        if (staffId != null) {
            wrapper.eq(StaffPerformance::getStaffId, staffId);
        }
        if (startDate != null) {
            wrapper.ge(StaffPerformance::getDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(StaffPerformance::getDate, endDate);
        }

        wrapper.orderByDesc(StaffPerformance::getDate);
        Page<StaffPerformance> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    public List<Map<String, Object>> getPerformanceSummary(LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<StaffPerformance> wrapper = new LambdaQueryWrapper<>();
        if (startDate != null) {
            wrapper.ge(StaffPerformance::getDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(StaffPerformance::getDate, endDate);
        }

        List<StaffPerformance> list = this.list(wrapper);

        // 按客服ID分组汇总
        Map<Long, List<StaffPerformance>> groupMap = new HashMap<>();
        for (StaffPerformance p : list) {
            groupMap.computeIfAbsent(p.getStaffId(), k -> new ArrayList<>()).add(p);
        }

        List<Map<String, Object>> summary = new ArrayList<>();
        for (Map.Entry<Long, List<StaffPerformance>> entry : groupMap.entrySet()) {
            List<StaffPerformance> performances = entry.getValue();
            Map<String, Object> item = new HashMap<>();
            item.put("staffId", entry.getKey());
            item.put("staffName", performances.get(0).getStaffName());

            int totalSessions = performances.stream().mapToInt(p -> p.getSessionCount() != null ? p.getSessionCount() : 0).sum();
            item.put("totalSessionCount", totalSessions);

            double avgResponseTime = performances.stream()
                    .filter(p -> p.getAvgResponseTime() != null)
                    .mapToDouble(p -> p.getAvgResponseTime().doubleValue())
                    .average()
                    .orElse(0.0);
            item.put("avgResponseTime", Math.round(avgResponseTime * 100.0) / 100.0);

            double avgSatisfaction = performances.stream()
                    .filter(p -> p.getSatisfactionRate() != null)
                    .mapToDouble(p -> p.getSatisfactionRate().doubleValue())
                    .average()
                    .orElse(0.0);
            item.put("avgSatisfactionRate", Math.round(avgSatisfaction * 100.0) / 100.0);

            double avgResolveRate = performances.stream()
                    .filter(p -> p.getResolveRate() != null)
                    .mapToDouble(p -> p.getResolveRate().doubleValue())
                    .average()
                    .orElse(0.0);
            item.put("avgResolveRate", Math.round(avgResolveRate * 100.0) / 100.0);

            summary.add(item);
        }

        // 按总会话数降序排序
        summary.sort((a, b) -> (int) b.get("totalSessionCount") - (int) a.get("totalSessionCount"));
        return summary;
    }

    @Override
    public List<StaffPerformance> exportPerformance(LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<StaffPerformance> wrapper = new LambdaQueryWrapper<>();
        if (startDate != null) {
            wrapper.ge(StaffPerformance::getDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(StaffPerformance::getDate, endDate);
        }
        wrapper.orderByDesc(StaffPerformance::getDate);
        return this.list(wrapper);
    }
}