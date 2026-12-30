package com.smart.workorder.notify;

import lombok.Getter;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Converts work-order domain events into persisted in-app notifications. */
@Component
public class WorkOrderEventListener {
    private final NotificationService notificationService;

    public WorkOrderEventListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @EventListener
    public void onAssigned(WorkOrderAssignedEvent event) {
        notificationService.create(toUserId(event.getHandler()), "ASSIGNED", "工单已指派",
                "工单 " + event.getOrderId() + " 已指派给您", event.getOrderId());
    }

    @EventListener
    public void onTransferred(WorkOrderTransferredEvent event) {
        Long oldId = toUserId(event.getOldHandler());
        Long newId = toUserId(event.getNewHandler());
        notificationService.create(oldId, "TRANSFERRED", "工单已转派",
                "工单 " + event.getOrderId() + " 已转派给其他处理人", event.getOrderId());
        notificationService.create(newId, "TRANSFERRED", "收到转派工单",
                "工单 " + event.getOrderId() + " 已转派给您", event.getOrderId());
    }

    @EventListener
    public void onReopened(WorkOrderReopenedEvent event) {
        notificationService.create(toUserId(event.getHandler()), "REOPENED", "工单已重开",
                "工单 " + event.getOrderId() + " 已重开，请继续处理", event.getOrderId());
    }

    @EventListener
    public void onResolved(WorkOrderResolvedEvent event) {
        if (event.getCustomerId() == null) return;
        notificationService.create(event.getCustomerId(), "RESOLVED", "工单已解决",
                "工单 " + event.getOrderId() + " 已解决，请查看处理结果", event.getOrderId());
    }

    private Long toUserId(String value) {
        if (value == null || value.isBlank()) return null;
        try { return Long.valueOf(value); } catch (NumberFormatException ignored) { return null; }
    }

    @Getter
    public static class WorkOrderAssignedEvent {
        private final Long orderId; private final String handler;
        public WorkOrderAssignedEvent(Long orderId, String handler) { this.orderId = orderId; this.handler = handler; }
    }
    @Getter
    public static class WorkOrderTransferredEvent {
        private final Long orderId; private final String oldHandler; private final String newHandler;
        public WorkOrderTransferredEvent(Long orderId, String oldHandler, String newHandler) { this.orderId = orderId; this.oldHandler = oldHandler; this.newHandler = newHandler; }
    }
    @Getter
    public static class WorkOrderReopenedEvent {
        private final Long orderId; private final String handler;
        public WorkOrderReopenedEvent(Long orderId, String handler) { this.orderId = orderId; this.handler = handler; }
    }

    @Getter
    public static class WorkOrderResolvedEvent {
        private final Long orderId; private final Long customerId;
        public WorkOrderResolvedEvent(Long orderId, Long customerId) { this.orderId = orderId; this.customerId = customerId; }
    }
}
