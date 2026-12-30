package com.smart.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.chat.entity.SessionQuality;
import org.apache.ibatis.annotations.Mapper;

/**
 * 会话质检评分 Mapper
 */
@Mapper
public interface SessionQualityMapper extends BaseMapper<SessionQuality> {
}
