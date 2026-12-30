package com.smart.workorder.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * 认证服务 Feign 客户端（SLA 超时升级通知管理员时需要按角色取用户列表）。
 * <p>Feign 直连服务、不经网关，因此不受网关 /auth/users 仅管理员可访问的限制。
 */
@FeignClient(name = "service-auth", path = "/auth", fallbackFactory = AuthFeignClientFallbackFactory.class)
public interface AuthFeignClient {

    /**
     * 按角色分页查询用户
     */
    @GetMapping("/users")
    Result<Map<String, Object>> listUsers(@RequestParam("current") long current,
                                          @RequestParam("size") long size,
                                          @RequestParam(value = "role", required = false) String role);
}
