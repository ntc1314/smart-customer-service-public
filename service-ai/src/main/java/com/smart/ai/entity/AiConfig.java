package com.smart.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 运行时配置项。
 *
 * 与大模型接入相关、需要在"AI 设置"页运行时修改的配置。
 * value 为空串表示未覆盖，回退到 {@code LlmProperties}（环境变量）。
 */
@Data
@TableName("ai_config")
public class AiConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 配置键，与 LlmProperties 的 llm.* 前缀对应 */
    private String configKey;

    /** 配置值，空串表示回退到环境变量 */
    private String configValue;

    private String description;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
