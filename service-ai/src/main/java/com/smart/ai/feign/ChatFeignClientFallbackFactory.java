package com.smart.ai.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 对话服务 Feign 降级工厂
 */
@Slf4j
@Component
public class ChatFeignClientFallbackFactory implements FallbackFactory<ChatFeignClient> {

    @Override
    public ChatFeignClient create(Throwable cause) {
        FallbackMetrics.record("chat", "ChatFeignClient", cause);
        log.error("调用对话服务失败: {}", cause.getMessage());
        return new ChatFeignClient() {
            @Override
            public Result<Map<String, Object>> getSession(String sessionId) {
                log.warn("获取会话信息降级处理, sessionId={}", sessionId);
                Map<String, Object> fallbackData = new HashMap<>();
                fallbackData.put("sessionId", sessionId);
                return Result.error("对话服务暂时不可用", fallbackData);
            }

            @Override
            public Result<Void> pushStaffAlert(String payload) {
                log.warn("I8 情绪告警广播降级：对话服务不可用，告警丢弃。payload={}", payload);
                return Result.error("对话服务暂时不可用");
            }
        };
    }
}
