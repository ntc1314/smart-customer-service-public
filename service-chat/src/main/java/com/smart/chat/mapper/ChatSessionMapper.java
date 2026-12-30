package com.smart.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.chat.entity.ChatSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 聊天会话 Mapper
 */
@Mapper
public interface ChatSessionMapper extends BaseMapper<ChatSession> {

    /**
     * 按天统计指定时间范围内的会话创建数量
     */
    @Select("SELECT DATE_FORMAT(create_time, '%Y-%m-%d') as day, COUNT(*) as cnt " +
            "FROM chat_session WHERE create_time >= #{start} AND create_time < #{end} " +
            "GROUP BY day ORDER BY day")
    List<Map<String, Object>> selectSessionTrend(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /**
     * I2 动态负载均衡：按客服聚合「平均首次响应时长(秒)」。
     * 取每个已关闭会话中「客户首条消息」到「客服首条消息」的秒数差求平均。
     */
    @Select("SELECT t.staff_id AS staffId, AVG(TIMESTAMPDIFF(SECOND, t.firstCust, t.firstStaff)) AS avgResp " +
            "FROM (" +
            "  SELECT cs.staff_id AS staff_id, " +
            "    (SELECT MIN(m.create_time) FROM chat_message m WHERE m.session_id = cs.session_id AND m.sender_type='customer') AS firstCust, " +
            "    (SELECT MIN(m.create_time) FROM chat_message m WHERE m.session_id = cs.session_id AND m.sender_type='staff') AS firstStaff " +
            "  FROM chat_session cs WHERE cs.staff_id IS NOT NULL AND cs.status='closed'" +
            ") t " +
            "WHERE t.firstCust IS NOT NULL AND t.firstStaff IS NOT NULL AND t.firstStaff >= t.firstCust " +
            "GROUP BY t.staff_id")
    List<Map<String, Object>> selectStaffAvgResponseTime();

    /**
     * I2 动态负载均衡：按客服聚合「平均满意度评分(0-5)」。
     * 由 chat_session_feedback 关联 chat_session 拿到 staff_id 后求平均。
     */
    @Select("SELECT cs.staff_id AS staffId, AVG(csf.satisfaction) AS avgSat " +
            "FROM chat_session_feedback csf " +
            "JOIN chat_session cs ON cs.session_id = csf.session_id " +
            "WHERE cs.staff_id IS NOT NULL " +
            "GROUP BY cs.staff_id")
    List<Map<String, Object>> selectStaffAvgSatisfaction();

    // ─────────────────────────────────────────────────────────
    // I7 绩效实时看板：团队级聚合指标
    // ─────────────────────────────────────────────────────────

    /**
     * I7：指定时间以来的会话总数（用于「今日接待」）。
     */
    @Select("SELECT COUNT(*) FROM chat_session WHERE create_time >= #{start}")
    Long countSince(@Param("start") LocalDateTime start);

    /**
     * I7：团队平均首次响应时长(秒)，对全部已关闭会话求平均。
     * 口径与 selectStaffAvgResponseTime 一致：客户首条消息 → 客服首条消息的秒差。
     */
    @Select("SELECT AVG(TIMESTAMPDIFF(SECOND, t.firstCust, t.firstStaff)) AS avgResp " +
            "FROM (" +
            "  SELECT cs.staff_id AS staff_id, " +
            "    (SELECT MIN(m.create_time) FROM chat_message m WHERE m.session_id = cs.session_id AND m.sender_type='customer') AS firstCust, " +
            "    (SELECT MIN(m.create_time) FROM chat_message m WHERE m.session_id = cs.session_id AND m.sender_type='staff') AS firstStaff " +
            "  FROM chat_session cs WHERE cs.staff_id IS NOT NULL AND cs.status='closed'" +
            ") t " +
            "WHERE t.firstCust IS NOT NULL AND t.firstStaff IS NOT NULL AND t.firstStaff >= t.firstCust")
    Double selectTeamAvgResponseTime();

    /**
     * I7：团队平均满意度评分(0-5)，跨全部反馈求平均。
     */
    @Select("SELECT AVG(csf.satisfaction) AS avgSat " +
            "FROM chat_session_feedback csf " +
            "JOIN chat_session cs ON cs.session_id = csf.session_id")
    Double selectTeamAvgSatisfaction();

    /**
     * I7：每客服接待会话数（用于看板排行榜）。
     */
    @Select("SELECT staff_id AS staffId, MAX(staff_name) AS staffName, COUNT(*) AS sessionCount " +
            "FROM chat_session WHERE staff_id IS NOT NULL GROUP BY staff_id")
    List<Map<String, Object>> selectStaffSessionCount();
}