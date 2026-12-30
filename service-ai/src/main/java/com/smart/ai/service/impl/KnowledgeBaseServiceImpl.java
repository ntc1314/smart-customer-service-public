package com.smart.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.entity.KnowledgeVersion;
import com.smart.ai.mapper.KnowledgeBaseMapper;
import com.smart.ai.mapper.KnowledgeVersionMapper;
import com.smart.ai.service.KnowledgeBaseService;
import com.smart.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 知识库服务实现
 */
@Slf4j
@Service
public class KnowledgeBaseServiceImpl extends ServiceImpl<KnowledgeBaseMapper, KnowledgeBase> implements KnowledgeBaseService {

    /**
     * Day 8-9 创新 I3：知识条目变动后需要重建 TF-IDF 索引，否则新条目检索不到。
     * 依赖方向是 Service → IndexService → Mapper，不存在循环依赖。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.smart.ai.retrieval.KnowledgeIndexService knowledgeIndexService;

    @org.springframework.beans.factory.annotation.Autowired
    private KnowledgeVersionMapper knowledgeVersionMapper;

    /** 审核状态：草稿（新建默认） */
    private static final String REVIEW_DRAFT = "draft";
    /** 审核状态：待审核 */
    private static final String REVIEW_PENDING = "pending";
    /** 审核状态：已发布（仅该状态参与 RAG 检索） */
    private static final String REVIEW_PUBLISHED = "published";

    /**
     * 刷新检索索引。索引重建失败绝不能影响知识条目的增删改业务，故一律吞掉异常。
     */
    private void refreshIndex() {
        if (knowledgeIndexService == null) {
            return;
        }
        try {
            knowledgeIndexService.rebuild();
        } catch (Exception e) {
            log.warn("知识条目变动后重建检索索引失败，不影响本次操作。cause={}", e.getMessage());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean addKnowledge(KnowledgeBase knowledge) {
        if (knowledge.getStatus() == null) {
            knowledge.setStatus(1);
        }
        // 审核流：新建知识默认进入草稿，需提交并由管理员审核通过后才对外可见（参与检索）
        if (knowledge.getReviewStatus() == null || knowledge.getReviewStatus().isBlank()) {
            knowledge.setReviewStatus(REVIEW_DRAFT);
        }
        if (knowledge.getVersion() == null) {
            knowledge.setVersion(1);
        }
        boolean result = this.save(knowledge);
        if (result) {
            log.info("添加知识条目成功: id={}, category={}", knowledge.getId(), knowledge.getCategory());
            refreshIndex();
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateKnowledge(KnowledgeBase knowledge, String role) {
        KnowledgeBase exist = this.getById(knowledge.getId());
        if (exist == null) {
            throw new BusinessException("知识条目不存在");
        }
        // 客服仅可编辑草稿态知识；已提交/已发布需走审核流，由管理员处理，禁止越权篡改
        if (!"admin".equalsIgnoreCase(role) && !REVIEW_DRAFT.equals(exist.getReviewStatus())) {
            throw new BusinessException("仅管理员可编辑非草稿状态的知识，客服请保持在草稿阶段修改");
        }
        knowledge.setCreateTime(null);
        boolean result = this.updateById(knowledge);
        if (result) {
            log.info("更新知识条目成功: id={}", knowledge.getId());
            refreshIndex();
        }
        return result;
    }

    /**
     * 删除知识条目后同步重建索引（重载父类方法，保证任何删除路径都能刷新索引）。
     */
    @Override
    public boolean removeById(java.io.Serializable id) {
        boolean result = super.removeById(id);
        if (result) {
            log.info("删除知识条目成功: id={}", id);
            refreshIndex();
        }
        return result;
    }

    @Override
    public Map<String, Object> listKnowledge(long current, long size, String category, String keyword, Integer status) {
        Page<KnowledgeBase> page = new Page<>(current, size);
        LambdaQueryWrapper<KnowledgeBase> wrapper = new LambdaQueryWrapper<>();

        if (StringUtils.hasText(category)) {
            wrapper.eq(KnowledgeBase::getCategory, category);
        }
        if (status != null) {
            wrapper.eq(KnowledgeBase::getStatus, status);
        }
        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(KnowledgeBase::getQuestion, keyword)
                    .or().like(KnowledgeBase::getAnswer, keyword)
                    .or().like(KnowledgeBase::getKeywords, keyword));
        }

        wrapper.orderByDesc(KnowledgeBase::getCreateTime);
        Page<KnowledgeBase> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    public List<KnowledgeBase> searchForMatch(String question) {
        // 获取所有已发布的启用知识条目（草稿/待审核不参与匹配）
        LambdaQueryWrapper<KnowledgeBase> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(KnowledgeBase::getStatus, 1)
                .eq(KnowledgeBase::getReviewStatus, REVIEW_PUBLISHED);
        return this.list(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchImport(List<KnowledgeBase> knowledgeList) {
        if (knowledgeList == null || knowledgeList.isEmpty()) {
            throw new BusinessException("导入数据不能为空");
        }

        int count = 0;
        for (KnowledgeBase knowledge : knowledgeList) {
            knowledge.setId(null);
            knowledge.setCreateTime(null);
            knowledge.setUpdateTime(null);
            if (knowledge.getStatus() == null) {
                knowledge.setStatus(1);
            }
            // 批量导入视为管理员导入既有资料，直接发布
            if (knowledge.getReviewStatus() == null || knowledge.getReviewStatus().isBlank()) {
                knowledge.setReviewStatus(REVIEW_PUBLISHED);
            }
            if (knowledge.getVersion() == null) {
                knowledge.setVersion(1);
            }
            this.save(knowledge);
            count++;
        }

        log.info("批量导入知识条目: count={}", count);
        refreshIndex();
        return count;
    }

    @Override
    public List<KnowledgeBase> exportAll(String category) {
        LambdaQueryWrapper<KnowledgeBase> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(category)) {
            wrapper.eq(KnowledgeBase::getCategory, category);
        }
        wrapper.orderByAsc(KnowledgeBase::getCategory, KnowledgeBase::getId);
        return this.list(wrapper);
    }

    @Override
    public List<Map<String, Object>> getCategoryStats() {
        List<KnowledgeBase> all = this.list();
        Map<String, Long> groupMap = all.stream()
                .filter(k -> k.getCategory() != null)
                .collect(Collectors.groupingBy(KnowledgeBase::getCategory, Collectors.counting()));

        List<Map<String, Object>> stats = new ArrayList<>();
        for (Map.Entry<String, Long> entry : groupMap.entrySet()) {
            Map<String, Object> item = new HashMap<>();
            item.put("category", entry.getKey());
            item.put("count", entry.getValue());
            stats.add(item);
        }

        stats.sort((a, b) -> Long.compare(((Number) b.get("count")).longValue(), ((Number) a.get("count")).longValue()));
        return stats;
    }

    // ==================== 审核流与版本管理 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean submitReview(Long id, String operator) {
        KnowledgeBase exist = requireKnowledge(id);
        if (REVIEW_PUBLISHED.equals(exist.getReviewStatus())) {
            throw new BusinessException("已发布的知识无需重复提交审核");
        }
        KnowledgeBase patch = new KnowledgeBase();
        patch.setId(id);
        patch.setReviewStatus(REVIEW_PENDING);
        patch.setReviewRemark(null);
        patch.setSubmitter(operator);
        boolean result = this.updateById(patch);
        log.info("知识条目提交审核: id={}, operator={}", id, operator);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean approve(Long id, String operator) {
        KnowledgeBase exist = requireKnowledge(id);
        int nextVersion = (exist.getVersion() == null ? 1 : exist.getVersion()) + 1;
        KnowledgeBase patch = new KnowledgeBase();
        patch.setId(id);
        patch.setReviewStatus(REVIEW_PUBLISHED);
        patch.setVersion(nextVersion);
        patch.setStatus(1);
        patch.setReviewRemark(null);
        boolean result = this.updateById(patch);
        if (result) {
            // 发布后内容即为线上生效版本，留存快照供回溯
            KnowledgeBase published = this.getById(id);
            saveSnapshot(published, nextVersion, "publish", operator);
            refreshIndex();
            log.info("知识条目审核通过并发布: id={}, version={}, operator={}", id, nextVersion, operator);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean reject(Long id, String remark, String operator) {
        requireKnowledge(id);
        KnowledgeBase patch = new KnowledgeBase();
        patch.setId(id);
        patch.setReviewStatus(REVIEW_DRAFT);
        patch.setReviewRemark(remark);
        boolean result = this.updateById(patch);
        log.info("知识条目审核驳回: id={}, remark={}, operator={}", id, remark, operator);
        return result;
    }

    @Override
    public List<KnowledgeVersion> listVersions(Long knowledgeId) {
        LambdaQueryWrapper<KnowledgeVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(KnowledgeVersion::getKnowledgeId, knowledgeId)
                .orderByDesc(KnowledgeVersion::getVersion);
        return knowledgeVersionMapper.selectList(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean rollback(Long id, Integer version, String operator) {
        KnowledgeBase exist = requireKnowledge(id);
        KnowledgeVersion target = knowledgeVersionMapper.selectOne(new LambdaQueryWrapper<KnowledgeVersion>()
                .eq(KnowledgeVersion::getKnowledgeId, id)
                .eq(KnowledgeVersion::getVersion, version)
                .last("LIMIT 1"));
        if (target == null) {
            throw new BusinessException(404, "版本 v" + version + " 不存在");
        }

        int nextVersion = (exist.getVersion() == null ? 1 : exist.getVersion()) + 1;
        KnowledgeBase patch = new KnowledgeBase();
        patch.setId(id);
        patch.setQuestion(target.getQuestion());
        patch.setAnswer(target.getAnswer());
        patch.setCategory(target.getCategory());
        patch.setKeywords(target.getKeywords());
        patch.setReviewStatus(REVIEW_PUBLISHED);
        patch.setVersion(nextVersion);
        patch.setStatus(1);
        patch.setReviewRemark("回滚自 v" + version);
        boolean result = this.updateById(patch);
        if (result) {
            KnowledgeBase rolled = this.getById(id);
            saveSnapshot(rolled, nextVersion, "rollback", operator);
            refreshIndex();
            log.info("知识条目回滚成功: id={}, 从 v{} 回滚为 v{}, operator={}", id, version, nextVersion, operator);
        }
        return result;
    }

    /** 知识条目存在性校验 */
    private KnowledgeBase requireKnowledge(Long id) {
        KnowledgeBase exist = id == null ? null : this.getById(id);
        if (exist == null) {
            throw new BusinessException(404, "知识条目不存在");
        }
        return exist;
    }

    /** 留存版本快照 */
    private void saveSnapshot(KnowledgeBase knowledge, int version, String changeType, String operator) {
        KnowledgeVersion snapshot = new KnowledgeVersion();
        snapshot.setKnowledgeId(knowledge.getId());
        snapshot.setVersion(version);
        snapshot.setQuestion(knowledge.getQuestion());
        snapshot.setAnswer(knowledge.getAnswer());
        snapshot.setCategory(knowledge.getCategory());
        snapshot.setKeywords(knowledge.getKeywords());
        snapshot.setStatus(knowledge.getStatus());
        snapshot.setReviewStatus(knowledge.getReviewStatus());
        snapshot.setChangeType(changeType);
        snapshot.setOperator(operator);
        knowledgeVersionMapper.insert(snapshot);
    }
}