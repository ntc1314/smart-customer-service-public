package com.smart.ai.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * 对话服务 Feign 客户端
 *
 * AI 在建议转人工前，通过本客户端查询会话状态，避免对已关闭或已分配的会话
 * 重复给出转人工建议。Day 14 新增 {@code pushStaffAlert}：把 I8 情绪风险告警广播给在线客服。
 */
@FeignClient(name = "service-chat", path = "/chat", fallbackFactory = ChatFeignClientFallbackFactory.class)
public interface ChatFeignClient {

    @GetMapping("/session/{sessionId}")
    Result<Map<String, Object>> getSession(@PathVariable("sessionId") String sessionId);

    /**
     * I8 情绪告警广播：把告警 JSON 推给 service-chat，由其实时转发给所有在线客服 WS。
     * 注意：这仅做「风险预警」，与 I5 转人工无关；告警体由 EmotionAnalysisService 构造。
     */
    @PostMapping("/staff/alert")
    Result<Void> pushStaffAlert(@RequestBody String payload);
}
