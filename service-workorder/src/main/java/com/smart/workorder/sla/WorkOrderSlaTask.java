package com.smart.workorder.sla;

import com.smart.workorder.entity.WorkOrder;
import com.smart.workorder.entity.WorkOrderLog;
import com.smart.workorder.feign.AuthFeignClient;
import com.smart.workorder.notify.NotificationService;
import com.smart.workorder.service.WorkOrderLogService;
import com.smart.workorder.service.WorkOrderService;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 工单 SLA 监控任务：周期性刷新未完成工单的 SLA 状态，
 * 并在超时未解决时升级——写流转日志 + 站内通知全部管理员。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkOrderSlaTask {

    /** 未完成工单状态（这些状态才受 SLA 约束） */
    private static final List<String> OPEN_STATUS = List.of("pending", "processing", "transferred");

    private final WorkOrderService workOrderService;
    private final WorkOrderLogService workOrderLogService;
    private final NotificationService notificationService;
    private final AuthFeignClient authFeignClient;

    /**
     * 每 60 秒扫描一次（启动后延迟 30 秒，避免与 Nacos 注册/预热争抢）。
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void refreshSlaStatus() {
        try {
            List<WorkOrder> openOrders = workOrderService.lambdaQuery()
                    .in(WorkOrder::getStatus, OPEN_STATUS)
                    .list();
            if (openOrders.isEmpty()) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            int changed = 0;
            int escalated = 0;
            for (WorkOrder order : openOrders) {
                String evaluated = SlaPolicy.evaluate(order, now);
                boolean statusChanged = !evaluated.equals(order.getSlaStatus());
                boolean needEscalate = SlaPolicy.STATUS_OVERDUE.equals(evaluated)
                        && (order.getEscalated() == null || order.getEscalated() == 0);
                if (!statusChanged && !needEscalate) {
                    continue;
                }
                WorkOrder patch = new WorkOrder();
                patch.setId(order.getId());
                if (statusChanged) {
                    patch.setSlaStatus(evaluated);
                }
                if (needEscalate) {
                    patch.setEscalated(1);
                }
                workOrderService.updateById(patch);
                if (statusChanged) {
                    changed++;
                }
                if (needEscalate) {
                    escalateToSupervisor(order, now);
                    escalated++;
                }
            }
            if (changed > 0 || escalated > 0) {
                log.info("SLA 扫描完成：状态变更 {} 条，超时升级 {} 条", changed, escalated);
            }
        } catch (Exception e) {
            // 定时任务异常不能中断调度线程
            log.error("SLA 扫描任务异常: {}", e.getMessage(), e);
        }
    }

    /**
     * 超时升级：写流转日志 + 通知所有管理员。
     */
    private void escalateToSupervisor(WorkOrder order, LocalDateTime now) {
        WorkOrderLog orderLog = new WorkOrderLog();
        orderLog.setOrderId(order.getId());
        orderLog.setAction("sla_escalate");
        orderLog.setOperator("system");
        orderLog.setRemark("SLA 超时未解决，系统自动升级并通知管理员");
        workOrderLogService.addLog(orderLog);

        String title = "工单 SLA 超时升级";
        String content = String.format("工单 %s（%s，优先级 %s）已超过解决时限，请及时跟进。",
                order.getOrderNo() == null ? order.getId() : order.getOrderNo(),
                order.getTitle() == null ? "-" : order.getTitle(),
                order.getPriority() == null ? "medium" : order.getPriority());
        for (Long adminId : listAdminUserIds()) {
            notificationService.create(adminId, "sla_overdue", title, content, order.getId());
        }
        log.warn("工单 SLA 超时升级: orderNo={}, handler={}, deadline={}",
                order.getOrderNo(), order.getHandler(), order.getResolveDeadline());
    }

    /**
     * 取全部管理员用户 ID。取不到时返回空列表，不影响主流程。
     */
    private List<Long> listAdminUserIds() {
        List<Long> ids = new ArrayList<>();
        try {
            Result<Map<String, Object>> result = authFeignClient.listUsers(1, 100, "admin");
            if (result == null || result.getData() == null) {
                return ids;
            }
            Object records = result.getData().get("records");
            if (records instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> row && row.get("id") instanceof Number number) {
                        ids.add(number.longValue());
                    }
                }
            }
        } catch (Exception e) {
            log.warn("获取管理员列表失败，跳过本次升级通知: {}", e.getMessage());
        }
        return ids;
    }
}
