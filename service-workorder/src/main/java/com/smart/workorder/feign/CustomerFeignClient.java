package com.smart.workorder.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 客户服务 Feign 客户端
 */
@FeignClient(name = "service-customer", path = "/customer", fallbackFactory = CustomerFeignClientFallbackFactory.class)
public interface CustomerFeignClient {

    @GetMapping("/{id}")
    Result<Map<String, Object>> getCustomerById(@PathVariable("id") Long id);

    @GetMapping("/batch")
    Result<List<Map<String, Object>>> getCustomersByIds(@RequestParam("ids") List<Long> ids);
}