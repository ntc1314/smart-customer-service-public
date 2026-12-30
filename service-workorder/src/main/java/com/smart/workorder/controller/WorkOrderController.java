package com.smart.workorder.controller;

import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import com.smart.workorder.entity.WorkOrder;
import com.smart.workorder.entity.WorkOrderMessage;
import com.smart.workorder.service.WorkOrderMessageService;
import com.smart.workorder.service.WorkOrderService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import java.util.stream.Collectors;

/**
 * 工单管理控制器
 */
@RestController
@RequestMapping("/workorder")
@RequiredArgsConstructor
public class WorkOrderController {

    private final WorkOrderService workOrderService;
    private final WorkOrderMessageService workOrderMessageService;

    // ========== 权限校验辅助方法 ==========

    private Long parseUserId(String userId) {
        if (userId == null || userId.isEmpty()) {
            throw new BusinessException(403, "无权访问：缺少身份信息");
        }
        try {
            return Long.valueOf(userId);
        } catch (NumberFormatException e) {
            throw new BusinessException(403, "无权访问：身份信息无效");
        }
    }

    private void checkCustomerAccess(Long ownerCustomerId, String userId, String role) {
        if (!"customer".equals(role)) {
            return;
        }
        Long uid = parseUserId(userId);
        if (ownerCustomerId == null || !uid.equals(ownerCustomerId)) {
            throw new BusinessException(403, "无权访问该资源");
        }
    }

    private void checkNotCustomer(String userId, String role) {
        if ("customer".equals(role)) {
            throw new BusinessException(403, "无权执行此操作");
        }
    }

    // ========== 读操作 ==========

    /**
     * 分页查询工单列表
     */
    @GetMapping
    public Result<Map<String, Object>> listWorkOrders(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String category,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) Long customerId) {
    // 客户角色强制使用 token 中的用户 ID 过滤，防止越权查看他人工单；
    // 客服/管理员则使用前端传入的 customerId 缩小查询范围（为空则查全部）。
    Long customerIdFilter = "customer".equals(role) ? parseUserId(userId) : customerId;
    return Result.success(workOrderService.listWorkOrders(current, size, status, priority, category, keyword, customerIdFilter));
    }

    /**
     * 根据ID获取工单详情
     */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> getWorkOrderById(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id) {
        Map<String, Object> detail = workOrderService.getWorkOrderDetail(id);
        if (detail == null) {
            throw new BusinessException("工单不存在");
        }
        Object ownerCustomerId = detail.get("customerId");
        Long customerId = ownerCustomerId instanceof Number ? ((Number) ownerCustomerId).longValue() : null;
        checkCustomerAccess(customerId, userId, role);
        return Result.success(detail);
    }

    /**
     * 根据工单编号查询
     */
    @GetMapping("/no/{orderNo}")
    public Result<WorkOrder> getWorkOrderByNo(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String orderNo) {
        WorkOrder workOrder = workOrderService.getByOrderNo(orderNo);
        checkCustomerAccess(workOrder != null ? workOrder.getCustomerId() : null, userId, role);
        return Result.success(workOrder);
    }

    /**
     * 根据客户ID查询工单
     */
    @GetMapping("/customer/{customerId}")
    public Result<List<WorkOrder>> getWorkOrdersByCustomerId(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long customerId) {
        if ("customer".equals(role)) {
            // 客户只能查询自己的工单，强制使用 token 中的用户 ID，避免脏 ID 误判与越权
            customerId = parseUserId(userId);
        }
        return Result.success(workOrderService.getWorkOrdersByCustomerId(customerId));
    }

    /**
     * 工单统计（支持 period 快捷范围：today/7days/30days）
     */
    @GetMapping("/stats")
    public Result<Map<String, Object>> getStats(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(required = false) String staffId,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate) {
        checkNotCustomer(userId, role);
        LocalDate today = LocalDate.now();
        LocalDate queryStart = startDate;
        LocalDate queryEnd = endDate;
        if (queryStart == null || queryEnd == null) {
            if ("30days".equalsIgnoreCase(period)) {
                queryStart = today.minusDays(29);
                queryEnd = today;
            } else if ("7days".equalsIgnoreCase(period)) {
                queryStart = today.minusDays(6);
                queryEnd = today;
            } else {
                queryStart = today;
                queryEnd = today;
            }
        }

        // P2·统计趋势时间范围校验（≤90 天）：自定义起止日期同样受窗口上限约束
        if (queryStart != null && queryEnd != null) {
            LocalDate upper = queryEnd.isAfter(today) ? today : queryEnd;
            LocalDate lower = queryStart.isBefore(upper.minusDays(90)) ? upper.minusDays(90) : queryStart;
            queryStart = lower;
            queryEnd = upper;
        }

        List<WorkOrder> orders = workOrderService.listForStats(staffId, queryStart, queryEnd);
        Map<String, Long> statusDistribution = orders.stream().filter(order -> order.getStatus() != null)
                .collect(Collectors.groupingBy(WorkOrder::getStatus, Collectors.counting()));
        long pendingCount = statusDistribution.getOrDefault("pending", 0L);
        long resolvedCount = orders.stream().filter(order -> "resolved".equalsIgnoreCase(order.getStatus()) || "completed".equalsIgnoreCase(order.getStatus()) || "closed".equalsIgnoreCase(order.getStatus())).count();

        // 仪表盘趋势固定取近 7 天，避免前端拉取全量数据再聚合
        LocalDate trendStart = today.minusDays(6);
        Map<String, Long> trend = workOrderService.getWorkOrderTrend(trendStart, today);

        // 最近 5 条工单，直接复用分页查询并映射为前端需要的字段
        Map<String, Object> recentPage = workOrderService.listWorkOrders(1, 5, null, null, null, null, null);
        @SuppressWarnings("unchecked")
        List<WorkOrder> recentRecords = (List<WorkOrder>) recentPage.get("records");
        List<Map<String, Object>> recentOrders = recentRecords.stream().map(order -> {
            Map<String, Object> map = new HashMap<>();
            map.put("id", order.getId());
            map.put("title", order.getDescription());
            map.put("customerName", order.getCustomerName());
            map.put("status", order.getStatus() != null ? order.getStatus().toUpperCase() : null);
            map.put("priority", order.getPriority() != null ? order.getPriority().toUpperCase() : null);
            map.put("createdAt", order.getCreateTime());
            return map;
        }).collect(Collectors.toList());

        Map<String, Object> data = new HashMap<>();
        data.put("total", orders.size());
        data.put("pendingCount", pendingCount);
        data.put("resolvedCount", resolvedCount);
        data.put("statusDistribution", statusDistribution);
        data.put("trend", trend);
        data.put("recentOrders", recentOrders);
        return Result.success(data);
    }

    // ========== 写操作 ==========

    /**
     * 创建工单
     */
    @PostMapping
    public Result<WorkOrder> createWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody WorkOrder workOrder) {
        if ("customer".equals(role)) {
            Long uid = parseUserId(userId);
            workOrder.setCustomerId(uid);
        }
        return Result.success("创建工单成功", workOrderService.createWorkOrder(workOrder, idempotencyKey));
    }

    /**
     * 更新工单
     */
    @PutMapping("/{id}")
    public Result<Void> updateWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody WorkOrder workOrder) {
        WorkOrder existing = workOrderService.getById(id);
        checkCustomerAccess(existing != null ? existing.getCustomerId() : null, userId, role);
        if ("customer".equalsIgnoreCase(role)) {
            // 客户只能补充描述等展示字段，不能通过更新接口篡改状态、处理人或审计字段。
            workOrder.setStatus(null);
            workOrder.setHandler(null);
            workOrder.setTransferReason(null);
            workOrder.setResolveTime(null);
            workOrder.setCloseTime(null);
        }
        workOrder.setId(id);
        workOrderService.updateWorkOrder(workOrder);
        return Result.success("更新工单成功", null);
    }

    /**
     * 删除工单
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
        @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id) {
        checkNotCustomer(userId, role);
        WorkOrder existing = workOrderService.getById(id);
        workOrderService.removeById(id);
        return Result.success("删除工单成功", null);
    }

    /**
     * 分配工单（仅 admin/staff）
     */
    @PutMapping("/{id}/assign")
    public Result<Void> assignWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody AssignRequest request) {
        checkNotCustomer(userId, role);
        workOrderService.assignWorkOrder(id, request.getHandler(), request.getOperator());
        return Result.success("分配工单成功", null);
    }

    /**
     * 领取工单（领取制：客服点击领取后，自己成为处理人，状态 pending→processing）
     */
    @PutMapping("/{id}/claim")
    public Result<Void> claimWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody(required = false) StatusChangeRequest request) {
        checkNotCustomer(userId, role);
        String operator = (request != null && request.getOperator() != null && !request.getOperator().isBlank()) ? request.getOperator() : userId;
        // handler 固定取当前登录用户ID，确保 work_order.handler 存的是可通知/可统计的数字用户ID
        workOrderService.claimWorkOrder(id, parseUserId(userId).toString(), operator);
        return Result.success("工单领取成功", null);
    }

    /**
     * 状态变更（仅 admin/staff）
     */
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody StatusChangeRequest request) {
        checkNotCustomer(userId, role);
        workOrderService.changeStatus(id, request.getNewStatus(), request.getOperator(), request.getRemark());
        return Result.success("状态变更成功", null);
    }

    /**
     * 解决工单（仅 admin/staff）
     */
    @PutMapping("/{id}/resolve")
    public Result<Void> resolveWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody StatusChangeRequest request) {
        checkNotCustomer(userId, role);
        workOrderService.resolveWorkOrder(id, request.getOperator(), request.getRemark());
        return Result.success("工单已解决", null);
    }

    /** 关闭工单。客户只能关闭自己的工单，管理员/客服可关闭任意工单。 */
    @PutMapping("/{id}/close")
    public Result<Void> closeWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody StatusChangeRequest request) {
        WorkOrder existing = workOrderService.getById(id);
        if ("customer".equalsIgnoreCase(role)) {
            checkCustomerAccess(existing != null ? existing.getCustomerId() : null, userId, role);
        } else {
            checkNotCustomer(userId, role);
        }
        String operator = request.getOperator();
        if (operator == null || operator.isBlank()) operator = userId;
        workOrderService.closeWorkOrder(id, operator, request.getRemark());
        return Result.success("工单已关闭", null);
    }

    /**
     * 转派工单（仅 admin/staff）
     */
    @PutMapping("/{id}/transfer")
    public Result<Void> transferWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody TransferRequest request) {
        checkNotCustomer(userId, role);
        workOrderService.transferWorkOrder(id, request.getHandlerId() != null ? request.getHandlerId() : request.getNewHandler(), request.getOperator(), request.getTransferReason() != null ? request.getTransferReason() : request.getReason());
        return Result.success("工单转派成功", null);
    }

    /**
     * 重开工单（仅 admin/staff）
     */
    @PutMapping("/{id}/reopen")
    public Result<Void> reopenWorkOrder(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody ReopenRequest request) {
        WorkOrder existing = workOrderService.getById(id);
        if ("customer".equalsIgnoreCase(role)) {
            checkCustomerAccess(existing != null ? existing.getCustomerId() : null, userId, role);
        } else {
            checkNotCustomer(userId, role);
        }
        String operator = request.getOperator();
        if (operator == null || operator.isBlank()) operator = userId;
        workOrderService.reopenWorkOrder(id, operator, request.getReason());
        return Result.success("工单已重开", null);
    }

    // ========== 工单对话（对客可见回复 + 客户留言） ==========

    /**
     * 发送工单对话消息。
     * 客户只能发对客消息（忽略 internal）；客服/管理员可发对客回复或内部备注。
     */
    @PostMapping("/{id}/message")
    public Result<WorkOrderMessage> postMessage(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id, @RequestBody MessageRequest request) {
        if ("customer".equalsIgnoreCase(role)) {
            WorkOrder order = workOrderService.getById(id);
            checkCustomerAccess(order != null ? order.getCustomerId() : null, userId, role);
            WorkOrderMessage msg = workOrderMessageService.postMessage(id, "CUSTOMER", userId,
                    order != null ? order.getCustomerName() : null, request.getContent(), false,
                    request.getContentType(), request.getMediaUrl());
            return Result.success("留言成功", msg);
        }
        String senderName = (request.getSenderName() != null && !request.getSenderName().isBlank())
                ? request.getSenderName() : userId;
        WorkOrderMessage msg = workOrderMessageService.postMessage(id, "STAFF", userId, senderName,
                request.getContent(), Boolean.TRUE.equals(request.getInternal()),
                request.getContentType(), request.getMediaUrl());
        return Result.success("发送成功", msg);
    }

    /**
     * 查询工单对话消息。客户仅能看到对客可见消息（不含内部备注）。
     */
    @GetMapping("/{id}/messages")
    public Result<List<WorkOrderMessage>> listMessages(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id) {
        if ("customer".equalsIgnoreCase(role)) {
            WorkOrder order = workOrderService.getById(id);
            checkCustomerAccess(order != null ? order.getCustomerId() : null, userId, role);
            return Result.success(workOrderMessageService.listMessages(id, false));
        }
        return Result.success(workOrderMessageService.listMessages(id, true));
    }

    // ========== 内部请求类 ==========

    @Data
    public static class AssignRequest {
        private String handler;
        private String operator;
    }

    @Data
    public static class StatusChangeRequest {
        private String newStatus;
        private String operator;
        private String remark;
    }

    @Data
    public static class TransferRequest {
        private String handlerId;
        private String newHandler;
        private String operator;
        private String reason;
        private String transferReason;
    }

    @Data
    public static class ReopenRequest {
        private String operator;
        private String reason;
    }

    @Data
    public static class MessageRequest {
        private String content;
        /** 消息类型：TEXT（默认）/ IMAGE */
        private String contentType;
        /** 图片地址（contentType=IMAGE 时必填） */
        private String mediaUrl;
        private Boolean internal;
        private String senderName;
    }
}
