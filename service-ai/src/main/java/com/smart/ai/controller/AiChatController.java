package com.smart.ai.controller;

import com.smart.ai.entity.IntentRecord;
import com.smart.ai.service.AiService;
import com.smart.ai.service.IntentRecordService;
import com.smart.common.vo.Result;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * AI 聊天控制器
 */
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class AiChatController {

    private final AiService aiService;
    private final IntentRecordService intentRecordService;

    /**
     * AI 处理消息（白名单路径）
     */
    @PostMapping("/chat")
    public Result<Map<String, Object>> chat(@RequestBody ChatRequest request) {
        Map<String, Object> result = aiService.processMessage(request.getSessionId(), request.getMessage());
        return Result.success(result);
    }

    /**
     * 分页查询识别记录
     */
    @GetMapping("/intent/records")
    public Result<Map<String, Object>> listRecords(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String sessionId,
            @RequestParam(required = false) String intent,
            @RequestParam(required = false) String source) {
        return Result.success(intentRecordService.listRecords(current, size, sessionId, intent, source));
    }

    /**
     * 按回答通道聚合统计（LLM 命中率 / TFIDF 降级率 / 转人工率）
     */
    @GetMapping("/intent/source-stats")
    public Result<Map<String, Object>> sourceStats(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return Result.success(intentRecordService.sourceStats(startDate, endDate));
    }

    /**
     * 未命中知识库的问题聚合（按客户消息去重计数）
     */
    @GetMapping("/intent/unknown-questions")
    public Result<Map<String, Object>> unknownQuestions(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size) {
        return Result.success(intentRecordService.unknownQuestions(current, size));
    }

    /**
     * 获取会话的识别记录
     */
    @GetMapping("/intent/records/{sessionId}")
    public Result<List<IntentRecord>> getRecordsBySessionId(@PathVariable String sessionId) {
        return Result.success(intentRecordService.getRecordsBySessionId(sessionId));
    }

    /**
     * 获取转人工统计
     */
    @GetMapping("/intent/transfer-stats")
    public Result<Map<String, Object>> getTransferStats(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return Result.success(intentRecordService.getTransferStats(startDate, endDate));
    }

    /**
     * I5 误判率统计（代理口径：转人工 或 置信度<0.3），含按回答通道下钻
     */
    @GetMapping("/intent/misjudge-stats")
    public Result<Map<String, Object>> getMisjudgeStats(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return Result.success(intentRecordService.getMisjudgeStats(startDate, endDate));
    }

    /**
     * 根据ID获取识别记录
     */
    @GetMapping("/intent/records/detail/{id}")
    public Result<IntentRecord> getRecordById(@PathVariable Long id) {
        return Result.success(intentRecordService.getById(id));
    }

    // ========== 内部请求类 ==========

    @Data
    public static class ChatRequest {
        private String sessionId;
        private String message;
    }
    @GetMapping("/stats")
    public Result<Map<String, Object>> getStats(@RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate) {
        Map<String, Object> stats = intentRecordService.getTransferStats(startDate, endDate);
        long total = ((Number) stats.getOrDefault("totalRecords", 0L)).longValue();
        long transferred = ((Number) stats.getOrDefault("transferredCount", 0L)).longValue();
        stats.put("resolveRate", total == 0 ? 0.0 : Math.round((total - transferred) * 10000.0 / total) / 100.0);
        return Result.success(stats);
    }
}