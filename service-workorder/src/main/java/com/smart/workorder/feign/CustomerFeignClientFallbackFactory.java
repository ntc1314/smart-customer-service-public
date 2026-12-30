package com.smart.workorder.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户服务 Feign 降级工厂
 */
@Slf4j
@Component
public class CustomerFeignClientFallbackFactory implements FallbackFactory<CustomerFeignClient> {

    @Override
    public CustomerFeignClient create(Throwable cause) {
        FallbackMetrics.record("customer", "CustomerFeignClient", cause);
        log.error("调用客户服务失败: {}", cause.getMessage());
        return new CustomerFeignClient() {
            @Override
            public Result<Map<String, Object>> getCustomerById(Long id) {
                log.warn("获取客户信息降级处理, customerId={}", id);
                Map<String, Object> fallbackData = new HashMap<>();
                fallbackData.put("id", id);
                fallbackData.put("name", "unknown");
                return Result.error("客户服务暂时不可用", fallbackData);
            }

            @Override
            public Result<List<Map<String, Object>>> getCustomersByIds(List<Long> ids) {
                log.warn("批量获取客户信息降级处理, ids={}", ids);
                return Result.success(List.of());
            }
        };
    }
}