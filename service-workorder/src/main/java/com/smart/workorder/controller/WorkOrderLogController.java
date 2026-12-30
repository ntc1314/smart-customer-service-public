package com.smart.workorder.controller;

import com.smart.common.vo.Result;
import com.smart.workorder.entity.WorkOrder;
import com.smart.workorder.entity.WorkOrderLog;
import com.smart.workorder.service.WorkOrderLogService;
import com.smart.workorder.service.WorkOrderService;
import com.smart.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 工单日志控制器
 */
@RestController
@RequestMapping("/workorder/log")
@RequiredArgsConstructor
public class WorkOrderLogController {

    private final WorkOrderLogService workOrderLogService;
    private final WorkOrderService workOrderService;

    /**
     * 根据工单ID查询操作日志
     */
    @GetMapping("/order/{orderId}")
    public Result<List<WorkOrderLog>> getLogsByOrderId(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long orderId) {
        if ("customer".equalsIgnoreCase(role)) {
            WorkOrder order = workOrderService.getById(orderId);
            if (order == null || userId == null || !userId.equals(String.valueOf(order.getCustomerId()))) {
                throw new BusinessException(403, "无权访问该工单日志");
            }
        }
        return Result.success(workOrderLogService.getLogsByOrderId(orderId));
    }

    /**
     * 根据ID获取日志详情
     */
    @GetMapping("/{id}")
    public Result<WorkOrderLog> getById(@PathVariable Long id) {
        return Result.success(workOrderLogService.getById(id));
    }

    /**
     * 新增操作日志
     */
    @PostMapping
    public Result<Void> addLog(@RequestBody WorkOrderLog log) {
        workOrderLogService.addLog(log);
        return Result.success("添加日志成功", null);
    }

    /**
     * 删除操作日志
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteLog(@PathVariable Long id) {
        workOrderLogService.removeById(id);
        return Result.success("删除日志成功", null);
    }
}
