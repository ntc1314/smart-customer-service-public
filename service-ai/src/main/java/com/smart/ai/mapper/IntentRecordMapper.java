package com.smart.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.ai.entity.IntentRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 意图识别记录 Mapper
 */
@Mapper
public interface IntentRecordMapper extends BaseMapper<IntentRecord> {
}