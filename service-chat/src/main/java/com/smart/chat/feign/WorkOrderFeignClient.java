package com.smart.chat.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * 工单服务 Feign 客户端
 */
@FeignClient(name = "service-workorder", path = "/workorder", fallbackFactory = WorkOrderFeignClientFallbackFactory.class)
public interface WorkOrderFeignClient {

    /**
     * 创建工单（使用 Map 传参，兼容跨服务调用）
     */
    @PostMapping
    Result<Map<String, Object>> createWorkOrder(@RequestBody Map<String, Object> workOrder);
}
