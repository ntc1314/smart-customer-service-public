package com.smart.ai.retrieval;

import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.mapper.KnowledgeBaseMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * I3 混合检索（TF-IDF 向量索引）单元测试（零 Spring 上下文，纯 Mockito）。
 *
 * <p>覆盖：中文 bigram 分词 / 英文数字整词 / 停用词过滤、索引构建后召回按相似度降序、
 * 阈值过滤、空白查询与未构建索引的降级返回。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class KnowledgeIndexServiceTest {

    @Mock
    KnowledgeBaseMapper knowledgeBaseMapper;

    @Mock
    StringRedisTemplate stringRedisTemplate;

    @InjectMocks
    KnowledgeIndexService service;

    private KnowledgeBase kb(long id, String question, String keywords) {
        KnowledgeBase k = new KnowledgeBase();
        k.setId(id);
        k.setQuestion(question);
        k.setKeywords(keywords);
        return k;
    }

    @Test
    @DisplayName("分词：中文 bigram + 英文数字整词 + 停用词过滤 + 空输入")
    void tokenize_basic() {
        List<String> t = service.tokenize("如何重置密码");
        assertTrue(t.contains("重置"), "应切出 bigram「重置」");
        assertTrue(t.contains("密码"), "应切出 bigram「密码」");
        assertFalse(t.contains("如何"), "停用词「如何」应被过滤");
        assertTrue(service.tokenize("").isEmpty(), "空串返回空");
        assertTrue(service.tokenize(null).isEmpty(), "null 返回空");
        assertTrue(service.tokenize("ABC123").contains("abc123"), "英文数字整词应转小写保留");
    }

    @Test
    @DisplayName("索引未构建时 isReady=false 且 recall 返回空")
    void notReady_returnsEmpty() {
        assertFalse(service.isReady());
        assertTrue(service.recall("任意问题", 3, 0.0).isEmpty());
    }

    @Test
    @DisplayName("recall：命中相关知识并按相似度降序返回")
    void recall_ranksBySimilarity() {
        when(knowledgeBaseMapper.selectList(any())).thenReturn(List.of(
                kb(1L, "如何重置密码", "密码 重置 忘记密码"),
                kb(2L, "如何申请退款", "退款 退费 退货")));
        service.rebuild();
        assertTrue(service.isReady(), "构建后索引应可用");

        List<ScoredKnowledge> hits = service.recall("重置密码怎么办", 5, 0.0);
        assertFalse(hits.isEmpty(), "应召回相关知识");
        assertEquals(1L, hits.get(0).knowledge().getId(), "命中的应是密码知识条目");
        assertTrue(hits.get(0).score() > 0.0 && hits.get(0).score() <= 1.0,
                "余弦相似度应落在 (0,1]");
    }

    @Test
    @DisplayName("recall：阈值过滤掉低分候选")
    void recall_thresholdFilters() {
        when(knowledgeBaseMapper.selectList(any())).thenReturn(List.of(
                kb(1L, "如何重置密码", "密码 重置")));
        service.rebuild();
        assertFalse(service.recall("重置密码", 5, 0.0).isEmpty(), "低阈值应召回");
        assertTrue(service.recall("重置密码", 5, 1.5).isEmpty(), "高于所有分数的阈值应过滤为空");
    }

    @Test
    @DisplayName("recall：空白/null 查询返回空")
    void recall_blankQuery() {
        when(knowledgeBaseMapper.selectList(any())).thenReturn(List.of(kb(1L, "如何重置密码", "密码")));
        service.rebuild();
        assertTrue(service.recall("   ", 5, 0.0).isEmpty());
        assertTrue(service.recall(null, 5, 0.0).isEmpty());
    }
}
