package com.smart.chat.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 认证服务 Feign 客户端：读取系统级业务配置。
 *
 * 仅用于读取「AI 移交人工是否需要客服确认」这类全局开关，
 * 读取失败时由 TransferConfigService 降级到本地默认值，不阻断转人工主流程。
 */
@FeignClient(name = "service-auth", path = "/auth", fallbackFactory = AuthFeignClientFallbackFactory.class)
public interface AuthFeignClient {

    /**
     * 按配置键读取配置值。
     *
     * @param configKey 配置键
     * @return 配置值；配置不存在时返回空数据
     */
    @GetMapping("/config/{configKey}")
    Result<String> getConfigValue(@PathVariable("configKey") String configKey);
}
