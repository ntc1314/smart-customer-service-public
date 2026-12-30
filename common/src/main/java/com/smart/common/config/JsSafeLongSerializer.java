package com.smart.common.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;

/**
 * Long 的 JSON 序列化器：仅当数值超出 JavaScript 安全整数范围时输出字符串，否则输出数字。
 *
 * <p><b>为什么需要它（代码评审报告 建议-8）：</b>项目使用雪花算法生成 19 位主键（约 1.9e18），
 * 超出 JS {@code Number.MAX_SAFE_INTEGER}（2^53-1 = 9007199254740991），若按数值下发前端会丢精度，
 * 因此必须转字符串；但"所有 Long 一律转字符串"会把分页的 current/size/total/pages、
 * 绩效统计数等小数值也变成字符串，导致前端不得不使用宽松比较（{@code ==} 而非 {@code ===}）。</p>
 *
 * <p>按<b>数值大小</b>而非<b>类型</b>区分，可以同时满足两种语义：
 * 雪花 ID 仍是字符串（精度安全），分页与统计数值恢复为数字（类型正确）。</p>
 */
public class JsSafeLongSerializer extends JsonSerializer<Long> {

    /** JavaScript Number 安全整数上限：2^53 - 1 */
    private static final long MAX_SAFE_INTEGER = 9007199254740991L;

    @Override
    public void serialize(Long value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        if (value > MAX_SAFE_INTEGER || value < -MAX_SAFE_INTEGER) {
            // 超出 JS 安全整数范围：必须用字符串承载，避免前端精度丢失
            gen.writeString(value.toString());
        } else {
            gen.writeNumber(value);
        }
    }
}
