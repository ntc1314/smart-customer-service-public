package com.smart.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.chat.entity.OfflineMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 非服务时间客户留言 Mapper
 */
@Mapper
public interface OfflineMessageMapper extends BaseMapper<OfflineMessage> {
}
