package com.smart.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.ai.entity.KnowledgeVersion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 知识条目版本历史 Mapper
 */
@Mapper
public interface KnowledgeVersionMapper extends BaseMapper<KnowledgeVersion> {
}
