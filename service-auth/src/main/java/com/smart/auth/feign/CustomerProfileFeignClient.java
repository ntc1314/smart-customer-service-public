package com.smart.auth.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/** 注册时同步创建客户档案。认证失败时由调用方执行补偿删除。 */
@FeignClient(name = "service-customer", path = "/customer", fallbackFactory = CustomerProfileFeignClientFallbackFactory.class)
public interface CustomerProfileFeignClient {

    @PostMapping
    Result<Void> createProfile(@RequestBody Map<String, Object> profile);
}
