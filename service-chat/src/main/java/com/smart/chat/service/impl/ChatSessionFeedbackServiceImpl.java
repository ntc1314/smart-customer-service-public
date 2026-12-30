package com.smart.chat.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.entity.ChatSessionFeedback;
import com.smart.chat.entity.ChatSessionFeedbackVO;
import com.smart.chat.feign.CustomerFeignClient;
import com.smart.chat.mapper.ChatSessionFeedbackMapper;
import com.smart.chat.service.ChatSessionFeedbackService;
import com.smart.chat.service.ChatSessionService;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatSessionFeedbackServiceImpl extends ServiceImpl<ChatSessionFeedbackMapper, ChatSessionFeedback>
        implements ChatSessionFeedbackService {

    private final ChatSessionService chatSessionService;
    private final CustomerFeignClient customerFeignClient;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatSessionFeedback submit(String sessionId, Long customerId, Integer satisfaction, String comment) {
        if (sessionId == null || customerId == null || satisfaction == null || satisfaction < 1 || satisfaction > 5) {
            throw new BusinessException("评价参数不合法");
        }
        ChatSession session = chatSessionService.getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }
        if (!customerId.equals(session.getCustomerId())) {
            throw new BusinessException(403, "无权评价该会话");
        }
        if (!CommonConst.SESSION_STATUS_CLOSED.equals(session.getStatus())) {
            throw new BusinessException("会话尚未结束，暂不能评价");
        }
        if (count(new LambdaQueryWrapper<ChatSessionFeedback>().eq(ChatSessionFeedback::getSessionId, sessionId)) > 0) {
            throw new BusinessException("该会话已评价");
        }
        ChatSessionFeedback feedback = new ChatSessionFeedback();
        feedback.setSessionId(sessionId);
        feedback.setCustomerId(customerId);
        feedback.setSatisfaction(satisfaction);
        feedback.setComment(comment);
        save(feedback);

        // 差评回访闭环（#6）：满意度 ≤ 2 星自动生成「待回访」任务，由客服跟进原因与补救措施。
        // 回访任务创建失败不影响评价落库，仅记日志。
        if (satisfaction <= BAD_REVIEW_THRESHOLD) {
            createBadReviewFollowUp(session, sessionId, customerId, satisfaction, comment);
        }
        return feedback;
    }

    /** 差评阈值：1-2 星视为差评 */
    private static final int BAD_REVIEW_THRESHOLD = 2;

    /**
     * 差评自动生成待回访任务（跨服务调用 service-customer）。
     */
    private void createBadReviewFollowUp(ChatSession session, String sessionId, Long customerId,
                                        Integer satisfaction, String comment) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("customerId", customerId);
            payload.put("relatedType", "session");
            payload.put("relatedId", sessionId);
            payload.put("status", "planned");
            payload.put("source", "bad_review");
            payload.put("visitorName", session.getStaffName());
            payload.put("content", String.format("客户对本次会话评价 %d 星%s，需回访了解原因并跟进处理。",
                    satisfaction, StringUtils.hasText(comment) ? "（" + comment + "）" : ""));
            payload.put("reason", comment);
            customerFeignClient.createFollowUp(payload);
            log.info("差评自动生成回访任务: sessionId={}, customerId={}, satisfaction={}",
                    sessionId, customerId, satisfaction);
        } catch (Exception e) {
            log.warn("差评回访任务创建失败（不影响评价落库）: sessionId={}, error={}", sessionId, e.getMessage());
        }
    }

    @Override
    public ChatSessionFeedback getBySessionForCustomer(String sessionId, Long customerId) {
        if (customerId == null) {
            throw new BusinessException(401, "未登录");
        }
        ChatSession session = chatSessionService.getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }
        if (!customerId.equals(session.getCustomerId())) {
            throw new BusinessException(403, "无权查看该会话评价");
        }
        return getOne(new LambdaQueryWrapper<ChatSessionFeedback>()
                .eq(ChatSessionFeedback::getSessionId, sessionId)
                .eq(ChatSessionFeedback::getCustomerId, customerId));
    }

    @Override
    public List<ChatSessionFeedbackVO> listByStaffId(Long staffId) {
        return baseMapper.listByStaffId(staffId);
    }

    @Override
    public Map<String, Object> getAvgRatingByStaffId(Long staffId) {
        return baseMapper.avgRatingByStaffId(staffId);
    }

    @Override
    public IPage<ChatSessionFeedbackVO> pageFeedbacks(long current, long size) {
        Page<ChatSessionFeedbackVO> page = new Page<>(current, size);
        return baseMapper.pageFeedbacks(page);
    }
}
