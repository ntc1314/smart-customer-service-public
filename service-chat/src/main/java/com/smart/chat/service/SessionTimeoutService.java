package com.smart.chat.service;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.feign.WorkOrderFeignClient;
import com.smart.chat.websocket.ChatWebSocketHandler;
import com.smart.common.constant.CommonConst;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话超时处理服务
 * 定时扫描超时未处理的转人工会话，自动创建工单；active 会话客户长时间无消息自动关闭
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionTimeoutService {

    private final ChatSessionService chatSessionService;
    private final WorkOrderFeignClient workOrderFeignClient;
    private final ChatWebSocketHandler webSocketHandler;

    /** 转人工等待超时阈值（分钟） */
    private static final int TIMEOUT_MINUTES = 5;

    /** active 会话客户无消息空闲超时阈值（分钟） */
    private static final int ACTIVE_IDLE_TIMEOUT_MINUTES = 5;

    /** 记录已处理的会话ID，避免重复创建工单 */
    private final Set<String> processedSessions = ConcurrentHashMap.newKeySet();

    /** 最大重试次数 */
    private static final int MAX_RETRIES = 10;

    /** 记录失败次数 */
    private final Map<String, Integer> retryCount = new ConcurrentHashMap<>();

    /**
     * 每30秒扫描一次超时等待会话
     */
    @Scheduled(fixedDelay = 30000)
    public void handleTimeoutSessions() {
        try {
            List<ChatSession> waitingSessions = chatSessionService.getWaitingQueue();

            LocalDateTime now = LocalDateTime.now();
            for (ChatSession session : waitingSessions) {
                // 幂等性检查：已处理过的会话跳过
                if (processedSessions.contains(session.getSessionId())) {
                    continue;
                }

                // 检查重试次数
                int retries = retryCount.getOrDefault(session.getSessionId(), 0);
                if (retries >= MAX_RETRIES) {
                    log.error("【告警】会话超时工单创建失败次数达到上限，停止重试: sessionId={}, customerId={}, customerName={}, 等待时长={}分钟, 请人工介入处理",
                            session.getSessionId(),
                            session.getCustomerId(),
                            session.getCustomerName(),
                            java.time.Duration.between(session.getCreateTime(), now).toMinutes());

                    // 发送告警通知给WebSocket客户端
                    try {
                        webSocketHandler.broadcastToSession(session.getSessionId(), JSON.toJSONString(Map.of(
                                "type", "ALERT",
                                "eventType", "workorder-create-failed",
                                "sessionId", session.getSessionId(),
                                "message", "系统异常，工单创建失败，请联系客服处理"
                        )));
                    } catch (Exception ex) {
                        log.error("发送告警消息失败: sessionId={}", session.getSessionId(), ex);
                    }

                    // 标记已处理并清理重试计数
                    processedSessions.add(session.getSessionId());
                    retryCount.remove(session.getSessionId());

                    // 强制关闭会话，避免永久占用资源
                    try {
                        chatSessionService.closeSession(session.getSessionId());
                        log.info("已强制关闭超时会话: sessionId={}", session.getSessionId());
                    } catch (Exception ex) {
                        log.error("强制关闭会话失败: sessionId={}", session.getSessionId(), ex);
                    }
                    continue;
                }

                // 排队超时从"进入排队的时间"起算；兼容历史没有 queued_at 的排队会话，回退到会话创建时间
                LocalDateTime expireBase = session.getQueuedAt() != null ? session.getQueuedAt() : session.getCreateTime();
                if (expireBase != null && expireBase.plusMinutes(TIMEOUT_MINUTES).isBefore(now)) {
                    boolean success = autoCreateTicket(session);
                    if (success) {
                        chatSessionService.closeSession(session.getSessionId());
                        processedSessions.add(session.getSessionId());
                        retryCount.remove(session.getSessionId());
                        log.info("会话超时自动创建工单并关闭: sessionId={}, customerId={}",
                                session.getSessionId(), session.getCustomerId());
                    } else {
                        // 创建失败，增加重试计数
                        retryCount.put(session.getSessionId(), retries + 1);
                        log.warn("会话超时工单创建失败，将在下次重试: sessionId={}, retries={}/{}",
                                session.getSessionId(), retries + 1, MAX_RETRIES);
                    }
                }
            }

            // 清理已关闭会话的记录（避免内存泄漏）
            cleanupProcessedSessions();
        } catch (Exception e) {
            log.error("处理超时会话异常", e);
        }
    }

    /**
     * 每分钟扫描一次 active 会话，客户 5 分钟无新消息自动关闭会话。
     */
    @Scheduled(fixedDelay = 60000)
    public void handleActiveIdleSessions() {
        try {
            LocalDateTime idleBefore = LocalDateTime.now().minusMinutes(ACTIVE_IDLE_TIMEOUT_MINUTES);
            LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(ChatSession::getStatus, CommonConst.SESSION_STATUS_ACTIVE)
                    .and(w -> w.isNull(ChatSession::getLastMessageTime)
                            .or().lt(ChatSession::getLastMessageTime, idleBefore));
            List<ChatSession> activeSessions = chatSessionService.list(wrapper);
            for (ChatSession session : activeSessions) {
                // #18 护栏：客户 WebSocket 仍连着（只是看长消息/思考未发消息）不关闭，避免误关
                if (webSocketHandler.isSessionConnected(session.getSessionId())) {
                    continue;
                }
                try {
                    log.info("active 会话客户长时间无消息，自动关闭: sessionId={}, lastMessageTime={}",
                            session.getSessionId(), session.getLastMessageTime());
                    chatSessionService.closeSession(session.getSessionId());
                    webSocketHandler.broadcastSessionUpdated(session.getSessionId(), "closed");
                } catch (Exception ex) {
                    log.warn("关闭空闲 active 会话失败: sessionId={}, error={}",
                            session.getSessionId(), ex.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("处理 active 会话空闲超时异常", e);
        }
    }

    /**
     * 自动创建工单
     * @return 是否创建成功
     */
    private boolean autoCreateTicket(ChatSession session) {
        Map<String, Object> workOrder = new HashMap<>();
        workOrder.put("customerId", session.getCustomerId());
        workOrder.put("customerName", session.getCustomerName());
        workOrder.put("category", "系统自动");
        workOrder.put("priority", CommonConst.PRIORITY_MEDIUM);
        workOrder.put("description", String.format(
                "【自动创建】客户 %s 转人工等待超时。\n会话ID：%s\n创建时间：%s\n渠道：%s",
                session.getCustomerName() != null ? session.getCustomerName() : "未知",
                session.getSessionId(),
                session.getCreateTime(),
                session.getChannel()));
        workOrder.put("relatedChatId", session.getSessionId());
        workOrder.put("status", CommonConst.WORKORDER_STATUS_PENDING);

        try {
            Result<Map<String, Object>> result = workOrderFeignClient.createWorkOrder(workOrder);
            if (result != null && (result.getCode() == 200 || result.getCode() == 0)) {
                log.info("自动创建工单成功: sessionId={}", session.getSessionId());
                webSocketHandler.broadcastToSession(session.getSessionId(), JSON.toJSONString(Map.of(
                        "type", "TICKET_CREATED",
                        "eventType", "ticket-created",
                        "sessionId", session.getSessionId(),
                        "message", "人工客服长时间未接入，系统已自动创建工单，请在我的工单中查看进度"
                )));
                return true;
            } else {
                log.error("自动创建工单失败: sessionId={}, result={}", session.getSessionId(),
                        result != null ? result.getMessage() : "null");
                return false;
            }
        } catch (Exception e) {
            log.error("自动创建工单异常: sessionId={}", session.getSessionId(), e);
            return false;
        }
    }

    /**
     * 清理已处理会话记录，防止内存泄漏
     * 保留最近1000条记录
     */
    private void cleanupProcessedSessions() {
        if (processedSessions.size() > 1000) {
            List<ChatSession> allSessions = chatSessionService.list();
            Set<String> activeSessions = new HashSet<>();
            allSessions.forEach(s -> activeSessions.add(s.getSessionId()));

            processedSessions.removeIf(sessionId -> !activeSessions.contains(sessionId));
            log.info("清理已处理会话记录，当前数量: {}", processedSessions.size());
        }
    }
}
