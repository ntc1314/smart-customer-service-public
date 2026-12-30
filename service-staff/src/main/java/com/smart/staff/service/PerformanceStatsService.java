package com.smart.staff.service;

import com.smart.staff.feign.WorkOrderStatsFeignClient;
import com.smart.staff.mapper.PerformanceStatsMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class PerformanceStatsService {
    private final PerformanceStatsMapper mapper;
    private final WorkOrderStatsFeignClient workOrderStats;
    public Map<String,Object> stats(Long staffId, LocalDate startDate, LocalDate endDate) {
        LocalDate from = startDate == null ? LocalDate.now().minusDays(30) : startDate;
        LocalDate to = endDate == null ? LocalDate.now() : endDate;
        LocalDateTime start = from.atStartOfDay(), end = to.plusDays(1).atStartOfDay();
        Map<String,Object> a = safeAggregate(staffId, start, end);
        Double response = safeResponseTime(staffId, start, end);
        List<Map<String,Object>> sessionTrend = safeSessionTrend(staffId, start, end);
        List<Map<String,Object>> satisfactionTrend = safeSatisfactionTrend(staffId, start, end);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("staffId",staffId); out.put("startDate",from); out.put("endDate",to);
        out.put("sessionCount",num(a.get("sessionCount"))); out.put("avgResponseTime",response == null ? 0D : response);
        out.put("avgSessionDuration",num(a.get("avgSessionDuration"))); out.put("satisfactionScore",num(a.get("satisfactionScore")));
        out.put("resolvedWorkOrderCount",resolvedWorkOrders(staffId, from, to));
        out.put("sessionTrend",sessionTrend);
        out.put("satisfactionTrend",satisfactionTrend);
        return out;
    }
    private Number num(Object v){return v instanceof Number?(Number)v:0D;}
    private Map<String,Object> safeAggregate(Long staffId, LocalDateTime start, LocalDateTime end) {
        try {
            Map<String, Object> result = mapper.aggregate(staffId, start, end);
            return result == null ? Map.of() : result;
        } catch (DataAccessException ex) {
            log.warn("满意度汇总不可用，改用会话数据汇总: {}", ex.getMostSpecificCause().getMessage());
            try {
                Map<String, Object> result = mapper.aggregateSessions(staffId, start, end);
                return result == null ? Map.of() : result;
            } catch (DataAccessException fallbackEx) {
                log.warn("绩效会话汇总不可用，返回零值: {}", fallbackEx.getMostSpecificCause().getMessage());
                return Map.of();
            }
        }
    }
    private Double safeResponseTime(Long staffId, LocalDateTime start, LocalDateTime end) {
        try { return mapper.averageResponseTime(staffId, start, end); }
        catch (DataAccessException ex) { log.warn("绩效响应时长不可用，返回零值: {}", ex.getMostSpecificCause().getMessage()); return 0D; }
    }
    private List<Map<String,Object>> safeSessionTrend(Long staffId, LocalDateTime start, LocalDateTime end) {
        try { return mapper.dailySessionTrend(staffId, start, end); }
        catch (DataAccessException ex) { log.warn("绩效接待趋势不可用，返回空数据: {}", ex.getMostSpecificCause().getMessage()); return List.of(); }
    }
    private List<Map<String,Object>> safeSatisfactionTrend(Long staffId, LocalDateTime start, LocalDateTime end) {
        try { return mapper.dailySatisfactionTrend(staffId, start, end); }
        catch (DataAccessException ex) { log.warn("绩效满意度趋势不可用，返回空数据: {}", ex.getMostSpecificCause().getMessage()); return List.of(); }
    }
    private Number resolvedWorkOrders(Long staffId, LocalDate from, LocalDate to) {
        try { return resolved(workOrderStats.stats(staffId, from, to)); }
        catch (RuntimeException ex) { log.warn("工单统计不可用，返回零值: {}", ex.getMessage()); return 0; }
    }
    private Number resolved(com.smart.common.vo.Result<Map<String,Object>> r){
        if(r==null||r.getData()==null)return 0;
        for(String k:new String[]{"resolvedCount","resolved","totalResolved","count"})if(r.getData().get(k) instanceof Number)return (Number)r.getData().get(k);
        return 0;
    }
}
