package com.smart.chat.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * AI 智能客服服务 Feign 客户端
 *
 * 用于在线对话服务收到客户消息后调用 AI 进行意图识别与自动应答。
 */
@FeignClient(name = "service-ai", path = "/ai", fallbackFactory = AiFeignClientFallbackFactory.class)
public interface AiFeignClient {

    /**
     * 请求 AI 处理一条客户消息。
     *
     * @param request 包含 sessionId 与 message 两个字段
     * @return 结果数据包含：answer、confidence、intent、isTransferredToHuman
     */
    @PostMapping("/chat")
    Result<Map<String, Object>> chat(@RequestBody Map<String, String> request);
}
