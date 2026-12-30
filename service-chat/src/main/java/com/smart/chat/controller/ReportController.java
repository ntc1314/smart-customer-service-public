package com.smart.chat.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smart.chat.entity.ChatMessage;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.entity.ChatSessionFeedback;
import com.smart.chat.mapper.ChatSessionFeedbackMapper;
import com.smart.chat.service.ChatMessageService;
import com.smart.chat.service.ChatSessionService;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 多维运营报表控制器（#9）。
 *
 * <p>支持按日期范围 / 客服筛选，输出：咨询量、平均首次响应时长、解决率、平均满意度，
 * 并给出「按日期」与「按客服」两个维度的明细，供管理员导出分析。
 *
 * <p>数据全部来自 db_chat（会话 / 消息 / 满意度评价），不跨库；问题类型分布由前端另行
 * 调用 AI 服务的意图统计接口合并展示。
 */
@Slf4j
@RestController
@RequestMapping("/chat/report")
@RequiredArgsConstructor
public class ReportController {

    private final ChatSessionService chatSessionService;
    private final ChatMessageService chatMessageService;
    private final ChatSessionFeedbackMapper feedbackMapper;

    /**
     * 运营报表聚合
     *
     * @param startDate 起始日期（含）
     * @param endDate   结束日期（含）
     * @param staffId   客服筛选（可空）
     */
    @GetMapping("/operations")
    public Result<Map<String, Object>> operations(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long staffId) {
        requireSupervisor(role);

        LocalDate end = endDate != null ? endDate : LocalDate.now();
        LocalDate start = startDate != null ? startDate : end.minusDays(6);
        if (start.isAfter(end)) {
            throw new BusinessException(400, "起始日期不能晚于结束日期");
        }
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.plusDays(1).atStartOfDay();

        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<ChatSession>()
                .ge(ChatSession::getCreateTime, from)
                .lt(ChatSession::getCreateTime, to);
        if (staffId != null) {
            wrapper.eq(ChatSession::getStaffId, staffId);
        }
        List<ChatSession> sessions = chatSessionService.list(wrapper);

        // 满意度：按会话ID批量取
        Set<String> sessionIds = sessions.stream()
                .map(ChatSession::getSessionId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, Integer> satisfactionMap = new HashMap<>();
        if (!sessionIds.isEmpty()) {
            List<ChatSessionFeedback> feedbacks = feedbackMapper.selectList(
                    new LambdaQueryWrapper<ChatSessionFeedback>().in(ChatSessionFeedback::getSessionId, sessionIds));
            for (ChatSessionFeedback feedback : feedbacks) {
                satisfactionMap.put(feedback.getSessionId(), feedback.getSatisfaction());
            }
        }

        // 明细：逐会话计算首次响应时长
        List<Map<String, Object>> detail = new ArrayList<>();
        for (ChatSession session : sessions) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sessionId", session.getSessionId());
            row.put("date", session.getCreateTime() == null ? null : session.getCreateTime().toLocalDate().toString());
            row.put("staffId", session.getStaffId());
            row.put("staffName", session.getStaffName());
            row.put("type", session.getType());
            row.put("status", session.getStatus());
            row.put("closed", CommonConst.SESSION_STATUS_CLOSED.equalsIgnoreCase(session.getStatus()));
            row.put("satisfaction", satisfactionMap.get(session.getSessionId()));
            row.put("firstResponseMinutes", firstResponseMinutes(session.getSessionId()));
            detail.add(row);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("sessionCount", detail.size());
        summary.put("closedCount", detail.stream().filter(r -> Boolean.TRUE.equals(r.get("closed"))).count());
        summary.put("resolveRate", percent(detail.stream().filter(r -> Boolean.TRUE.equals(r.get("closed"))).count(), detail.size()));
        summary.put("avgFirstResponseMinutes", round(avg(detail, "firstResponseMinutes")));
        summary.put("avgSatisfaction", round(avg(detail, "satisfaction")));
        summary.put("satisfactionCount", detail.stream().filter(r -> r.get("satisfaction") != null).count());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("startDate", start.toString());
        data.put("endDate", end.toString());
        data.put("summary", summary);
        data.put("byDate", groupBy(detail, "date"));
        data.put("byStaff", groupBy(detail, "staffName"));
        data.put("detail", detail);
        return Result.success(data);
    }

    // ==================== 聚合工具 ====================

    /** 按某个字段分组统计（咨询量 / 解决率 / 平均响应 / 平均满意度） */
    private List<Map<String, Object>> groupBy(List<Map<String, Object>> detail, String key) {
        Map<String, List<Map<String, Object>>> grouped = new TreeMap<>();
        for (Map<String, Object> row : detail) {
            Object value = row.get(key);
            String groupKey = value == null ? "未分配" : String.valueOf(value);
            grouped.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(row);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : grouped.entrySet()) {
            List<Map<String, Object>> rows = entry.getValue();
            long closed = rows.stream().filter(r -> Boolean.TRUE.equals(r.get("closed"))).count();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", entry.getKey());
            // 客服维度带上 staffId，便于前端点击下钻筛选
            if ("staffName".equals(key)) {
                Object id = rows.stream().map(r -> r.get("staffId")).filter(Objects::nonNull).findFirst().orElse(null);
                item.put("staffId", id);
            }
            item.put("sessionCount", rows.size());
            item.put("closedCount", closed);
            item.put("resolveRate", percent(closed, rows.size()));
            item.put("avgFirstResponseMinutes", round(avg(rows, "firstResponseMinutes")));
            item.put("avgSatisfaction", round(avg(rows, "satisfaction")));
            result.add(item);
        }
        return result;
    }

    /**
     * 首次响应时长（分钟）：会话内「客户首条消息 → 客服首条消息」的间隔。
     * 无客服回复时返回 null（不计入平均）。
     */
    private Long firstResponseMinutes(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return null;
        }
        try {
            List<ChatMessage> messages = chatMessageService.getRecentMessages(sessionId, 50);
            if (messages == null || messages.isEmpty()) {
                return null;
            }
            messages.sort(Comparator.comparing(ChatMessage::getCreateTime,
                    Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(ChatMessage::getId, Comparator.nullsLast(Comparator.naturalOrder())));
            LocalDateTime firstCustomer = null;
            for (ChatMessage message : messages) {
                if (CommonConst.SENDER_TYPE_CUSTOMER.equalsIgnoreCase(message.getSenderType())) {
                    firstCustomer = message.getCreateTime();
                    break;
                }
            }
            if (firstCustomer == null) {
                return null;
            }
            for (ChatMessage message : messages) {
                if (CommonConst.SENDER_TYPE_STAFF.equalsIgnoreCase(message.getSenderType())
                        && message.getCreateTime() != null
                        && !message.getCreateTime().isBefore(firstCustomer)) {
                    return Duration.between(firstCustomer, message.getCreateTime()).toMinutes();
                }
            }
            return null;
        } catch (Exception e) {
            log.warn("计算首次响应时长失败: sessionId={}, error={}", sessionId, e.getMessage());
            return null;
        }
    }

    private Double avg(List<Map<String, Object>> rows, String key) {
        double sum = 0;
        int count = 0;
        for (Map<String, Object> row : rows) {
            Object value = row.get(key);
            if (value instanceof Number number) {
                sum += number.doubleValue();
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    private double percent(long part, long total) {
        if (total <= 0) {
            return 0.0;
        }
        return Math.round(part * 10000.0 / total) / 100.0;
    }

    private Double round(Double value) {
        return value == null ? null : Math.round(value * 10.0) / 10.0;
    }

    private void requireSupervisor(String role) {
        if (!"admin".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "仅管理员可查看运营报表");
        }
    }
}
