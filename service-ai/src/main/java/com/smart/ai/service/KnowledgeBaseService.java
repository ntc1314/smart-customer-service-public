package com.smart.ai.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.ai.entity.KnowledgeBase;

import java.util.List;
import java.util.Map;

/**
 * 知识库服务接口
 */
public interface KnowledgeBaseService extends IService<KnowledgeBase> {

    /**
     * 添加知识条目
     */
    boolean addKnowledge(KnowledgeBase knowledge);

    /**
     * 更新知识条目
     * @param role 调用者角色（来自网关 X-User-Role），客服仅允许编辑草稿态，避免篡改已发布知识
     */
    boolean updateKnowledge(KnowledgeBase knowledge, String role);

    /**
     * 分页查询知识库
     */
    Map<String, Object> listKnowledge(long current, long size, String category, String keyword, Integer status);

    /**
     * 搜索知识库（用于AI匹配）
     */
    List<KnowledgeBase> searchForMatch(String question);

    /**
     * 批量导入知识
     */
    int batchImport(List<KnowledgeBase> knowledgeList);

    /**
     * 导出知识库
     */
    List<KnowledgeBase> exportAll(String category);

    /**
     * 按分类统计数量
     */
    List<Map<String, Object>> getCategoryStats();

    // ==================== 审核流与版本管理 ====================

    /**
     * 提交审核：草稿 → 待审核
     */
    boolean submitReview(Long id, String operator);

    /**
     * 审核通过：待审核 → 已发布（版本号 +1，留存版本快照，并刷新检索索引）
     */
    boolean approve(Long id, String operator);

    /**
     * 审核驳回：待审核 → 草稿，记录驳回原因
     */
    boolean reject(Long id, String remark, String operator);

    /**
     * 查询某条知识的版本历史（版本号倒序）
     */
    List<com.smart.ai.entity.KnowledgeVersion> listVersions(Long knowledgeId);

    /**
     * 恢复指定历史版本：内容回滚并生成一个新版本（版本号 +1，变更类型 rollback）
     */
    boolean rollback(Long id, Integer version, String operator);
}