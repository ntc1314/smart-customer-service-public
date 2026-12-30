package com.smart.chat.service;

import com.smart.chat.feign.StaffFeignClient;
import com.smart.chat.mapper.ChatSessionMapper;
import com.smart.chat.vo.PerformanceDashboardVO;
import com.smart.common.vo.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * I7 绩效实时看板单元测试（零 Spring 上下文，纯 Mockito）。
 *
 * <p>覆盖：团队指标聚合与四舍五入、null 兜底归零、Feign 异常降级为 0、
 * 客服排行按满意度降序（null 排最后）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerformanceDashboardServiceTest {

    @Mock
    ChatSessionMapper chatSessionMapper;

    @Mock
    StaffFeignClient staffFeignClient;

    @InjectMocks
    PerformanceDashboardService service;

    private Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    @DisplayName("聚合：总数/今日/平均首响/满意度（四舍五入）+ 在线客服 + 排行")
    void getDashboard_aggregatesAndRounds() {
        when(chatSessionMapper.selectCount(any())).thenReturn(100L);
        when(chatSessionMapper.countSince(any(LocalDateTime.class))).thenReturn(5L);
        when(chatSessionMapper.selectTeamAvgResponseTime()).thenReturn(12.345);
        when(chatSessionMapper.selectTeamAvgSatisfaction()).thenReturn(4.567);
        when(staffFeignClient.getAvailableStaff(any()))
                .thenReturn(Result.success(List.of(row("id", 1L), row("id", 2L))));

        when(chatSessionMapper.selectStaffSessionCount()).thenReturn(new ArrayList<>(List.of(
                row("staffId", 1L, "staffName", "小A", "sessionCount", 10L))));
        when(chatSessionMapper.selectStaffAvgResponseTime()).thenReturn(new ArrayList<>(List.of(
                row("staffId", 1L, "avgResp", 3.14159))));
        when(chatSessionMapper.selectStaffAvgSatisfaction()).thenReturn(new ArrayList<>(List.of(
                row("staffId", 1L, "avgSat", 4.98765))));

        PerformanceDashboardVO vo = service.getDashboard();
        assertEquals(100L, vo.getTotalSessions());
        assertEquals(5L, vo.getTodaySessions());
        assertEquals(12.3, vo.getAvgResponseTime(), 1e-9, "平均首响保留 1 位");
        assertEquals(4.57, vo.getAvgSatisfaction(), 1e-9, "满意度保留 2 位");
        assertEquals(2, vo.getOnlineStaff());
        assertEquals(1, vo.getRanking().size());
        assertEquals(1L, vo.getRanking().get(0).getStaffId());
        assertEquals(3.1, vo.getRanking().get(0).getAvgResponseTime(), 1e-9);
        assertEquals(4.99, vo.getRanking().get(0).getSatisfaction(), 1e-9);
    }

    @Test
    @DisplayName("空值兜底：查询返回 null 指标归零、Feign 异常降级、不抛异常")
    void getDashboard_nullSafe() {
        when(chatSessionMapper.selectCount(any())).thenReturn(null);
        when(chatSessionMapper.countSince(any(LocalDateTime.class))).thenReturn(null);
        when(chatSessionMapper.selectTeamAvgResponseTime()).thenReturn(null);
        when(chatSessionMapper.selectTeamAvgSatisfaction()).thenReturn(null);
        when(staffFeignClient.getAvailableStaff(any())).thenThrow(new RuntimeException("staff down"));
        when(chatSessionMapper.selectStaffSessionCount()).thenReturn(null);
        when(chatSessionMapper.selectStaffAvgResponseTime()).thenReturn(null);
        when(chatSessionMapper.selectStaffAvgSatisfaction()).thenReturn(null);

        PerformanceDashboardVO vo = service.getDashboard();
        assertEquals(0L, vo.getTotalSessions());
        assertEquals(0L, vo.getTodaySessions());
        assertEquals(0.0, vo.getAvgResponseTime(), 1e-9);
        assertEquals(0.0, vo.getAvgSatisfaction(), 1e-9);
        assertEquals(0, vo.getOnlineStaff(), "Feign 异常应降级为 0");
        assertTrue(vo.getRanking().isEmpty());
    }

    @Test
    @DisplayName("排行按满意度降序，null 满意度排最后")
    void ranking_sortedBySatisfactionDescNullLast() {
        when(chatSessionMapper.selectCount(any())).thenReturn(0L);
        when(chatSessionMapper.countSince(any(LocalDateTime.class))).thenReturn(0L);
        when(chatSessionMapper.selectTeamAvgResponseTime()).thenReturn(null);
        when(chatSessionMapper.selectTeamAvgSatisfaction()).thenReturn(null);
        when(staffFeignClient.getAvailableStaff(any())).thenReturn(Result.success(List.of()));

        ArrayList<Map<String, Object>> cnt = new ArrayList<>();
        cnt.add(row("staffId", 1L, "staffName", "低", "sessionCount", 3L));
        cnt.add(row("staffId", 2L, "staffName", "高", "sessionCount", 4L));
        cnt.add(row("staffId", 3L, "staffName", "无", "sessionCount", 5L));
        when(chatSessionMapper.selectStaffSessionCount()).thenReturn(cnt);
        when(chatSessionMapper.selectStaffAvgResponseTime()).thenReturn(new ArrayList<>());

        ArrayList<Map<String, Object>> sat = new ArrayList<>();
        sat.add(row("staffId", 1L, "avgSat", 2.0));
        sat.add(row("staffId", 2L, "avgSat", 4.5));
        when(chatSessionMapper.selectStaffAvgSatisfaction()).thenReturn(sat);

        List<PerformanceDashboardVO.StaffRankingItem> ranking = service.getDashboard().getRanking();
        assertEquals(3, ranking.size());
        assertEquals(2L, ranking.get(0).getStaffId(), "满意度最高应排第一");
        assertEquals(1L, ranking.get(1).getStaffId());
        assertEquals(3L, ranking.get(2).getStaffId(), "无满意度(null)应排最后");
    }
}
