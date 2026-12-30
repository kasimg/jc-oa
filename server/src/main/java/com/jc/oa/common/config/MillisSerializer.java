package com.jc.oa.common.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;

/**
 * 毫秒时间戳字段序列化出口: 全局 Long 约定转字符串 (防 JS 精度丢失), 但毫秒值落在
 * JS 安全整数内, 原站抓包同形字段是数字 (org.md §7.1 add_dt) —— 字段挂本序列化器即可
 * 按数字出参, 其余 Long 仍走 ToStringSerializer 不受影响。
 */
public class MillisSerializer extends JsonSerializer<Long> {

    @Override
    public void serialize(Long value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        gen.writeNumber(value);
    }
}
