package com.smart.chat.controller;

import com.smart.chat.service.PerformanceDashboardService;
import com.smart.chat.vo.PerformanceDashboardVO;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * I7 绩效实时看板 HTTP 接口：供前端进入看板页时按需拉取首屏数据，
 * 后续实时更新由 WebSocket（PERFORMANCE_DASHBOARD 事件）每 30s 推送。
 */
@RestController
@RequestMapping("/chat/performance")
@RequiredArgsConstructor
public class PerformanceDashboardController {

    private final PerformanceDashboardService dashboardService;

    @GetMapping("/dashboard")
    public Result<PerformanceDashboardVO> dashboard() {
        return Result.success(dashboardService.getDashboard());
    }
}
