package com.smart.ai.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 客服服务 Feign 客户端
 */
@FeignClient(name = "service-staff", path = "/staff", fallbackFactory = StaffFeignClientFallbackFactory.class)
public interface StaffFeignClient {

    @GetMapping("/available")
    Result<List<Map<String, Object>>> getAvailableStaff(@RequestParam(value = "skillGroup", required = false) String skillGroup);
}