package com.smart.chat.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * AI 服务 Feign 降级工厂
 *
 * AI 服务不可用时返回兜底话术并标记需要转人工，保证客户对话不中断。
 */
@Slf4j
@Component
public class AiFeignClientFallbackFactory implements FallbackFactory<AiFeignClient> {

    /** AI 不可用时的兜底话术 */
    private static final String FALLBACK_ANSWER = "抱歉，智能助手暂时无法响应，正在为您转接人工客服。";

    @Override
    public AiFeignClient create(Throwable cause) {
        FallbackMetrics.record("ai", "AiFeignClient", cause);
        log.error("调用AI服务失败: {}", cause.getMessage());
        return request -> {
            log.warn("AI 应答降级处理: sessionId={}", request.get("sessionId"));
            Map<String, Object> fallback = new HashMap<>();
            fallback.put("intent", "unknown");
            fallback.put("confidence", BigDecimal.ZERO);
            fallback.put("answer", FALLBACK_ANSWER);
            fallback.put("source", "NONE");
            fallback.put("isTransferredToHuman", true);
            return Result.success(fallback);
        };
    }
}
