package com.smart.chat.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * AuthFeignClient 降级处理
 */
@Slf4j
@Component
public class AuthFeignClientFallbackFactory implements FallbackFactory<AuthFeignClient> {

    @Override
    public AuthFeignClient create(Throwable cause) {
        FallbackMetrics.record("auth", "AuthFeignClient", cause);
        return new AuthFeignClient() {
            @Override
            public Result<String> getConfigValue(String configKey) {
                log.warn("调用auth服务读取配置失败，将由本地默认值兜底: configKey={}, error={}",
                        configKey, cause.getMessage());
                return Result.error(503, "配置服务暂时不可用");
            }
        };
    }
}
