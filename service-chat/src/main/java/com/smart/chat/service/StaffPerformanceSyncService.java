package com.smart.chat.service;

import com.smart.chat.feign.StaffFeignClient;
import com.smart.chat.mapper.ChatSessionMapper;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * I2 动态负载均衡：每小时统计客服真实表现指标并回写 staff 表。
 * <p>指标来源（均在本服务 db_chat 内计算，避免跨库耦合）：
 * <ul>
 *   <li>平均首次响应时长 = 已关闭会话中「客户首条消息 → 客服首条消息」秒数差的平均值；</li>
 *   <li>平均满意度 = chat_session_feedback.satisfaction 按 staff_id 聚合平均值（0~5）；</li>
 * </ul>
 * 统计出后逐个调用 staffFeignClient.updatePerformance 回写，供分配时按
 * weight = (1 / avgResponseTime) × satisfactionScore 加权轮询。
 * 某客服无数据时使用默认值（响应 30s / 满意度 3.0），不覆盖既有值。
 */
@Slf4j
@Service
public class StaffPerformanceSyncService {

    private final ChatSessionMapper chatSessionMapper;
    private final StaffFeignClient staffFeignClient;

    public StaffPerformanceSyncService(ChatSessionMapper chatSessionMapper, StaffFeignClient staffFeignClient) {
        this.chatSessionMapper = chatSessionMapper;
        this.staffFeignClient = staffFeignClient;
    }

    /** 每小时整点执行一次 */
    // @Scheduled(cron = "0 0 * * * ?")
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 3600_000)
    public void syncStaffPerformance() {
        log.info("开始统计客服性能指标(I2 动态负载均衡)...");
        try {
            List<Map<String, Object>> respList = chatSessionMapper.selectStaffAvgResponseTime();
            List<Map<String, Object>> satList = chatSessionMapper.selectStaffAvgSatisfaction();

            // staffId -> 平均满意度
            java.util.Map<Long, Double> satMap = new java.util.HashMap<>();
            if (satList != null) {
                for (Map<String, Object> m : satList) {
                    Long staffId = toLong(m.get("staffId"));
                    Double sat = toDouble(m.get("avgSat"));
                    if (staffId != null && sat != null) {
                        satMap.put(staffId, sat);
                    }
                }
            }

            if (respList == null || respList.isEmpty()) {
                log.info("无已关闭会话，客服性能指标本次不更新");
                return;
            }

            int updated = 0;
            for (Map<String, Object> m : respList) {
                Long staffId = toLong(m.get("staffId"));
                Double avgResp = toDouble(m.get("avgResp"));
                if (staffId == null) {
                    continue;
                }
                // 满意度不足时用默认 3.0（保持既有值优于无值）
                Double sat = satMap.getOrDefault(staffId, 3.0);
                Double resp = (avgResp != null && avgResp > 0) ? avgResp : 30.0;
                try {
                    Result<Void> r = staffFeignClient.updatePerformance(staffId, round1(resp), round2(sat));
                    if (r != null && (r.getCode() == 200 || r.getCode() == 0)) {
                        updated++;
                    } else {
                        log.warn("回写客服指标失败: staffId={}, code={}", staffId, r != null ? r.getCode() : "null");
                    }
                } catch (Exception e) {
                    log.warn("回写客服指标异常: staffId={}, error={}", staffId, e.getMessage());
                }
            }
            log.info("客服性能指标统计完成，回写 {} 个客服", updated);
        } catch (Exception e) {
            log.error("统计客服性能指标失败: {}", e.getMessage(), e);
        }
    }

    private Long toLong(Object o) {
        if (o == null) return null;
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Double toDouble(Object o) {
        if (o == null) return null;
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
