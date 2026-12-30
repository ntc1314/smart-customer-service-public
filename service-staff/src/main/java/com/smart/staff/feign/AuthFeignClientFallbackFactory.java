package com.smart.staff.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 认证服务 Feign 降级工厂
 */
@Slf4j
@Component
public class AuthFeignClientFallbackFactory implements FallbackFactory<AuthFeignClient> {

    @Override
    public AuthFeignClient create(Throwable cause) {
        FallbackMetrics.record("auth", "AuthFeignClient", cause);
        log.error("调用认证服务失败: {}", cause.getMessage());
        return new AuthFeignClient() {
            @Override
            public Result<Map<String, Object>> getUserById(Long id) {
                log.warn("获取用户信息降级处理, userId={}", id);
                Map<String, Object> fallbackData = new HashMap<>();
                fallbackData.put("id", id);
                fallbackData.put("username", "unknown");
                return Result.error("认证服务暂时不可用", fallbackData);
            }

            @Override
            public Result<Void> updateUserStatus(Long id, Integer status) {
                log.warn("更新用户状态降级处理, userId={}, status={}", id, status);
                return Result.error("认证服务暂时不可用", null);
            }
        };
    }
}
