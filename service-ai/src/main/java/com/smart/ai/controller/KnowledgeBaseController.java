package com.smart.ai.controller;

import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.service.AiService;
import com.smart.ai.service.KnowledgeBaseService;
import com.smart.common.vo.Result;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 知识库管理控制器
 */
@RestController
@RequestMapping("/ai/knowledge")
@RequiredArgsConstructor
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;

    /**
     * 分页查询知识库
     */
    @GetMapping
    public Result<Map<String, Object>> listKnowledge(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return Result.success(knowledgeBaseService.listKnowledge(current, size, category, keyword, status));
    }

    /**
     * 根据ID获取知识条目
     */
    @GetMapping("/{id}")
    public Result<KnowledgeBase> getById(@PathVariable Long id) {
        return Result.success(knowledgeBaseService.getById(id));
    }

    /**
     * 新增知识条目（返回含分配 ID 的条目，便于后续「提交审核」等连续操作）
     * <p>审核流：新增默认落为草稿（draft），需提交审核并通过后才对外生效。
     */
    @PostMapping
    public Result<KnowledgeBase> addKnowledge(@Valid @RequestBody KnowledgeBase knowledge) {
        knowledgeBaseService.addKnowledge(knowledge);
        return Result.success("添加知识条目成功", knowledge);
    }

    /**
     * 更新知识条目
     */
    @PutMapping("/{id}")
    public Result<Void> updateKnowledge(@PathVariable Long id,
                                        @RequestBody KnowledgeBase knowledge,
                                        @RequestHeader(value = "X-User-Role", required = false) String role) {
        knowledge.setId(id);
        knowledgeBaseService.updateKnowledge(knowledge, role);
        return Result.success("更新知识条目成功", null);
    }

    /**
     * 删除知识条目
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteKnowledge(@PathVariable Long id) {
        knowledgeBaseService.removeById(id);
        return Result.success("删除知识条目成功", null);
    }

    /**
     * 批量导入
     */
    @PostMapping("/batch-import")
    public Result<Integer> batchImport(@RequestBody List<KnowledgeBase> knowledgeList) {
        int count = knowledgeBaseService.batchImport(knowledgeList);
        return Result.success("批量导入成功", count);
    }

    /**
     * 导出
     */
    @GetMapping("/export")
    public Result<List<KnowledgeBase>> exportKnowledge(@RequestParam(required = false) String category) {
        return Result.success(knowledgeBaseService.exportAll(category));
    }

    /**
     * 分类统计
     */
    @GetMapping("/category-stats")
    public Result<List<Map<String, Object>>> getCategoryStats() {
        return Result.success(knowledgeBaseService.getCategoryStats());
    }
    @GetMapping("/categories")
    public Result<List<String>> getCategories() {
        return Result.success(knowledgeBaseService.getCategoryStats().stream().map(item -> String.valueOf(item.get("category"))).toList());
    }

    // ==================== 审核流与版本管理 ====================

    /**
     * 提交审核（草稿 → 待审核）
     */
    @PostMapping("/{id}/submit-review")
    public Result<Void> submitReview(@PathVariable Long id,
                                     @RequestHeader(value = "X-User-Name", required = false) String operator) {
        knowledgeBaseService.submitReview(id, operator);
        return Result.success("已提交审核", null);
    }

    /**
     * 审核通过（待审核 → 已发布，版本 +1）
     */
    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id,
                                @RequestHeader(value = "X-User-Name", required = false) String operator) {
        knowledgeBaseService.approve(id, operator);
        return Result.success("审核通过并发布", null);
    }

    /**
     * 审核驳回（待审核 → 草稿，记录原因）
     */
    @PostMapping("/{id}/reject")
    public Result<Void> reject(@PathVariable Long id,
                               @RequestHeader(value = "X-User-Name", required = false) String operator,
                               @RequestBody(required = false) Map<String, String> body) {
        String remark = body == null ? null : body.get("remark");
        knowledgeBaseService.reject(id, remark, operator);
        return Result.success("已驳回", null);
    }

    /**
     * 版本历史（版本号倒序）
     */
    @GetMapping("/{id}/versions")
    public Result<List<com.smart.ai.entity.KnowledgeVersion>> listVersions(@PathVariable Long id) {
        return Result.success(knowledgeBaseService.listVersions(id));
    }

    /**
     * 回滚到指定历史版本（生成新版本，变更类型 rollback）
     */
    @PostMapping("/{id}/rollback/{version}")
    public Result<Void> rollback(@PathVariable Long id,
                                 @PathVariable Integer version,
                                 @RequestHeader(value = "X-User-Name", required = false) String operator) {
        knowledgeBaseService.rollback(id, version, operator);
        return Result.success("已回滚到 v" + version, null);
    }
}