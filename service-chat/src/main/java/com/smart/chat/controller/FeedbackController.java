package com.smart.chat.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.smart.chat.entity.ChatSessionFeedback;
import com.smart.chat.entity.ChatSessionFeedbackVO;
import com.smart.chat.service.ChatSessionFeedbackService;
import com.smart.common.constant.CommonConst;
import com.smart.common.vo.Result;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
public class FeedbackController {
    private final ChatSessionFeedbackService feedbackService;

    @PostMapping("/feedback")
    public Result<ChatSessionFeedback> submit(@RequestBody FeedbackRequest request,
            @RequestHeader(value = CommonConst.USER_ID_HEADER, required = false) Long headerCustomerId) {
        Long customerId = headerCustomerId != null ? headerCustomerId : request.getCustomerId();
        return Result.success("评价提交成功", feedbackService.submit(request.getSessionId(), customerId,
                request.getSatisfaction(), request.getComment()));
    }

    @GetMapping("/feedback/session/{sessionId}")
    public Result<ChatSessionFeedback> getBySession(@PathVariable String sessionId,
            @RequestHeader(value = CommonConst.USER_ID_HEADER, required = false) Long headerCustomerId,
            @RequestParam(required = false) Long customerId) {
        Long currentCustomerId = headerCustomerId != null ? headerCustomerId : customerId;
        return Result.success(feedbackService.getBySessionForCustomer(sessionId, currentCustomerId));
    }

    @GetMapping("/feedback/staff/{staffId}")
    public Result<List<ChatSessionFeedbackVO>> listByStaff(@PathVariable Long staffId) {
        return Result.success(feedbackService.listByStaffId(staffId));
    }

    @GetMapping("/feedback/staff/{staffId}/avg-rating")
    public Result<Map<String, Object>> avgRatingByStaff(@PathVariable Long staffId) {
        return Result.success(feedbackService.getAvgRatingByStaffId(staffId));
    }

    @GetMapping("/feedback")
    public Result<IPage<ChatSessionFeedbackVO>> pageFeedbacks(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size) {
        return Result.success(feedbackService.pageFeedbacks(current, size));
    }

    @Data
    public static class FeedbackRequest {
        private String sessionId;
        private Long customerId;
        private Integer satisfaction;
        private String comment;
    }
}
