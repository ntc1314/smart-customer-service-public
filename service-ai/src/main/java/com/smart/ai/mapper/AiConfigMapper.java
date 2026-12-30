package com.smart.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.ai.entity.AiConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 运行时配置 Mapper
 */
@Mapper
public interface AiConfigMapper extends BaseMapper<AiConfig> {
}
