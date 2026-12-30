package com.smart.chat.controller;

import com.smart.chat.entity.SessionQuality;
import com.smart.chat.service.SessionQualityService;
import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 会话质检控制器（管理员视角：查看评分卡、定位问题消息、人工复核）。
 * <p>质检属管理职责：网关对 {@code GET /chat/**} 放行了客户角色，故在服务层显式限制为管理员，
 * 避免客户通过直连服务看到质检结论。
 */
@RestController
@RequestMapping("/chat/quality")
@RequiredArgsConstructor
public class QualityController {

    private final SessionQualityService sessionQualityService;

    /**
     * 质检列表（按复核状态 / 客服 / 等级筛选）
     */
    @GetMapping
    public Result<Map<String, Object>> list(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String reviewStatus,
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) String grade) {
        requireSupervisor(role);
        return Result.success(sessionQualityService.list(current, size, reviewStatus, staffId, grade));
    }

    /**
     * 对指定会话执行质检（重复执行覆盖更新）
     */
    @PostMapping("/analyze/{sessionId}")
    public Result<SessionQuality> analyze(@PathVariable String sessionId,
                                          @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireSupervisor(role);
        return Result.success("质检完成", sessionQualityService.analyze(sessionId));
    }

    /**
     * 批量质检最近结束的会话
     */
    @PostMapping("/analyze-recent")
    public Result<Integer> analyzeRecent(@RequestHeader(value = "X-User-Role", required = false) String role,
                                         @RequestParam(defaultValue = "20") int limit) {
        requireSupervisor(role);
        int count = sessionQualityService.analyzeRecent(limit);
        return Result.success("本次质检 " + count + " 个会话", count);
    }

    /**
     * 人工复核（确认评分卡结论）
     */
    @PostMapping("/{id}/review")
    public Result<Void> review(@PathVariable Long id,
                               @RequestHeader(value = "X-User-Role", required = false) String role,
                               @RequestHeader(value = "X-User-Name", required = false) String reviewer,
                               @RequestBody(required = false) Map<String, String> body) {
        requireSupervisor(role);
        String reviewStatus = body == null ? "reviewed" : body.getOrDefault("reviewStatus", "reviewed");
        String remark = body == null ? null : body.get("remark");
        sessionQualityService.review(id, reviewStatus, reviewer, remark);
        return Result.success("复核完成", null);
    }

    private void requireSupervisor(String role) {
        if (!"admin".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "仅管理员可访问会话质检");
        }
    }
}
