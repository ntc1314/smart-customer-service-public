package com.smart.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.chat.entity.ChatMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 聊天消息 Mapper
 */
@Mapper
public interface ChatMessageMapper extends BaseMapper<ChatMessage> {

    /**
     * 把会话中「对阅读者而言的对方消息」批量置为已读。
     *
     * <p>幂等性由 SQL 保证：{@code read_status = 0} 作为更新条件，重复调用第二次影响行数为 0，
     * 因此不会重复写入、也不会因并发重复触发已读回执广播。
     * {@code sender_type <> readerRole} 保证只标记对方消息，绝不把阅读者自己发的消息标成已读
     * （否则「我刚发出去的消息」会立刻显示已读）。
     *
     * @param sessionId  会话ID
     * @param readerRole 阅读者角色，已归一化为 customer / staff
     * @return 本次实际被标记的条数（0 表示没有未读消息）
     */
    @Update("UPDATE chat_message SET read_status = 1, read_time = NOW() "
            + "WHERE session_id = #{sessionId} AND read_status = 0 AND sender_type != #{readerRole}")
    int markSessionRead(@Param("sessionId") String sessionId, @Param("readerRole") String readerRole);

    /**
     * 统计某会话对指定阅读者的未读消息数。
     *
     * @param sessionId  会话ID
     * @param readerRole 阅读者角色，已归一化为 customer / staff
     */
    @Select("SELECT COUNT(*) FROM chat_message "
            + "WHERE session_id = #{sessionId} AND read_status = 0 AND sender_type != #{readerRole}")
    long countUnread(@Param("sessionId") String sessionId, @Param("readerRole") String readerRole);

    /**
     * 批量统计多个会话的未读数，避免会话列表逐条查询造成 N+1。
     * 返回行：{@code sessionId}、{@code unread}；无未读的会话不会出现在结果中，调用方按 0 兜底。
     *
     * <p>比较运算符统一用 {@code !=} 而非 {@code <>}：本语句包裹在 {@code <script>} 中会被 MyBatis
     * 按 XML 解析，{@code <>} 必须写成 {@code &lt;&gt;} 才合法，用 {@code !=} 可彻底避免该转义坑。
     */
    @Select("<script>"
            + "SELECT session_id AS sessionId, COUNT(*) AS unread FROM chat_message "
            + "WHERE read_status = 0 AND sender_type != #{readerRole} "
            + "AND session_id IN "
            + "<foreach collection='sessionIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach> "
            + "GROUP BY session_id"
            + "</script>")
    List<Map<String, Object>> countUnreadBySessions(@Param("sessionIds") Collection<String> sessionIds,
                                                   @Param("readerRole") String readerRole);
}
