package com.smart.customer.controller;

import com.smart.common.vo.Result;
import com.smart.customer.entity.CustomerFeedback;
import com.smart.customer.service.CustomerFeedbackService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 客户满意度评价控制器
 */
@RestController
@RequestMapping("/customer/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    private final CustomerFeedbackService customerFeedbackService;

    /**
     * 提交评价
     */
    @PostMapping
    public Result<CustomerFeedback> submitFeedback(@RequestBody CustomerFeedback feedback) {
        return Result.success("评价提交成功", customerFeedbackService.submitFeedback(feedback));
    }

    /**
     * 根据会话ID查询评价
     */
    @GetMapping("/session/{sessionId}")
    public Result<CustomerFeedback> getBySessionId(@PathVariable String sessionId) {
        return Result.success(customerFeedbackService.getBySessionId(sessionId));
    }

    /**
     * 根据客服ID查询评价列表
     */
    @GetMapping("/staff/{staffId}")
    public Result<List<CustomerFeedback>> getByStaffId(@PathVariable Long staffId) {
        return Result.success(customerFeedbackService.getByStaffId(staffId));
    }

    /**
     * 获取客服平均评分
     */
    @GetMapping("/staff/{staffId}/avg-rating")
    public Result<Double> getAverageRating(@PathVariable Long staffId) {
        return Result.success(customerFeedbackService.getAverageRatingByStaffId(staffId));
    }

    /**
     * 分页查询评价
     */
    @GetMapping
    public Result<Map<String, Object>> listFeedbacks(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) Integer rating) {
        return Result.success(customerFeedbackService.listFeedbacks(current, size, staffId, rating));
    }
}
