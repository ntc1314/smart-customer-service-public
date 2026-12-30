package com.smart.staff.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 认证服务 Feign 客户端
 */
@FeignClient(name = "service-auth", path = "/auth", fallbackFactory = AuthFeignClientFallbackFactory.class)
public interface AuthFeignClient {

    @GetMapping("/users/{id}")
    Result<Map<String, Object>> getUserById(@PathVariable("id") Long id);

    @PutMapping("/users/{id}/status")
    Result<Void> updateUserStatus(@PathVariable("id") Long id, @RequestParam("status") Integer status);
}
