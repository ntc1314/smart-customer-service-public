package com.smart.ai.retrieval;

import com.smart.ai.entity.KnowledgeBase;

/**
 * 检索候选：知识条目 + 相似度分数。
 *
 * @param knowledge 命中的知识条目
 * @param score     与查询的相似度（余弦相似度，0~1；混合检索下为 TF-IDF 召回分）
 */
public record ScoredKnowledge(KnowledgeBase knowledge, double score) {
}
