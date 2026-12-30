package com.smart.chat.websocket;

import com.alibaba.fastjson2.JSON;
import com.smart.chat.service.PerformanceDashboardService;
import com.smart.chat.vo.PerformanceDashboardVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * I7 绩效实时看板：每 15s 计算一次指标并经 WebSocket 推送给订阅了看板的客户端。
 * <p>推送对象为通过 WebSocket 发送 {"type":"subscribe_perf"} 的连接的客户端（见 ChatWebSocketHandler），
 * 未订阅时静默不推，不占用连接。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PerformanceDashboardPushScheduler {

    private final PerformanceDashboardService dashboardService;
    private final ChatWebSocketHandler webSocketHandler;

    @Scheduled(fixedDelay = 15_000)
    public void pushDashboard() {
        try {
            PerformanceDashboardVO vo = dashboardService.getDashboard();

            Map<String, Object> msg = new HashMap<>();
            msg.put("type", "PERFORMANCE_DASHBOARD");
            msg.put("eventType", "performance_dashboard");
            msg.put("data", vo);
            msg.put("timestamp", System.currentTimeMillis());

            webSocketHandler.broadcastPerformance(JSON.toJSONString(msg));
            log.info("绩效看板已推送(WebSocket)：接待总数={}, 今日接待={}, 平均首响={}s, 满意度={}, 在线客服={}",
                    vo.getTotalSessions(), vo.getTodaySessions(),
                    vo.getAvgResponseTime(), vo.getAvgSatisfaction(), vo.getOnlineStaff());
        } catch (Exception e) {
            log.warn("绩效看板推送失败: {}", e.getMessage());
        }
    }
}
