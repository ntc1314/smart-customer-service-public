package com.smart.ai.service;

import com.smart.ai.entity.IntentRecord;
import com.smart.ai.entity.KnowledgeBase;

import java.util.Map;

/**
 * AI 意图识别服务
 */
public interface AiService {

    /**
     * 处理客户消息，返回AI回复
     *
     * @param sessionId       会话ID
     * @param customerMessage 客户消息
     * @return 回复结果，包含：answer, confidence, intent, source, isTransferredToHuman
     */
    Map<String, Object> processMessage(String sessionId, String customerMessage);
}
