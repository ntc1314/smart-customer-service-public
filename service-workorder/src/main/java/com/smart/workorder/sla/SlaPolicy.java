package com.smart.workorder.sla;

import com.smart.workorder.entity.WorkOrder;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 工单 SLA 策略：按优先级定义「首次响应 / 解决」时限，并计算倒计时状态。
 * <p>时限取值兼顾演示可观测性（urgent 15 分钟内即可看到临近超时）：
 * <ul>
 *   <li>urgent：响应 15 分钟，解决 4 小时</li>
 *   <li>high：响应 30 分钟，解决 8 小时</li>
 *   <li>medium：响应 2 小时，解决 24 小时</li>
 *   <li>low：响应 8 小时，解决 48 小时</li>
 * </ul>
 */
public final class SlaPolicy {

    /** SLA 状态：正常 */
    public static final String STATUS_NORMAL = "normal";
    /** SLA 状态：临近超时（剩余时间 ≤ 总时长 20%） */
    public static final String STATUS_WARNING = "warning";
    /** SLA 状态：已超时 */
    public static final String STATUS_OVERDUE = "overdue";

    /** 临近超时阈值：剩余时间占总时长的比例 */
    private static final double WARNING_RATIO = 0.2;

    private SlaPolicy() {
    }

    /** 首次响应时限（分钟） */
    public static int responseMinutes(String priority) {
        return switch (normalize(priority)) {
            case "urgent" -> 15;
            case "high" -> 30;
            case "medium" -> 120;
            default -> 480;
        };
    }

    /** 解决时限（分钟） */
    public static int resolveMinutes(String priority) {
        return switch (normalize(priority)) {
            case "urgent" -> 240;
            case "high" -> 480;
            case "medium" -> 1440;
            default -> 2880;
        };
    }

    /**
     * 建单时写入两个截止时间。已存在截止时间的工单不覆盖（避免重算导致 SLA 漂移）。
     */
    public static void applyDeadlines(WorkOrder workOrder, LocalDateTime base) {
        if (workOrder.getResponseDeadline() != null || workOrder.getResolveDeadline() != null) {
            return;
        }
        LocalDateTime start = base != null ? base : LocalDateTime.now();
        workOrder.setResponseDeadline(start.plusMinutes(responseMinutes(workOrder.getPriority())));
        workOrder.setResolveDeadline(start.plusMinutes(resolveMinutes(workOrder.getPriority())));
        workOrder.setSlaStatus(STATUS_NORMAL);
        workOrder.setEscalated(0);
    }

    /**
     * 评估当前 SLA 状态（以解决截止时间为准；已解决/关闭的工单由调用方跳过）。
     */
    public static String evaluate(WorkOrder workOrder, LocalDateTime now) {
        LocalDateTime deadline = workOrder.getResolveDeadline();
        if (deadline == null) {
            return STATUS_NORMAL;
        }
        if (!now.isBefore(deadline)) {
            return STATUS_OVERDUE;
        }
        LocalDateTime start = workOrder.getCreateTime();
        if (start == null) {
            return STATUS_NORMAL;
        }
        long total = Duration.between(start, deadline).toMinutes();
        long left = Duration.between(now, deadline).toMinutes();
        if (total > 0 && left <= Math.max(1L, (long) Math.floor(total * WARNING_RATIO))) {
            return STATUS_WARNING;
        }
        return STATUS_NORMAL;
    }

    /** 剩余时间（分钟，可为负表示已超时），用于前端/接口提示 */
    public static long remainMinutes(WorkOrder workOrder, LocalDateTime now) {
        LocalDateTime deadline = workOrder.getResolveDeadline();
        if (deadline == null) {
            return Long.MAX_VALUE;
        }
        return Duration.between(now, deadline).toMinutes();
    }

    private static String normalize(String priority) {
        return priority == null ? "medium" : priority.trim().toLowerCase();
    }
}
