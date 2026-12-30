package com.smart.chat.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.chat.entity.SessionQuality;

import java.util.Map;

/**
 * 会话质检服务：规则质检 + 管理员人工复核
 */
public interface SessionQualityService extends IService<SessionQuality> {

    /**
     * 对指定会话执行规则质检（重复执行则覆盖更新），返回质检结果。
     */
    SessionQuality analyze(String sessionId);

    /**
     * 批量质检最近结束且尚未质检的会话，返回处理条数。
     *
     * @param limit 单次最多处理的会话数
     */
    int analyzeRecent(int limit);

    /**
     * 质检列表（可按复核状态 / 客服 / 等级筛选）
     */
    Map<String, Object> list(long current, long size, String reviewStatus, Long staffId, String grade);

    /**
     * 人工复核
     *
     * @param reviewStatus reviewed-已复核
     */
    boolean review(Long id, String reviewStatus, String reviewer, String remark);
}
