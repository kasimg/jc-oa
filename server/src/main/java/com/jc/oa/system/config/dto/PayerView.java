package com.jc.oa.system.config.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 打款公司一行 (契约 system §2: 简称是标识符, 其余三列来自 ext_json)。
 * short 是 Java 关键字, 组件避让、JSON 键照旧。
 */
public record PayerView(
        @JsonProperty("short") String shortName,
        String full,
        String addr,
        String tel) {
}
