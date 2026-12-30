package com.smart.auth.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 客户档案创建 Feign 降级工厂
 *
 * 客户服务不可用时返回错误 Result；注册补偿删除 sys_user 的逻辑仍在
 * AuthController.register 中完成，降级工厂只负责把 Feign 异常转换为统一错误响应。
 */
@Slf4j
@Component
public class CustomerProfileFeignClientFallbackFactory implements FallbackFactory<CustomerProfileFeignClient> {

    @Override
    public CustomerProfileFeignClient create(Throwable cause) {
        FallbackMetrics.record("customer-profile", "CustomerProfileFeignClient", cause);
        log.error("调用客户服务创建档案失败: {}", cause.getMessage());
        return new CustomerProfileFeignClient() {
            @Override
            public Result<Void> createProfile(Map<String, Object> profile) {
                log.warn("创建客户档案降级处理，注册将失败并由调用方回滚账号: profile={}", profile);
                return Result.error(503, "客户服务暂时不可用，注册失败");
            }
        };
    }
}
