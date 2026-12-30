package com.smart.staff.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface PerformanceStatsMapper {
    @Select({"<script>",
            "SELECT COUNT(*) sessionCount, COALESCE(AVG(TIMESTAMPDIFF(SECOND,cs.create_time,cs.end_time)),0) avgSessionDuration, COALESCE(AVG(f.satisfaction),0) satisfactionScore ",
            "FROM db_chat.chat_session cs LEFT JOIN db_chat.chat_session_feedback f ON f.session_id=cs.session_id ",
            "WHERE cs.status='closed' AND cs.create_time &gt;= #{startTime} AND cs.create_time &lt; #{endTime}",
            "<if test='staffId != null'> AND cs.staff_id=#{staffId}</if>",
            "</script>"})
    Map<String, Object> aggregate(@Param("staffId") Long staffId, @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
    @Select({"<script>",
            "SELECT COUNT(*) sessionCount, COALESCE(AVG(TIMESTAMPDIFF(SECOND,create_time,end_time)),0) avgSessionDuration, 0 satisfactionScore ",
            "FROM db_chat.chat_session WHERE status='closed' AND create_time &gt;= #{startTime} AND create_time &lt; #{endTime}",
            "<if test='staffId != null'> AND staff_id=#{staffId}</if>",
            "</script>"})
    Map<String, Object> aggregateSessions(@Param("staffId") Long staffId, @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
    @Select({"<script>",
            "SELECT COALESCE(AVG(TIMESTAMPDIFF(SECOND,first_customer,first_staff)),0) FROM (SELECT cs.session_id,",
            "(SELECT MIN(m1.create_time) FROM db_chat.chat_message m1 WHERE m1.session_id=cs.session_id AND m1.sender_type='customer') first_customer,",
            "(SELECT MIN(m2.create_time) FROM db_chat.chat_message m2 WHERE m2.session_id=cs.session_id AND m2.sender_type='staff' AND m2.create_time &gt;= (SELECT MIN(m3.create_time) FROM db_chat.chat_message m3 WHERE m3.session_id=cs.session_id AND m3.sender_type='customer')) first_staff ",
            "FROM db_chat.chat_session cs WHERE cs.status='closed' AND cs.create_time &gt;= #{startTime} AND cs.create_time &lt; #{endTime}",
            "<if test='staffId != null'> AND cs.staff_id=#{staffId}</if>",
            ") t</script>"})
    Double averageResponseTime(@Param("staffId") Long staffId, @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
    @Select({"<script>",
            "SELECT DATE(create_time) AS `date`, COUNT(*) AS count FROM db_chat.chat_session WHERE status='closed' AND create_time &gt;= #{startTime} AND create_time &lt; #{endTime}",
            "<if test='staffId != null'> AND staff_id=#{staffId}</if>",
            "GROUP BY DATE(create_time) ORDER BY `date`</script>"})
    List<Map<String, Object>> dailySessionTrend(@Param("staffId") Long staffId, @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
    @Select({"<script>",
            "SELECT DATE(cs.create_time) AS `date`, ROUND(AVG(f.satisfaction),2) AS score FROM db_chat.chat_session cs JOIN db_chat.chat_session_feedback f ON f.session_id=cs.session_id WHERE cs.status='closed' AND cs.create_time &gt;= #{startTime} AND cs.create_time &lt; #{endTime}",
            "<if test='staffId != null'> AND cs.staff_id=#{staffId}</if>",
            "GROUP BY DATE(cs.create_time) ORDER BY DATE(cs.create_time)</script>"})
    List<Map<String, Object>> dailySatisfactionTrend(@Param("staffId") Long staffId, @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
}
