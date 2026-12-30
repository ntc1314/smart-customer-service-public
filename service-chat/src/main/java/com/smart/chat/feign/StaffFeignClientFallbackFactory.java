package com.smart.chat.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * StaffFeignClient 降级处理
 */
@Slf4j
@Component
public class StaffFeignClientFallbackFactory implements FallbackFactory<StaffFeignClient> {

    @Override
    public StaffFeignClient create(Throwable cause) {
        FallbackMetrics.record("staff", "StaffFeignClient", cause);
        return new StaffFeignClient() {
            @Override
            public Result<Void> incrementSessionCount(Long id) {
                log.error("调用staff服务增加会话计数失败: staffId={}, error={}", id, cause.getMessage());
                return Result.error(503, "客服服务暂时不可用");
            }

            @Override
            public Result<Void> decrementSessionCount(Long id) {
                log.error("调用staff服务减少会话计数失败: staffId={}, error={}", id, cause.getMessage());
                return Result.error(503, "客服服务暂时不可用");
            }

            @Override
            public Result<List<Map<String, Object>>> getAvailableStaff(String skillGroup) {
                log.error("调用staff服务查询可用客服失败: skillGroup={}, error={}", skillGroup, cause.getMessage());
                return Result.error(503, "客服服务暂时不可用");
            }

            @Override
            public Result<Map<String, Object>> getStaffById(Long id) {
                log.error("调用staff服务查询客服档案失败: staffId={}, error={}", id, cause.getMessage());
                return Result.error(503, "客服服务暂时不可用");
            }

            @Override
            public Result<Void> updatePerformance(Long id, Double avgResponseTime, Double satisfactionScore) {
                log.error("调用staff服务回写客服性能指标失败: staffId={}, error={}", id, cause.getMessage());
                return Result.error(503, "客服服务暂时不可用");
            }

            @Override
            public Result<Map<String, Object>> getServiceStatus() {
                log.error("调用staff服务查询服务时间失败: error={}", cause.getMessage());
                // 降级：视为服务时间内，避免服务异常时把客户错误引导到「下班留言」
                Map<String, Object> fallback = new HashMap<>();
                fallback.put("inService", true);
                fallback.put("workHoursText", "-");
                return Result.success(fallback);
            }
        };
    }
}
