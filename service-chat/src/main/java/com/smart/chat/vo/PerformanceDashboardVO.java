package com.smart.chat.vo;

import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.annotation.JSONField;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * I7 绩效实时看板数据载体。
 * <p>聚合 4 个核心指标（接待数 / 今日接待 / 平均首响 / 满意度）+ 在线客服数 + 客服排行，
 * 供 HTTP 接口按需拉取与 WebSocket 每 30s 推送复用。
 */
@Data
public class PerformanceDashboardVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 接待总数（历史所有会话） */
    private long totalSessions;

    /** 今日接待（create_time 在今天 00:00 之后的会话数） */
    private long todaySessions;

    /** 团队平均首次响应时长（秒），口径：客户首条消息 → 客服首条消息 */
    private Double avgResponseTime;

    /** 团队平均满意度（0~5） */
    private Double avgSatisfaction;

    /** 当前在线可接待客服数（service-staff 可用客服） */
    private int onlineStaff;

    /** 客服绩效排行（按满意度降序） */
    private List<StaffRankingItem> ranking;

    /** 数据生成时间戳（毫秒） */
    private long timestamp;

    @Data
    public static class StaffRankingItem implements Serializable {
        private static final long serialVersionUID = 1L;
        /**
         * 客服雪花ID（19 位）。WS 走 fastjson2（不认 Jackson 的全局 Long→String），
         * 若不显式指定则被序列化为数字，前端 JS 超过 2^53 会丢精度，故序列化为字符串。
         */
        @JSONField(serializeFeatures = JSONWriter.Feature.WriteLongAsString)
        private Long staffId;
        private String staffName;
        private long sessionCount;
        private Double avgResponseTime;
        private Double satisfaction;
    }
}
