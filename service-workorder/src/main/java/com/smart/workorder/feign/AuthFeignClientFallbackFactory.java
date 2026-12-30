package com.smart.workorder.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 认证服务 Feign 降级工厂：取不到管理员列表时返回空列表，
 * 保证 SLA 升级只影响通知环节，不阻断工单主流程。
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
            public Result<Map<String, Object>> listUsers(long current, long size, String role) {
                log.warn("按角色查询用户降级处理, role={}", role);
                Map<String, Object> empty = new HashMap<>();
                empty.put("records", java.util.List.of());
                empty.put("total", 0);
                return Result.success(empty);
            }
        };
    }
}
