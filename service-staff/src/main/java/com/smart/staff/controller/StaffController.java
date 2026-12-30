package com.smart.staff.controller;

import com.smart.common.vo.Result;
import com.smart.staff.entity.Staff;
import com.smart.staff.entity.StaffPerformance;
import com.smart.staff.service.StaffPerformanceService;
import com.smart.staff.service.StaffService;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 客服管理控制器
 */
@RestController
@RequestMapping("/staff")
@RequiredArgsConstructor
public class StaffController {

    private final StaffService staffService;

    /**
     * 获取客服列表（分页）
     */
    @GetMapping
    public Result<Map<String, Object>> listStaff(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String onlineStatus,
            @RequestParam(required = false) String skillGroup) {
        return Result.success(staffService.listStaff(current, size, keyword, onlineStatus, skillGroup));
    }

    /**
     * 根据ID获取客服详情
     */
    @GetMapping("/{id}")
    public Result<Staff> getStaffById(@PathVariable Long id) {
        return Result.success(staffService.getById(id));
    }

    /** 根据关联系统用户查询客服档案，供客服本人切换状态使用。 */
    @GetMapping("/user/{userId}")
    public Result<Staff> getStaffByUserId(@PathVariable Long userId) {
        return Result.success(staffService.lambdaQuery().eq(Staff::getUserId, userId).one());
    }

    /**
     * 新增客服
     */
    @PostMapping
    public Result<Void> addStaff(@Valid @RequestBody Staff staff) {
        staffService.addStaff(staff);
        return Result.success("添加客服成功", null);
    }

    /**
     * 更新客服信息
     */
    @PutMapping("/{id}")
    public Result<Void> updateStaff(@PathVariable Long id, @RequestBody Staff staff) {
        staff.setId(id);
        staffService.updateStaff(staff);
        return Result.success("更新客服成功", null);
    }

    /**
     * 删除客服
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteStaff(@PathVariable Long id) {
        staffService.deleteStaff(id);
        return Result.success("删除客服成功", null);
    }

    /**
     * 更新在线状态
     */
    @PutMapping("/{id}/online-status")
    public Result<Void> updateOnlineStatus(@PathVariable Long id, @RequestParam String onlineStatus) {
        staffService.updateOnlineStatus(id, onlineStatus);
        return Result.success("更新在线状态成功", null);
    }

    /**
     * 更新自动接单开关
     */
    @PutMapping("/{id}/auto-accept")
    public Result<Void> updateAutoAccept(@PathVariable Long id, @RequestParam Boolean autoAccept) {
        staffService.updateAutoAccept(id, autoAccept);
        return Result.success("自动接单设置已更新", null);
    }

    /**
     * 更新客服账号状态
     */
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        staffService.updateStatus(id, status);
        return Result.success("状态更新成功", null);
    }

    /**
     * 客服心跳上报。
     * 客服端登录后定时调用，仅刷新 last_heartbeat，不改变在线状态本身；
     * 超过 CommonConst.STAFF_HEARTBEAT_TIMEOUT_SECONDS 未上报，由定时任务自动置为离线。
     */
    @PostMapping("/{id}/heartbeat")
    public Result<Void> heartbeat(@PathVariable Long id) {
        staffService.heartbeat(id);
        return Result.success("心跳已记录", null);
    }

    /**
     * 获取可用客服列表
     */
    @GetMapping("/available")
    public Result<List<Staff>> getAvailableStaff(@RequestParam(required = false) String skillGroup) {
        return Result.success(staffService.getAvailableStaff(skillGroup));
    }

    /** I2 动态负载均衡：接收 chat 服务每小时统计的客服性能指标，回写到 staff 表实时列。 */
    @PostMapping("/{id}/performance")
    public Result<Void> updatePerformance(@PathVariable Long id,
                                          @RequestParam Double avgResponseTime,
                                          @RequestParam Double satisfactionScore) {
        staffService.updatePerformance(id, avgResponseTime, satisfactionScore);
        return Result.success("客服性能指标已更新", null);
    }

    /** 内部接待流程使用：增加当前会话数。 */
    @PostMapping("/{id}/session-count/increment")
    public Result<Void> incrementSessionCount(@PathVariable Long id) {
        staffService.incrementSessionCount(id);
        return Result.success("客服会话数已增加", null);
    }

    /** 内部接待流程使用：减少当前会话数。 */
    @PostMapping("/{id}/session-count/decrement")
    public Result<Void> decrementSessionCount(@PathVariable Long id) {
        staffService.decrementSessionCount(id);
        return Result.success("客服会话数已释放", null);
    }
}
