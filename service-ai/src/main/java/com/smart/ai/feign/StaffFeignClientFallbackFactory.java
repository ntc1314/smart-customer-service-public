package com.smart.ai.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 客服服务 Feign 降级工厂
 */
@Slf4j
@Component
public class StaffFeignClientFallbackFactory implements FallbackFactory<StaffFeignClient> {

    @Override
    public StaffFeignClient create(Throwable cause) {
        FallbackMetrics.record("staff", "StaffFeignClient", cause);
        log.error("调用客服服务失败: {}", cause.getMessage());
        return new StaffFeignClient() {
            @Override
            public Result<List<Map<String, Object>>> getAvailableStaff(String skillGroup) {
                log.warn("获取可用客服降级处理");
                return Result.success(Collections.emptyList());
            }
        };
    }
}