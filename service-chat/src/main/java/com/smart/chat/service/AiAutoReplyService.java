package com.smart.chat.service;

import com.alibaba.fastjson2.JSON;
import com.smart.chat.entity.ChatMessage;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.feign.AiFeignClient;
import com.smart.chat.websocket.ChatWebSocketHandler;
import com.smart.common.constant.CommonConst;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * AI 自动应答服务（独立 Bean，确保 @Async 通过代理生效）
 *
 * 从 ChatWebSocketHandler 拆出，避免同类内部 this. 调用导致 Spring AOP 无法拦截。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAutoReplyService {

    private final AiFeignClient aiFeignClient;
    private final ChatMessageService chatMessageService;
    private final ChatSessionService chatSessionService;

    /**
     * 延迟注入：AiAutoReplyService 与 ChatWebSocketHandler 互为依赖，
     * 若都用构造器注入会形成循环依赖（Spring Boot 2.6+ 直接启动失败），
     * 故此处用 @Lazy 字段注入打破循环。
     */
    @Lazy
    @Autowired
    private ChatWebSocketHandler chatWebSocketHandler;

    /**
     * 异步调用 AI 服务处理客户消息，并将 AI 回复保存并推送。
     * 必须通过注入的代理调用此方法，不能在目标类内部用 this. 调用。
     */
    @Async
    public void handleAiAutoReply(String chatSessionId, String customerMessage) {
        try {
            log.info("AI 自动应答：sessionId={}, message={}", chatSessionId,
                    customerMessage.length() > 50 ? customerMessage.substring(0, 50) + "..." : customerMessage);

            Map<String, String> request = new HashMap<>();
            request.put("sessionId", chatSessionId);
            request.put("message", customerMessage);

            Result<Map<String, Object>> result = aiFeignClient.chat(request);

            if (result != null && result.getCode() == 200 && result.getData() != null) {
                Map<String, Object> aiResult = result.getData();
                String answer = (String) aiResult.getOrDefault("answer", "抱歉，暂时无法回答您的问题，建议转人工客服。");
                String source = String.valueOf(aiResult.getOrDefault("source", "TFIDF"));
                Boolean isTransferred = (Boolean) aiResult.getOrDefault("isTransferredToHuman", false);

                // 保存 AI 回复
                ChatMessage aiMessage = new ChatMessage();
                aiMessage.setSessionId(chatSessionId);
                aiMessage.setSenderType(CommonConst.SENDER_TYPE_AI);
                aiMessage.setContent(answer);
                chatMessageService.sendMessage(aiMessage);

                // 推送 AI 回复
                Map<String, Object> response = buildMessagePayload(aiMessage);
                response.put("source", source);
                chatWebSocketHandler.broadcastToSession(chatSessionId, JSON.toJSONString(response));

                log.info("AI 应答成功：sessionId={}, answerLength={}, isTransferred={}",
                        chatSessionId, answer.length(), isTransferred);

                // 如果 AI 标记需要转人工，使用幂等更新
                if (Boolean.TRUE.equals(isTransferred)) {
                    log.warn("AI 建议转人工：sessionId={}", chatSessionId);
                    try {
                        ChatSession session = chatSessionService.getBySessionId(chatSessionId);
                        // 仅当仍为 AI 会话时才执行转人工，避免重复调用抛异常
                        if (session != null && CommonConst.SESSION_TYPE_AI.equals(session.getType())) {
                            // 以 AI 自动判定为来源发起转人工，后续是否需客服确认由系统开关决定
                            Map<String, Object> transferResult =
                                    chatSessionService.transferToHuman(chatSessionId, CommonConst.TRANSFER_SOURCE_AI);
                            boolean connected = Boolean.TRUE.equals(transferResult.get("connected"));
                            if (connected) {
                                chatWebSocketHandler.broadcastSessionUpdated(chatSessionId, "assigned");
                            } else {
                                chatWebSocketHandler.broadcastToSession(chatSessionId, JSON.toJSONString(Map.of(
                                        "type", "TRANSFER",
                                        "eventType", "transfer",
                                        "sessionId", chatSessionId,
                                        "message", String.valueOf(transferResult.get("message"))
                                )));
                            }
                            // 通知在线客服有新会话进入人工接待/排队
                            chatWebSocketHandler.broadcastNewSession(chatSessionService.getBySessionId(chatSessionId));
                        }
                    } catch (Exception e) {
                        log.warn("AI 转人工处理异常（可能已转过）：sessionId={}, error={}", chatSessionId, e.getMessage());
                    }
                }
            } else {
                log.error("AI 服务返回失败：sessionId={}, result={}", chatSessionId, result);
            }
        } catch (Exception e) {
            log.error("AI 自动应答异常：sessionId={}", chatSessionId, e);
        }
    }

    private Map<String, Object> buildMessagePayload(ChatMessage msg) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "CHAT");
        payload.put("eventType", "chat");
        payload.put("sessionId", msg.getSessionId());
        payload.put("id", msg.getId() == null ? null : String.valueOf(msg.getId()));
        payload.put("senderType", msg.getSenderType());
        payload.put("senderId", msg.getSenderId() == null ? null : String.valueOf(msg.getSenderId()));
        payload.put("content", msg.getContent());
        payload.put("readStatus", com.smart.common.constant.CommonConst.READ_STATUS_READ);
        payload.put("timestamp", msg.getCreateTime() == null ? System.currentTimeMillis() : msg.getCreateTime().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        return payload;
    }
}
