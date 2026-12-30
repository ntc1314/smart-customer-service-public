package com.smart.chat.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * 跨库查询客户档案（I1 智能排队加权 FIFO 需要客户 VIP 等级）；
 * 另提供「创建回访任务」用于差评回访闭环（#6）。
 */
@FeignClient(name = "service-customer", path = "/customer", fallbackFactory = CustomerFeignClientFallbackFactory.class)
public interface CustomerFeignClient {

    /** 按客户 ID 批量查询档案（含 vipLevel）。 */
    @GetMapping("/batch")
    Result<List<Map<String, Object>>> getCustomersByIds(@RequestParam("ids") List<Long> ids);

    /** 创建回访任务（差评自动生成待回访）。 */
    @PostMapping("/internal/follow-ups")
    Result<Map<String, Object>> createFollowUp(@RequestBody Map<String, Object> followUp);
}
