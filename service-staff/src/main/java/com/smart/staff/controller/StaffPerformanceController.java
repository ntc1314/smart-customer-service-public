package com.smart.staff.controller;

import com.smart.common.vo.Result;
import com.smart.staff.entity.StaffPerformance;
import com.smart.staff.service.StaffPerformanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 客服绩效控制器
 */
@RestController
@RequestMapping("/staff/performance")
@RequiredArgsConstructor
public class StaffPerformanceController {

    private final StaffPerformanceService staffPerformanceService;

    /**
     * 分页查询绩效
     */
    @GetMapping
    public Result<Map<String, Object>> queryPerformance(
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size) {
        return Result.success(staffPerformanceService.queryPerformance(staffId, startDate, endDate, current, size));
    }

    /**
     * 根据ID获取绩效详情
     */
    @GetMapping("/{id}")
    public Result<StaffPerformance> getById(@PathVariable Long id) {
        return Result.success(staffPerformanceService.getById(id));
    }

    /**
     * 新增绩效记录
     */
    @PostMapping
    public Result<Void> addPerformance(@RequestBody StaffPerformance performance) {
        staffPerformanceService.addPerformance(performance);
        return Result.success("添加绩效记录成功", null);
    }

    /**
     * 更新绩效记录
     */
    @PutMapping("/{id}")
    public Result<Void> updatePerformance(@PathVariable Long id, @RequestBody StaffPerformance performance) {
        performance.setId(id);
        staffPerformanceService.updateById(performance);
        return Result.success("更新绩效记录成功", null);
    }

    /**
     * 删除绩效记录
     */
    @DeleteMapping("/{id}")
    public Result<Void> deletePerformance(@PathVariable Long id) {
        staffPerformanceService.removeById(id);
        return Result.success("删除绩效记录成功", null);
    }

    /**
     * 获取绩效汇总
     */
    @GetMapping("/summary")
    public Result<List<Map<String, Object>>> getPerformanceSummary(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate) {
        return Result.success(staffPerformanceService.getPerformanceSummary(startDate, endDate));
    }

    /**
     * 导出绩效报表
     */
    @GetMapping("/export")
    public Result<List<StaffPerformance>> exportPerformance(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate) {
        return Result.success(staffPerformanceService.exportPerformance(startDate, endDate));
    }
}