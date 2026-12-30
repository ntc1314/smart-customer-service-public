package com.smart.chat.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 工单服务 Feign 降级工厂
 */
@Slf4j
@Component
public class WorkOrderFeignClientFallbackFactory implements FallbackFactory<WorkOrderFeignClient> {

    @Override
    public WorkOrderFeignClient create(Throwable cause) {
        FallbackMetrics.record("workorder", "WorkOrderFeignClient", cause);
        return new WorkOrderFeignClient() {
            @Override
            public Result<Map<String, Object>> createWorkOrder(Map<String, Object> workOrder) {
                log.error("调用工单服务失败，触发降级: {}", cause.getMessage());
                return Result.error("工单服务暂时不可用，请稍后再试");
            }
        };
    }
}
