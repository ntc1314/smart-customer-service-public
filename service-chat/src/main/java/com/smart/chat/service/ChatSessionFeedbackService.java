package com.smart.chat.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.chat.entity.ChatSessionFeedback;
import com.smart.chat.entity.ChatSessionFeedbackVO;

import java.util.List;
import java.util.Map;

public interface ChatSessionFeedbackService extends IService<ChatSessionFeedback> {
    ChatSessionFeedback submit(String sessionId, Long customerId, Integer satisfaction, String comment);
    ChatSessionFeedback getBySessionForCustomer(String sessionId, Long customerId);
    List<ChatSessionFeedbackVO> listByStaffId(Long staffId);
    Map<String, Object> getAvgRatingByStaffId(Long staffId);
    IPage<ChatSessionFeedbackVO> pageFeedbacks(long current, long size);
}
