package com.smart.chat.feign;

import com.smart.common.feign.FallbackMetrics;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * CustomerFeignClient 降级处理（I1 智能排队加权 FIFO 使用）
 */
@Slf4j
@Component
public class CustomerFeignClientFallbackFactory implements FallbackFactory<CustomerFeignClient> {

    @Override
    public CustomerFeignClient create(Throwable cause) {
        FallbackMetrics.record("customer", "CustomerFeignClient", cause);
        return new CustomerFeignClient() {
            @Override
            public Result<List<Map<String, Object>>> getCustomersByIds(List<Long> ids) {
                log.error("调用customer服务批量查询客户档案失败: ids={}, error={}", ids, cause.getMessage());
                // 降级返回空列表：排队打分退化为纯 FIFO（vipLevel 视为 0），不影响分配
                return Result.success(List.of());
            }

            @Override
            public Result<Map<String, Object>> createFollowUp(Map<String, Object> followUp) {
                // 降级返回失败：差评回访任务创建失败不应影响评价本身落库，仅记录告警
                log.error("调用customer服务创建差评回访任务失败: payload={}, error={}", followUp, cause.getMessage());
                return Result.error("回访任务创建失败（客户服务不可用）", null);
            }
        };
    }
}
