package com.smart.staff.controller;

import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import com.smart.staff.entity.StaffSchedule;
import com.smart.staff.service.StaffScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 客服排班控制器（#10）：管理员维护班次，客户端与内部服务查询服务时间。
 */
@RestController
@RequestMapping("/staff/schedules")
@RequiredArgsConstructor
public class StaffScheduleController {

    private final StaffScheduleService staffScheduleService;

    /**
     * 排班列表（按日期范围 / 客服筛选）
     */
    @GetMapping
    public Result<List<StaffSchedule>> list(
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(staffScheduleService.list(staffId, startDate, endDate));
    }

    /**
     * 新增排班
     */
    @PostMapping
    public Result<StaffSchedule> create(@RequestHeader(value = "X-User-Role", required = false) String role,
                                        @RequestBody StaffSchedule schedule) {
        requireAdmin(role);
        return Result.success("排班已保存", staffScheduleService.create(schedule));
    }

    /**
     * 删除排班
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@RequestHeader(value = "X-User-Role", required = false) String role,
                               @PathVariable Long id) {
        requireAdmin(role);
        staffScheduleService.removeById(id);
        return Result.success("排班已删除", null);
    }

    /**
     * 服务状态（当日是否在服务时间、营业时间文案、今日班次）
     */
    @GetMapping("/service-status")
    public Result<Map<String, Object>> serviceStatus(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.success(staffScheduleService.serviceStatus(date));
    }

    /**
     * 内部接口：供 service-chat 通过 Feign 获取服务状态（客户侧「下班留言」判断用），
     * Feign 直连服务、不经网关，因此不再做角色校验。
     */
    @GetMapping("/internal/service-status")
    public Result<Map<String, Object>> serviceStatusInternal() {
        return Result.success(staffScheduleService.serviceStatus(null));
    }

    private void requireAdmin(String role) {
        if (!"admin".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "仅管理员可维护排班");
        }
    }
}
