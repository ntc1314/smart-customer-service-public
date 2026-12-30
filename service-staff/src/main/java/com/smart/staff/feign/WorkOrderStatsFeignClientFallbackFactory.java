package com.smart.staff.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import java.util.Collections;

@Slf4j
@Component
public class WorkOrderStatsFeignClientFallbackFactory implements FallbackFactory<WorkOrderStatsFeignClient> {
    @Override public WorkOrderStatsFeignClient create(Throwable cause) {
        FallbackMetrics.record("workorder-stats", "WorkOrderStatsFeignClient", cause);
        log.warn("workorder stats unavailable: {}", cause == null ? "unknown" : cause.getMessage());
        return (staffId, startDate, endDate) -> Result.success(Collections.singletonMap("resolvedCount", 0));
    }
}
