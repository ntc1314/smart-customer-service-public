package com.smart.chat.service;

import com.smart.chat.feign.StaffFeignClient;
import com.smart.chat.mapper.ChatSessionMapper;
import com.smart.chat.vo.PerformanceDashboardVO;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * I7 绩效实时看板：聚合客服团队关键指标。
 * <p>指标来源全部在 chat 服务内（db_chat），仅「在线客服数」经 Feign 向 service-staff 取可用客服列表，
 * 失败自动降级为 0，不阻塞看板主数据。
 * <ul>
 *   <li>接待总数 = chat_session 全量 COUNT；</li>
 *   <li>今日接待 = create_time ≥ 今天 00:00 的会话数；</li>
 *   <li>平均首响 = 已关闭会话「客户首条 → 客服首条」秒差均值；</li>
 *   <li>满意度 = chat_session_feedback.satisfaction 全量均值；</li>
 *   <li>排行 = 每客服接待数 + 平均首响 + 满意度，按满意度降序。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PerformanceDashboardService {

    private final ChatSessionMapper chatSessionMapper;
    private final StaffFeignClient staffFeignClient;

    public PerformanceDashboardVO getDashboard() {
        PerformanceDashboardVO vo = new PerformanceDashboardVO();
        vo.setTimestamp(System.currentTimeMillis());

        // 接待总数
        Long total = chatSessionMapper.selectCount(null);
        vo.setTotalSessions(total == null ? 0 : total);

        // 今日接待
        Long today = chatSessionMapper.countSince(LocalDate.now().atStartOfDay());
        vo.setTodaySessions(today == null ? 0 : today);

        // 平均首次响应时长
        Double avgResp = chatSessionMapper.selectTeamAvgResponseTime();
        vo.setAvgResponseTime(avgResp == null ? 0.0 : round1(avgResp));

        // 平均满意度
        Double avgSat = chatSessionMapper.selectTeamAvgSatisfaction();
        vo.setAvgSatisfaction(avgSat == null ? 0.0 : round2(avgSat));

        // 在线客服（可用 = 在线 + 启用 + 未满）
        vo.setOnlineStaff(countOnlineStaff());

        // 客服排行
        vo.setRanking(buildRanking());

        return vo;
    }

    private int countOnlineStaff() {
        try {
            Result<List<Map<String, Object>>> r = staffFeignClient.getAvailableStaff(null);
            if (r != null && r.getData() != null) {
                return r.getData().size();
            }
        } catch (Exception e) {
            log.warn("统计在线客服失败（降级为 0）: {}", e.getMessage());
        }
        return 0;
    }

    private List<PerformanceDashboardVO.StaffRankingItem> buildRanking() {
        List<Map<String, Object>> cntList = chatSessionMapper.selectStaffSessionCount();
        List<Map<String, Object>> respList = chatSessionMapper.selectStaffAvgResponseTime();
        List<Map<String, Object>> satList = chatSessionMapper.selectStaffAvgSatisfaction();

        Map<Long, Double> respMap = toMap(respList, "staffId", "avgResp");
        Map<Long, Double> satMap = toMap(satList, "staffId", "avgSat");

        List<PerformanceDashboardVO.StaffRankingItem> list = new ArrayList<>();
        if (cntList != null) {
            for (Map<String, Object> m : cntList) {
                Long staffId = toLong(m.get("staffId"));
                if (staffId == null) {
                    continue;
                }
                PerformanceDashboardVO.StaffRankingItem item = new PerformanceDashboardVO.StaffRankingItem();
                item.setStaffId(staffId);
                item.setStaffName(m.get("staffName") == null ? null : String.valueOf(m.get("staffName")));
                Long cnt = toLong(m.get("sessionCount"));
                item.setSessionCount(cnt == null ? 0 : cnt);
                item.setAvgResponseTime(round1(respMap.get(staffId)));
                item.setSatisfaction(round2(satMap.get(staffId)));
                list.add(item);
            }
        }
        // 按满意度降序（null 排最后）
        list.sort((a, b) -> Double.compare(
                b.getSatisfaction() == null ? -1 : b.getSatisfaction(),
                a.getSatisfaction() == null ? -1 : a.getSatisfaction()));
        return list;
    }

    private Map<Long, Double> toMap(List<Map<String, Object>> list, String keyCol, String valCol) {
        Map<Long, Double> map = new HashMap<>();
        if (list == null) {
            return map;
        }
        for (Map<String, Object> m : list) {
            Long k = toLong(m.get(keyCol));
            Double v = toDouble(m.get(valCol));
            if (k != null && v != null) {
                map.put(k, v);
            }
        }
        return map;
    }

    private Long toLong(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Double toDouble(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Double round1(Double v) {
        return v == null ? null : Math.round(v * 10.0) / 10.0;
    }

    private Double round2(Double v) {
        return v == null ? null : Math.round(v * 100.0) / 100.0;
    }
}
