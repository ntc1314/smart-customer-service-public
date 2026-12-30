package com.smart.common.log;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.pattern.CompositeConverter;

import java.util.regex.Pattern;

/**
 * 日志敏感信息脱敏转换器（Day 15-20 收尾 P1·日志脱敏）。
 *
 * <p>必须以 <b>复合转换器（CompositeConverter）</b> 形式存在：在 logback 模式中以 {@code %mask(%msg)}
 * 引用，用于包裹另一个转换器（这里是 %msg）。复合转换器要求继承 {@link CompositeConverter} 并覆写
 * {@link #transform(ILoggingEvent, String)}；若误继承 ClassicConverter，logback 在解析 %mask(...)
 * 时会抛 IncompatibleClassException 导致配置失败、应用启动崩溃。</p>
 *
 * <p>仅替换连续数字形态，不影响正常业务日志可读性；匹配不到则原样输出。</p>
 */
public class MaskSensitiveConverter extends CompositeConverter<ILoggingEvent> {

    /** 手机号(1[3-9]\d{9}) / 身份证(\d{17}[\dXx]) / 银行卡(\d{16,19})，前后非数字边界避免误伤雪花ID */
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?<!\\d)(1[3-9]\\d{9}|\\d{17}[\\dXx]|\\d{16,19})(?!\\d)");

    @Override
    protected String transform(ILoggingEvent event, String in) {
        if (in == null) {
            return "";
        }
        return SENSITIVE.matcher(in).replaceAll(m -> mask(m.group()));
    }

    private static String mask(String raw) {
        if (raw.length() <= 4) {
            return "****";
        }
        // 保留前 3 位 + 后 2 位，中间打码：138****8000 / 110101**********1234
        return raw.substring(0, 3) + "****" + raw.substring(raw.length() - 2);
    }
}
