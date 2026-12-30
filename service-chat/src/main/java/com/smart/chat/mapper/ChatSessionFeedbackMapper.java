package com.smart.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.smart.chat.entity.ChatSessionFeedback;
import com.smart.chat.entity.ChatSessionFeedbackVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ChatSessionFeedbackMapper extends BaseMapper<ChatSessionFeedback> {

    @Select("SELECT f.session_id AS sessionId, f.satisfaction, f.comment, f.create_time AS createTime, "
            + "cs.customer_name AS customerName, cs.staff_name AS staffName "
            + "FROM chat_session_feedback f "
            + "JOIN chat_session cs ON cs.session_id = f.session_id "
            + "WHERE cs.staff_id = #{staffId} "
            + "ORDER BY f.create_time DESC")
    List<ChatSessionFeedbackVO> listByStaffId(@Param("staffId") Long staffId);

    @Select("SELECT COALESCE(ROUND(AVG(f.satisfaction), 2), 0) AS avgRating, COUNT(f.id) AS count "
            + "FROM chat_session_feedback f "
            + "JOIN chat_session cs ON cs.session_id = f.session_id "
            + "WHERE cs.staff_id = #{staffId}")
    Map<String, Object> avgRatingByStaffId(@Param("staffId") Long staffId);

    @Select("SELECT f.session_id AS sessionId, f.satisfaction, f.comment, f.create_time AS createTime, "
            + "cs.customer_name AS customerName, cs.staff_name AS staffName "
            + "FROM chat_session_feedback f "
            + "JOIN chat_session cs ON cs.session_id = f.session_id "
            + "ORDER BY f.create_time DESC")
    IPage<ChatSessionFeedbackVO> pageFeedbacks(IPage<ChatSessionFeedbackVO> page);
}
