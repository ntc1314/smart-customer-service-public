package com.smart.chat.websocket;

import com.alibaba.fastjson2.JSON;
import com.smart.chat.service.AiAutoReplyService;
import com.smart.chat.entity.ChatMessage;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.service.ChatMessageService;
import com.smart.chat.service.ChatSessionService;
import com.smart.common.constant.CommonConst;
import com.smart.common.utils.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpHeaders;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 聊天 WebSocket 处理器
 *
 * 会话路由：每条 WS 连接通过 "join" 消息或首条 "chat" 消息与一个聊天会话绑定，
 * broadcastToSession 只推送给该聊天会话的订阅者，避免跨会话串消息。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatWebSocketHandler extends TextWebSocketHandler implements SubProtocolCapable {

    private final ChatMessageService chatMessageService;
    private final ChatSessionService chatSessionService;
    private final AiAutoReplyService aiAutoReplyService;
    private final JwtUtil jwtUtil;

    /**
     * 声明支持 jwt 子协议：配合网关子协议鉴权（建议-11），WebSocket 握手时由
     * Spring 的 DefaultHandshakeHandler 据此回显 "jwt"，浏览器才会接受
     * new WebSocket(url, ['jwt', token]) 建立的连接（否则会因子协议不匹配被浏览器拒绝）。
     */
    @Override
    public List<String> getSubProtocols() {
        return List.of("jwt");
    }

    /** WS 连接 ID → WebSocketSession */
    private static final Map<String, WebSocketSession> SESSION_MAP = new ConcurrentHashMap<>();

    /** 用户 ID → WS 连接 ID（一用户一连接） */
    private static final Map<String, String> USER_SESSION_MAP = new ConcurrentHashMap<>();

    /** WS 连接 ID → 聊天会话 UUID（业务维度） */
    private static final Map<String, String> WS_TO_CHAT_MAP = new ConcurrentHashMap<>();

    /** WS 连接 ID → 用户角色（admin/staff/customer），用于向客服群体广播 */
    private static final Map<String, String> WS_TO_ROLE_MAP = new ConcurrentHashMap<>();

    /** 聊天会话 UUID → 订阅该会话的 WS 连接 ID 集合 */
    private static final Map<String, Set<String>> CHAT_TO_WS_MAP = new ConcurrentHashMap<>();

    /**
     * 订阅了「绩效实时看板」的 WS 连接 ID 集合（I7）。
     * 仅这些连接会收到 PERFORMANCE_DASHBOARD 定时推送，避免把看板数据广播给所有客服聊天连接。
     */
    private static final Map<String, String> PERF_SUBSCRIBERS = new ConcurrentHashMap<>();

    /**
     * 聊天会话 UUID → 最近一次「没有任何连接订阅」的时刻（毫秒）。
     * 用于识别访客排队期间关掉对话窗口的僵尸排队记录：
     * 会话一旦重新有人订阅就清除，避免刷新页面被误判为离开。
     */
    private static final Map<String, Long> CHAT_IDLE_SINCE_MAP = new ConcurrentHashMap<>();

    /**
     * WS 消息异步发送线程池（修诊断报告 6 背压机制）。
     * 把 socket 写操作异步化：慢客户端阻塞只反压线程池，不阻塞调用方（HTTP 请求线程 / WS 读线程）。
     * 队列满时采用 CallerRunsPolicy，由调用方线程兜底发送，形成自然背压而非丢弃消息。
     */
    private static final ExecutorService WS_SEND_EXECUTOR = new ThreadPoolExecutor(
            4, 16, 60L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(2048),
            r -> {
                Thread t = new Thread(r, "ws-send");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.CallerRunsPolicy());

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String wsId = session.getId();
        String userId = getUserId(session);
        if (userId == null) {
            log.warn("拒绝未通过 JWT 校验的 WebSocket 连接: wsId={}", wsId);
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        // P2 收尾：校验 token 是否过期（仅验合法性不够，过期 token 应拒绝握手）
        if (isTokenExpired(session)) {
            log.warn("拒绝已过期 JWT 的 WebSocket 连接: wsId={}, userId={}", wsId, userId);
            session.close(new CloseStatus(4401, "token expired"));
            return;
        }
        SESSION_MAP.put(wsId, session);

        if (userId != null) {
            USER_SESSION_MAP.put(userId, wsId);
        }

        String role = getRole(session);
        if (role != null) {
            WS_TO_ROLE_MAP.put(wsId, role.toLowerCase());
        }

        log.info("WebSocket 连接建立: wsId={}, userId={}, role={}", wsId, userId, role);

        session.sendMessage(new TextMessage(JSON.toJSONString(Map.of(
                "type", "connected",
                "sessionId", wsId,
                "message", "连接成功"
        ))));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage textMessage) throws Exception {
        String payload = textMessage.getPayload();
        log.debug("收到WebSocket消息: wsId={}, payload={}", session.getId(), payload);

        try {
            Map<String, Object> msgMap = JSON.parseObject(payload, Map.class);
            String type = String.valueOf(msgMap.getOrDefault("type", "")).toLowerCase();
            String chatSessionId = (String) msgMap.getOrDefault("sessionId", msgMap.get("chatSessionId"));

            if ("join".equals(type) && chatSessionId != null) {
                // 客服/客户打开某个会话时主动订阅，之后该会话的消息才会推给他
                registerWsToChat(session.getId(), chatSessionId);
                log.info("WS 订阅会话: wsId={}, chatSessionId={}", session.getId(), chatSessionId);
                session.sendMessage(new TextMessage(JSON.toJSONString(Map.of(
                        "type", "joined",
                        "sessionId", chatSessionId
                ))));

            } else if ("chat".equals(type) && chatSessionId != null) {
                String content = (String) msgMap.get("content");
                String senderType = (String) msgMap.get("senderType");
                Object senderIdObj = msgMap.get("senderId");
                if (senderIdObj == null) senderIdObj = msgMap.get("from");

                // 图片消息：contentType=IMAGE，图片地址优先用 mediaUrl，缺失时回退到 content
                String contentType = (String) msgMap.getOrDefault("contentType", CommonConst.CONTENT_TYPE_TEXT);
                String mediaUrl = (String) msgMap.get("mediaUrl");
                boolean isImage = CommonConst.CONTENT_TYPE_IMAGE.equals(contentType);
                if (isImage) {
                    if (content == null || content.isBlank()) content = mediaUrl;
                    if (mediaUrl == null || mediaUrl.isBlank()) mediaUrl = content;
                }

                if (content == null || content.isBlank()) return;

                // 首条消息自动绑定 WS → 聊天会话
                registerWsToChat(session.getId(), chatSessionId);

                // 保存客户消息
                ChatMessage chatMessage = new ChatMessage();
                chatMessage.setSessionId(chatSessionId);
                chatMessage.setSenderType(senderType != null ? senderType : CommonConst.SENDER_TYPE_CUSTOMER);
                chatMessage.setSenderId(parseSenderId(senderIdObj));
                chatMessage.setContent(content);
                chatMessage.setContentType(isImage ? CommonConst.CONTENT_TYPE_IMAGE : CommonConst.CONTENT_TYPE_TEXT);
                chatMessage.setMediaUrl(mediaUrl);

                chatMessageService.sendMessage(chatMessage);

                // 如果是客户消息且会话未分配客服（waiting 状态），异步调用 AI 自动应答
                boolean isCustomerMessage = CommonConst.SENDER_TYPE_CUSTOMER.equals(
                        senderType != null ? senderType : CommonConst.SENDER_TYPE_CUSTOMER);
                if (isCustomerMessage) {
                    // 刷新会话最后消息时间，供 active 空闲超时判断
                    chatSessionService.updateLastMessageTime(chatSessionId);
                    ChatSession sessionEntity = chatSessionService.getBySessionId(chatSessionId);
                    // 仅在 AI 会话且等待状态下自动应答，避免人工排队期间 AI 抢答；
                    // 图片消息不喂给 AI（content 为图片 URL，无文本语义）
                    boolean isAiSession = sessionEntity != null &&
                            CommonConst.SESSION_TYPE_AI.equals(sessionEntity.getType());
                    boolean isWaitingSession = sessionEntity != null &&
                            CommonConst.SESSION_STATUS_WAITING.equals(sessionEntity.getStatus());
                    if (isAiSession && isWaitingSession && !isImage) {
                        aiAutoReplyService.handleAiAutoReply(chatSessionId, content);
                    }
                }

                // 客服首条回复等待中的会话时自动接管，排队会话随之转为接待中
                boolean isStaffMessage = CommonConst.SENDER_TYPE_STAFF.equals(
                        senderType != null ? senderType : CommonConst.SENDER_TYPE_CUSTOMER);
                if (isStaffMessage) {
                    acceptWaitingSessionOnFirstReply(chatSessionId, senderIdObj, msgMap.get("staffName"));
                }

                // 先广播客户消息（保证客户端看到提问在 AI 回答之前）
                Map<String, Object> response = buildMessagePayload(chatMessage);
                broadcastToSession(chatSessionId, JSON.toJSONString(response));

            } else if ("ping".equals(type)) {
                session.sendMessage(new TextMessage(JSON.toJSONString(Map.of("type", "PONG", "eventType", "pong", "timestamp", System.currentTimeMillis()))));
            } else if ("subscribe_perf".equals(type)) {
                // I7 绩效看板订阅：后续 PERFORMANCE_DASHBOARD 定时推送只发给订阅者
                PERF_SUBSCRIBERS.put(session.getId(), session.getId());
                log.info("WS 订阅绩效看板: wsId={}", session.getId());
                session.sendMessage(new TextMessage(JSON.toJSONString(Map.of(
                        "type", "perf_subscribed",
                        "message", "已订阅绩效实时看板"
                ))));
            }

        } catch (Exception e) {
            log.error("处理WebSocket消息失败: {}", e.getMessage(), e);
            session.sendMessage(new TextMessage(JSON.toJSONString(Map.of(
                    "type", "error",
                    "message", "消息处理失败: " + e.getMessage()
            ))));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        String wsId = session.getId();
        String userId = getUserId(session);

        SESSION_MAP.remove(wsId);
        if (userId != null) USER_SESSION_MAP.remove(userId);
        WS_TO_ROLE_MAP.remove(wsId);
        PERF_SUBSCRIBERS.remove(wsId);

        // 清理会话路由映射
        String chatId = WS_TO_CHAT_MAP.remove(wsId);
        if (chatId != null) {
            Set<String> wsIds = CHAT_TO_WS_MAP.get(chatId);
            if (wsIds != null) {
                wsIds.remove(wsId);
                // 该会话已无任何订阅者：记录时刻，供排队调度判断访客是否已离开
                if (wsIds.isEmpty()) {
                    CHAT_IDLE_SINCE_MAP.put(chatId, System.currentTimeMillis());
                }
            }
        }

        log.info("WebSocket 连接关闭: wsId={}, userId={}, status={}", wsId, userId, status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        log.error("WebSocket 传输错误: wsId={}, error={}", session.getId(), exception.getMessage());
        if (session.isOpen()) {
            session.close(CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    public boolean supportsPartialMessages() {
        return false;
    }

    // ─────────────────────────────────────────────────────────
    // 公开方法：供其他服务（如 AI 回调）推送消息
    // ─────────────────────────────────────────────────────────

    /**
     * 向指定聊天会话的所有订阅者广播消息。
     * 只有通过 "join" 或首条 "chat" 消息注册过的连接才会收到推送。
     */
    public void broadcastToSession(String chatSessionId, String message) {
        Set<String> wsIds = CHAT_TO_WS_MAP.getOrDefault(chatSessionId, Set.of());
        if (wsIds.isEmpty()) {
            log.debug("聊天会话 {} 暂无订阅者，消息不推送", chatSessionId);
            return;
        }
        for (String wsId : wsIds) {
            WebSocketSession session = SESSION_MAP.get(wsId);
            if (session != null && session.isOpen()) {
                // 异步发送：慢客户端阻塞只占用线程池，不阻塞调用方（HTTP/WS 读线程）
                WS_SEND_EXECUTOR.submit(() -> {
                    try {
                        session.sendMessage(new TextMessage(message));
                    } catch (IOException e) {
                        log.error("推送消息失败: wsId={}, error={}", wsId, e.getMessage());
                    }
                });
            }
        }
    }

    /**
     * 定时清理已关闭的 WebSocket 连接（修诊断报告 6，每 5 分钟）。
     * 客户端异常断开可能不触发 afterConnectionClosed，导致 SESSION_MAP 残留 WebSocketSession
     * 缓冲造成内存泄漏；此处兜底清理，并同步清掉其余按 wsId 维度的映射。
     * <p>（USER_SESSION_MAP 为 userId→wsId，正常关闭由 afterConnectionClosed 清理，此处仅清理主映射与按 wsId 维度映射。）
     */
    @Scheduled(fixedDelay = 300000)
    public void cleanupClosedSessions() {
        int removed = 0;
        Iterator<Map.Entry<String, WebSocketSession>> it = SESSION_MAP.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, WebSocketSession> entry = it.next();
            if (entry.getValue().isOpen()) {
                continue;
            }
            String wsId = entry.getKey();
            it.remove();
            WS_TO_ROLE_MAP.remove(wsId);
            String chatId = WS_TO_CHAT_MAP.remove(wsId);
            if (chatId != null) {
                Set<String> set = CHAT_TO_WS_MAP.get(chatId);
                if (set != null) {
                    set.remove(wsId);
                }
                CHAT_IDLE_SINCE_MAP.remove(chatId);
            }
            removed++;
        }
        if (removed > 0) {
            log.info("定时清理已关闭 WebSocket 连接: count={}", removed);
        }
    }

    /**
     * 向指定用户（按用户 ID）发送消息。
     */
    public void sendToUser(String userId, String message) {
        String wsId = USER_SESSION_MAP.get(userId);
        if (wsId == null) return;
        WebSocketSession session = SESSION_MAP.get(wsId);
        if (session != null && session.isOpen()) {
            try {
                session.sendMessage(new TextMessage(message));
            } catch (IOException e) {
                log.error("向用户发送消息失败: userId={}, error={}", userId, e.getMessage());
            }
        }
    }

    /**
     * 向所有在线客服（staff/admin）广播消息，用于新会话接入等全局通知。
     */
    public void broadcastToStaff(String message) {
        for (Map.Entry<String, String> entry : WS_TO_ROLE_MAP.entrySet()) {
            String role = entry.getValue();
            if (!"staff".equals(role) && !"admin".equals(role)) {
                continue;
            }
            WebSocketSession session = SESSION_MAP.get(entry.getKey());
            if (session != null && session.isOpen()) {
                // 异步发送：与 broadcastToSession / broadcastPerformance 一致，避免慢客服 WS 阻塞调用方
                // （I8 情绪告警、新会话接入、AI 转人工确认多经 Feign 链触发，同步发会被慢客户端拖垮 HTTP 线程）
                final String wsId = entry.getKey();
                WS_SEND_EXECUTOR.submit(() -> {
                    try {
                        session.sendMessage(new TextMessage(message));
                    } catch (IOException e) {
                        log.error("向客服推送消息失败: wsId={}, error={}", wsId, e.getMessage());
                    }
                });
            }
        }
    }

    /**
     * 向订阅了「绩效实时看板」的客户端推送数据（I7）。仅推送给发送过 subscribe_perf 的连接，
     * 未订阅时静默跳过。连接失效者在此惰性移除。
     */
    public void broadcastPerformance(String message) {
        if (PERF_SUBSCRIBERS.isEmpty()) {
            return;
        }
        for (String wsId : new java.util.ArrayList<>(PERF_SUBSCRIBERS.keySet())) {
            WebSocketSession session = SESSION_MAP.get(wsId);
            if (session != null && session.isOpen()) {
                WS_SEND_EXECUTOR.submit(() -> {
                    try {
                        session.sendMessage(new TextMessage(message));
                    } catch (IOException e) {
                        log.error("推送绩效看板失败: wsId={}, error={}", wsId, e.getMessage());
                        PERF_SUBSCRIBERS.remove(wsId);
                    }
                });
            } else {
                PERF_SUBSCRIBERS.remove(wsId);
            }
        }
    }

    /**
     * 广播「新会话」事件给所有在线客服，让客服端无需等待轮询即可看到新接入/新排队的会话。
     */
    public void broadcastNewSession(ChatSession session) {
        if (session == null) return;
        Map<String, Object> sessionPayload = new HashMap<>();
        sessionPayload.put("id", session.getSessionId());
        sessionPayload.put("sessionId", session.getSessionId());
        sessionPayload.put("customerId", session.getCustomerId() == null ? null : String.valueOf(session.getCustomerId()));
        sessionPayload.put("customerName", session.getCustomerName());
        sessionPayload.put("staffId", session.getStaffId() == null ? null : String.valueOf(session.getStaffId()));
        sessionPayload.put("staffName", session.getStaffName());
        sessionPayload.put("type", session.getType());
        sessionPayload.put("status", session.getStatus());
        sessionPayload.put("channel", session.getChannel());
        sessionPayload.put("startTime", session.getCreateTime() == null ? null : session.getCreateTime().toString());
        sessionPayload.put("unread", 1);

        Map<String, Object> event = new HashMap<>();
        event.put("type", "NEW_SESSION");
        event.put("eventType", "new_session");
        event.put("session", sessionPayload);
        broadcastToStaff(JSON.toJSONString(event));
    }

    /**
     * 广播「AI 建议将会话移交人工」的确认请求。
     *
     * <p>事件会发给所有在线客服，但只有 targetStaffId 指向的客服需要弹确认框，
     * 其余客服直接忽略。目标客服由服务端按「空闲等待最久优先」挑出，
     * 忙碌/离开/离线的客服不会被选为目标，因此不会被打扰。
     */
    public void broadcastAiTransferConfirm(ChatSession session, Long targetStaffId) {
        if (session == null || targetStaffId == null) {
            return;
        }
        Map<String, Object> sessionPayload = new HashMap<>();
        sessionPayload.put("id", session.getSessionId());
        sessionPayload.put("sessionId", session.getSessionId());
        sessionPayload.put("customerId", session.getCustomerId() == null ? null : String.valueOf(session.getCustomerId()));
        sessionPayload.put("customerName", session.getCustomerName());
        sessionPayload.put("type", session.getType());
        sessionPayload.put("status", session.getStatus());
        sessionPayload.put("transferSource", session.getTransferSource());
        sessionPayload.put("queuedAt", session.getQueuedAt() == null ? null : session.getQueuedAt().toString());

        Map<String, Object> event = new HashMap<>();
        event.put("type", "AI_TRANSFER_CONFIRM");
        event.put("eventType", "ai_transfer_confirm");
        event.put("session", sessionPayload);
        event.put("targetStaffId", String.valueOf(targetStaffId));
        broadcastToStaff(JSON.toJSONString(event));
        log.info("广播AI转人工确认请求: sessionId={}, targetStaffId={}", session.getSessionId(), targetStaffId);
    }

    /**
     * 判断访客是否已经离开对话（用于清理排队中的僵尸记录）。
     *
     * <p>判定条件：该会话当前没有任何 WebSocket 订阅者，且这种「无人订阅」的状态
     * 已经持续超过宽限期。宽限期用于过滤刷新页面、网络闪断等短时断开。
     *
     * @param chatSessionId 会话ID
     * @param graceMillis   宽限期（毫秒）
     */
    public boolean isVisitorLeft(String chatSessionId, long graceMillis) {
        if (chatSessionId == null) {
            return false;
        }
        Set<String> wsIds = CHAT_TO_WS_MAP.get(chatSessionId);
        if (wsIds != null && !wsIds.isEmpty()) {
            return false;
        }
        Long idleSince = CHAT_IDLE_SINCE_MAP.get(chatSessionId);
        return idleSince != null && System.currentTimeMillis() - idleSince >= graceMillis;
    }

    /**
     * 判断某会话当前是否仍有活跃的 WebSocket 订阅者（客户/客服仍在线）。
     * 用于空闲会话误关护栏：客户只是看长消息/思考未发消息时不应被关闭。
     */
    public boolean isSessionConnected(String chatSessionId) {
        if (chatSessionId == null) {
            return false;
        }
        Set<String> wsIds = CHAT_TO_WS_MAP.get(chatSessionId);
        return wsIds != null && !wsIds.isEmpty();
    }

    /**
     * 广播会话状态变更事件（status/type/staffId），让客服端/客户端实时更新本地状态。
     */
    public void broadcastSessionUpdated(String sessionId, String action) {
        ChatSession session = chatSessionService.getBySessionId(sessionId);
        Map<String, Object> event = new HashMap<>();
        event.put("type", "SESSION_UPDATED");
        event.put("eventType", "session_updated");
        event.put("sessionId", sessionId);
        event.put("action", action);
        if (session != null) {
            event.put("status", session.getStatus());
            event.put("sessionType", session.getType());
            event.put("staffId", session.getStaffId() == null ? null : String.valueOf(session.getStaffId()));
            event.put("staffName", session.getStaffName());
            // 客服账号：访客端「人工客服已接入」提示需按固定文案展示
            event.put("staffAccount", session.getStaffAccount());
        }
        broadcastToSession(sessionId, JSON.toJSONString(event));
    }

    /**
     * 广播「消息已读」回执。
     *
     * <p>事件发给该会话的全部订阅者，由前端自行按角色过滤：
     * 只有 {@code readerRole} 与「自己的角色」不同的客户端，才会把「自己发送的消息」刷新为已读。
     * 这样同一份广播天然覆盖了「发送方多设备」与「阅读方自己收到自己的回执」两种情况：
     * 阅读方忽略该事件（readerRole 与自己相同），发送方的所有设备都会把气泡刷成「已读」。
     *
     * @param chatSessionId 会话ID
     * @param readerRole    阅读者角色（customer / staff / admin），此处归一化为 customer / staff
     */
    public void broadcastMessageRead(String chatSessionId, String readerRole) {
        if (chatSessionId == null) {
            return;
        }
        Map<String, Object> event = new HashMap<>();
        event.put("type", "MESSAGE_READ");
        event.put("eventType", "message_read");
        event.put("sessionId", chatSessionId);
        event.put("readStatus", CommonConst.READ_STATUS_READ);
        event.put("readerRole", normalizeReaderRole(readerRole));
        event.put("readTime", java.time.LocalDateTime.now().toString());
        broadcastToSession(chatSessionId, JSON.toJSONString(event));
    }

    /**
     * 阅读者角色归一化，必须与 ChatMessageServiceImpl#normalizeReaderRole 保持一致：
     * admin 与 staff 看到的是同一份会话消息，统一归到 staff 口径，避免出现
     * 「角标按 staff 口径算、回执按 admin 口径判」导致的读写不匹配。
     */
    private String normalizeReaderRole(String readerRole) {
        if (CommonConst.SENDER_TYPE_CUSTOMER.equalsIgnoreCase(readerRole)) {
            return CommonConst.SENDER_TYPE_CUSTOMER;
        }
        return CommonConst.SENDER_TYPE_STAFF;
    }

    /**
     * 客服首次回复等待中的会话时自动接管，排队会话随之转为接待中并通知客户。
     */
    private void acceptWaitingSessionOnFirstReply(String chatSessionId, Object senderIdObj, Object staffNameObj) {
        try {
            ChatSession sessionEntity = chatSessionService.getBySessionId(chatSessionId);
            if (sessionEntity == null || !CommonConst.SESSION_STATUS_WAITING.equals(sessionEntity.getStatus())) {
                return;
            }
            Long staffId = parseSenderId(senderIdObj);
            if (staffId == null) return;
            String staffName = staffNameObj == null ? null : String.valueOf(staffNameObj);
            chatSessionService.acceptSession(chatSessionId, staffId, staffName);
            broadcastSessionUpdated(chatSessionId, "accepted");
            log.info("客服回复自动接管会话: sessionId={}, staffId={}", chatSessionId, staffId);
        } catch (Exception e) {
            log.warn("客服回复自动接管异常（可能已被接管或关闭）: sessionId={}, error={}",
                    chatSessionId, e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────
    // 私有工具方法
    // ─────────────────────────────────────────────────────────

    /**
     * 建立 WS 连接与聊天会话的绑定关系。
     * 若该 WS 连接之前绑定了其他会话，先解除旧绑定再建立新绑定。
     */
    private void registerWsToChat(String wsId, String chatSessionId) {
        String oldChatId = WS_TO_CHAT_MAP.put(wsId, chatSessionId);
        if (oldChatId != null && !oldChatId.equals(chatSessionId)) {
            Set<String> oldSet = CHAT_TO_WS_MAP.get(oldChatId);
            if (oldSet != null) oldSet.remove(wsId);
        }
        CHAT_TO_WS_MAP.computeIfAbsent(chatSessionId, k -> ConcurrentHashMap.newKeySet()).add(wsId);
        // 重新有人订阅：清除空闲计时，避免刷新页面被误判为访客已离开
        CHAT_IDLE_SINCE_MAP.remove(chatSessionId);
    }

    private Long parseSenderId(Object value) {
        if (value == null) return null;
        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** 构建推送给前端的消息体（Long 主键转字符串，避免 JS 精度丢失） */
    private Map<String, Object> buildMessagePayload(ChatMessage msg) {
        String idStr = msg.getId() == null ? null : String.valueOf(msg.getId());
        String senderIdStr = msg.getSenderId() == null ? null : String.valueOf(msg.getSenderId());
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "CHAT");
        payload.put("eventType", "chat");
        payload.put("sessionId", msg.getSessionId());
        payload.put("id", idStr);
        payload.put("senderType", msg.getSenderType());
        payload.put("senderId", senderIdStr);
        payload.put("from", senderIdStr == null ? msg.getSenderType() : senderIdStr);
        payload.put("content", msg.getContent());
        payload.put("contentType", msg.getContentType());
        payload.put("mediaUrl", msg.getMediaUrl());
        // 新消息的已读状态随消息一起下发：接收方离线、稍后拉历史时也靠该字段还原回执，
        // 不能只依赖 MESSAGE_READ 实时事件（否则断线期间产生的已读状态在刷新后丢失）。
        payload.put("readStatus", msg.getReadStatus() == null ? CommonConst.READ_STATUS_UNREAD : msg.getReadStatus());
        payload.put("timestamp", msg.getCreateTime() == null ? System.currentTimeMillis() : msg.getCreateTime().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        payload.put("createTime", msg.getCreateTime() == null ? null : msg.getCreateTime().toString());
        return payload;
    }

    /** 从 WS 握手请求中取出 token。
     *  优先级：① 网关透传头 X-Ws-Token（子协议方案下 token 不再走 URL）
     *          ② 子协议头 Sec-WebSocket-Protocol: jwt, <token>
     *          ③ 兜底 URL query ?token=（兼容旧前端 / 直接连网关 / 非浏览器客户端） */
    private String getToken(WebSocketSession session) {
        HttpHeaders headers = session.getHandshakeHeaders();

        // ① 网关注入的 token 透传头（最可靠：网关鉴权后一定会带上）
        String wsToken = headers.getFirst("X-Ws-Token");
        if (wsToken != null && !wsToken.isBlank()) {
            return wsToken;
        }

        // ② 子协议方案：浏览器把 token 放在 Sec-WebSocket-Protocol: jwt, <token>
        String subProto = headers.getFirst("Sec-WebSocket-Protocol");
        if (subProto != null) {
            String[] parts = subProto.split(",");
            if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                return parts[1].trim();
            }
        }

        // ③ 兜底：URL query 参数
        if (session.getUri() != null && session.getUri().getQuery() != null) {
            for (String param : session.getUri().getQuery().split("&")) {
                int sep = param.indexOf('=');
                String key = sep > 0 ? URLDecoder.decode(param.substring(0, sep), StandardCharsets.UTF_8) : param;
                String val = sep > 0 ? URLDecoder.decode(param.substring(sep + 1), StandardCharsets.UTF_8) : "";
                if ("token".equals(key)) return val;
            }
        }
        return null;
    }

    /** 从 WS 握手 URI 的 query string 中解析 JWT 并取出 userId */
    private String getUserId(WebSocketSession session) {
        String token = getToken(session);
        if (token == null || token.isBlank()) return null;
        try {
            return jwtUtil.parseToken(token).getSubject();
        } catch (Exception e) {
            log.warn("WebSocket token 校验失败: {}", e.getMessage());
            return null;
        }
    }

    /** 判断 WS 握手 token 是否已过期（过期应拒绝连接，区别于非法 token） */
    private boolean isTokenExpired(WebSocketSession session) {
        String token = getToken(session);
        if (token == null || token.isBlank()) return false;
        try {
            // parseToken 在过期时会抛 ExpiredJwtException
            return jwtUtil.parseToken(token).getExpiration().before(new java.util.Date());
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 从 WS 握手 URI 的 query string 中解析 JWT 并取出角色 */
    private String getRole(WebSocketSession session) {
        String token = getToken(session);
        if (token == null || token.isBlank()) return null;
        try {
            return jwtUtil.parseToken(token).get("role", String.class);
        } catch (Exception e) {
            return null;
        }
    }
}
