package com.smart.staff.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import java.time.LocalDate;
import java.util.Map;

@FeignClient(name = "service-workorder", path = "/workorder", fallbackFactory = WorkOrderStatsFeignClientFallbackFactory.class)
public interface WorkOrderStatsFeignClient {
    @GetMapping("/stats")
    Result<Map<String, Object>> stats(@RequestParam(value = "staffId", required = false) Long staffId,
                                      @RequestParam(value = "startDate", required = false) LocalDate startDate,
                                      @RequestParam(value = "endDate", required = false) LocalDate endDate);
}
