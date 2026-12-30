package com.smart.chat.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.chat.entity.ChatMessage;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.entity.ChatSessionFeedback;
import com.smart.chat.entity.SessionQuality;
import com.smart.chat.mapper.ChatSessionFeedbackMapper;
import com.smart.chat.mapper.SessionQualityMapper;
import com.smart.chat.service.ChatMessageService;
import com.smart.chat.service.ChatSessionService;
import com.smart.chat.service.SessionQualityService;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 会话质检服务实现（规则引擎 + 人工复核）。
 *
 * <h3>评分规则（满分 100，逐项扣分，最低 0）</h3>
 * <ol>
 *   <li>首次响应超时（客户首条 → 客服首条 &gt; 5 分钟）：-20</li>
 *   <li>出现服务禁语（不知道/不清楚/不关我事…）：每处 -10，最多 -30</li>
 *   <li>缺少结束语（最后一条客服消息不含致谢/告别语）：-10</li>
 *   <li>客服发言过少（&lt; 2 条）：-15</li>
 *   <li>客户差评（满意度 ≤ 2 星）：-20</li>
 * </ol>
 * 每条问题项都带 {@code messageId}（可定位到具体消息，供管理员点开核对），
 * 无法定位到单条消息的（如满意度）为 null。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionQualityServiceImpl extends ServiceImpl<SessionQualityMapper, SessionQuality>
        implements SessionQualityService {

    /** 首次响应标准（分钟） */
    private static final long FIRST_RESPONSE_LIMIT_MINUTES = 5;
    /** 服务禁语 */
    private static final List<String> BANNED_WORDS = List.of(
            "不知道", "不清楚", "不关我事", "自己看", "没办法", "跟我没关系", "你问我我问谁");
    /** 结束语关键词（命中任一即认为有礼貌收尾） */
    private static final List<String> CLOSING_WORDS = List.of(
            "感谢", "谢谢", "祝您", "再见", "还有其他", "随时联系", "很高兴为您服务");

    private final ChatSessionService chatSessionService;
    private final ChatMessageService chatMessageService;
    private final ChatSessionFeedbackMapper chatSessionFeedbackMapper;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SessionQuality analyze(String sessionId) {
        ChatSession session = chatSessionService.getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException(404, "会话不存在");
        }
        List<ChatMessage> messages = chatMessageService.getHistoryMessages(sessionId);
        Integer satisfaction = loadSatisfaction(sessionId);

        List<Map<String, Object>> issues = new ArrayList<>();
        int score = 100;

        // 规则 1：首次响应时长
        ChatMessage firstCustomer = firstBySender(messages, CommonConst.SENDER_TYPE_CUSTOMER);
        ChatMessage firstStaff = firstBySender(messages, CommonConst.SENDER_TYPE_STAFF);
        if (firstCustomer != null && firstStaff != null
                && firstCustomer.getCreateTime() != null && firstStaff.getCreateTime() != null) {
            long minutes = Duration.between(firstCustomer.getCreateTime(), firstStaff.getCreateTime()).toMinutes();
            if (minutes > FIRST_RESPONSE_LIMIT_MINUTES) {
                score -= 20;
                issues.add(issue("首次响应超时",
                        "客户首条消息后 " + minutes + " 分钟才收到客服回复（标准 ≤ " + FIRST_RESPONSE_LIMIT_MINUTES + " 分钟）",
                        20, firstStaff.getId()));
            }
        }

        // 规则 2：服务禁语
        int bannedDeduct = 0;
        for (ChatMessage message : messages) {
            if (!CommonConst.SENDER_TYPE_STAFF.equalsIgnoreCase(message.getSenderType())) {
                continue;
            }
            String content = message.getContent() == null ? "" : message.getContent();
            for (String word : BANNED_WORDS) {
                if (content.contains(word)) {
                    int deduct = Math.min(10, 30 - bannedDeduct);
                    if (deduct > 0) {
                        bannedDeduct += deduct;
                        score -= deduct;
                        issues.add(issue("服务禁语",
                                "客服回复出现不当表述「" + word + "」", deduct, message.getId()));
                    }
                    break;
                }
            }
        }

        // 规则 3：结束语
        ChatMessage lastStaff = lastBySender(messages, CommonConst.SENDER_TYPE_STAFF);
        if (lastStaff != null) {
            String content = lastStaff.getContent() == null ? "" : lastStaff.getContent();
            boolean hasClosing = CLOSING_WORDS.stream().anyMatch(content::contains);
            if (!hasClosing) {
                score -= 10;
                issues.add(issue("缺少结束语", "会话结束前未使用礼貌结束语", 10, lastStaff.getId()));
            }
        }

        // 规则 4：客服发言过少
        long staffCount = messages.stream()
                .filter(m -> CommonConst.SENDER_TYPE_STAFF.equalsIgnoreCase(m.getSenderType()))
                .count();
        if (staffCount > 0 && staffCount < 2) {
            score -= 15;
            issues.add(issue("服务参与不足", "客服全程仅回复 " + staffCount + " 条消息，可能未有效解决问题", 15, null));
        }

        // 规则 5：客户差评
        if (satisfaction != null && satisfaction <= 2) {
            score -= 20;
            issues.add(issue("客户差评", "客户满意度为 " + satisfaction + " 星", 20, null));
        }

        score = Math.max(0, score);

        SessionQuality quality = getOne(new LambdaQueryWrapper<SessionQuality>()
                .eq(SessionQuality::getSessionId, sessionId), false);
        if (quality == null) {
            quality = new SessionQuality();
            quality.setSessionId(sessionId);
        }
        quality.setStaffId(session.getStaffId());
        quality.setStaffName(session.getStaffName());
        quality.setCustomerId(session.getCustomerId());
        quality.setCustomerName(session.getCustomerName());
        quality.setTotalScore(score);
        quality.setGrade(gradeOf(score));
        quality.setIssueCount(issues.size());
        quality.setIssues(toJson(issues));
        quality.setSatisfaction(satisfaction);
        // 已复核过的记录重新质检后回到待复核，避免旧结论失效
        quality.setReviewStatus("pending");
        quality.setReviewer(null);
        quality.setReviewRemark(null);
        saveOrUpdate(quality);
        log.info("会话质检完成: sessionId={}, score={}, issues={}", sessionId, score, issues.size());
        return quality;
    }

    @Override
    public int analyzeRecent(int limit) {
        List<ChatSession> sessions = chatSessionService.lambdaQuery()
                .eq(ChatSession::getStatus, CommonConst.SESSION_STATUS_CLOSED)
                .orderByDesc(ChatSession::getCreateTime)
                .last("LIMIT " + Math.max(1, limit))
                .list();
        int count = 0;
        for (ChatSession session : sessions) {
            boolean exists = count(new LambdaQueryWrapper<SessionQuality>()
                    .eq(SessionQuality::getSessionId, session.getSessionId())) > 0;
            if (exists) {
                continue;
            }
            try {
                analyze(session.getSessionId());
                count++;
            } catch (Exception e) {
                log.warn("会话 {} 自动质检失败: {}", session.getSessionId(), e.getMessage());
            }
        }
        if (count > 0) {
            log.info("自动质检完成，共处理 {} 个会话", count);
        }
        return count;
    }

    @Override
    public Map<String, Object> list(long current, long size, String reviewStatus, Long staffId, String grade) {
        LambdaQueryWrapper<SessionQuality> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(reviewStatus)) {
            wrapper.eq(SessionQuality::getReviewStatus, reviewStatus);
        }
        if (staffId != null) {
            wrapper.eq(SessionQuality::getStaffId, staffId);
        }
        if (StringUtils.hasText(grade)) {
            wrapper.eq(SessionQuality::getGrade, grade);
        }
        wrapper.orderByDesc(SessionQuality::getCreateTime);
        Page<SessionQuality> result = page(new Page<>(Math.max(current, 1), Math.max(size, 1)), wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean review(Long id, String reviewStatus, String reviewer, String remark) {
        SessionQuality quality = getById(id);
        if (quality == null) {
            throw new BusinessException(404, "质检记录不存在");
        }
        quality.setReviewStatus(StringUtils.hasText(reviewStatus) ? reviewStatus : "reviewed");
        quality.setReviewer(reviewer);
        quality.setReviewRemark(remark);
        boolean result = updateById(quality);
        log.info("质检人工复核: id={}, reviewer={}, remark={}", id, reviewer, remark);
        return result;
    }

    // ==================== 内部工具 ====================

    private ChatMessage firstBySender(List<ChatMessage> messages, String senderType) {
        return messages.stream()
                .filter(m -> senderType.equalsIgnoreCase(m.getSenderType()))
                .findFirst().orElse(null);
    }

    private ChatMessage lastBySender(List<ChatMessage> messages, String senderType) {
        ChatMessage found = null;
        for (ChatMessage message : messages) {
            if (senderType.equalsIgnoreCase(message.getSenderType())) {
                found = message;
            }
        }
        return found;
    }

    private Integer loadSatisfaction(String sessionId) {
        ChatSessionFeedback feedback = chatSessionFeedbackMapper.selectOne(
                new LambdaQueryWrapper<ChatSessionFeedback>()
                        .eq(ChatSessionFeedback::getSessionId, sessionId)
                        .last("LIMIT 1"));
        return feedback == null ? null : feedback.getSatisfaction();
    }

    private Map<String, Object> issue(String rule, String detail, int deduct, Long messageId) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("rule", rule);
        map.put("detail", detail);
        map.put("deduct", deduct);
        map.put("messageId", messageId == null ? null : String.valueOf(messageId));
        return map;
    }

    private String gradeOf(int score) {
        if (score >= 90) return "excellent";
        if (score >= 80) return "good";
        if (score >= 60) return "pass";
        return "fail";
    }

    private String toJson(List<Map<String, Object>> issues) {
        try {
            return MAPPER.writeValueAsString(issues);
        } catch (Exception e) {
            log.warn("质检问题项序列化失败: {}", e.getMessage());
            return "[]";
        }
    }
}
