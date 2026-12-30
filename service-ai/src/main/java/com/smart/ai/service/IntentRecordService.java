package com.smart.ai.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.ai.entity.IntentRecord;

import java.util.List;
import java.util.Map;

/**
 * 意图识别记录服务接口
 */
public interface IntentRecordService extends IService<IntentRecord> {

    /**
     * 记录意图识别结果
     */
    IntentRecord addRecord(IntentRecord record);

    /**
     * 分页查询识别记录
     */
    Map<String, Object> listRecords(long current, long size, String sessionId, String intent, String source);

    /**
     * 获取会话的识别记录
     */
    List<IntentRecord> getRecordsBySessionId(String sessionId);

    /**
     * 获取转人工率统计
     */
    Map<String, Object> getTransferStats(String startDate, String endDate);

    /**
     * 按回答通道（source）聚合统计：LLM 命中 / TFIDF 降级 / NONE 兜底 的次数与占比
     */
    Map<String, Object> sourceStats(String startDate, String endDate);

    /**
     * 意图误判率统计。
     *
     * <p>intent_record 没有人工标注的"标准答案"，无法计算严格意义的误判率。
     * 这里以「转人工 或 置信度低于 0.3」作为"AI 未给出可信答案"的**代理口径**估算误判率
     * （记录数去重，同一条同时满足两条件只计一次），并给出按回答通道（source）的下钻。
     */
    Map<String, Object> getMisjudgeStats(String startDate, String endDate);

    /**
     * 未命中知识库的问题聚合（recognized_intent='unknown'），按客户消息去重计数、分页
     */
    Map<String, Object> unknownQuestions(long current, long size);
}