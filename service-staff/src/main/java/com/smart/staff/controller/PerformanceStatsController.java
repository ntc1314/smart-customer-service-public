package com.smart.staff.controller;

import com.smart.common.vo.Result;
import com.smart.staff.service.PerformanceStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/staff/performance")
@RequiredArgsConstructor
public class PerformanceStatsController {
    private final PerformanceStatsService service;
    @GetMapping("/stats")
    public Result<Map<String,Object>> stats(@RequestParam(required = false) Long staffId,
        @RequestParam(required=false) @DateTimeFormat(pattern="yyyy-MM-dd") LocalDate startDate,
        @RequestParam(required=false) @DateTimeFormat(pattern="yyyy-MM-dd") LocalDate endDate){
        return Result.success(service.stats(staffId,startDate,endDate));
    }
}
