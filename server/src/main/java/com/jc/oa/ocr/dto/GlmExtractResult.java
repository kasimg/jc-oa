package com.jc.oa.ocr.dto;

import java.util.Map;

/**
 * GLM 视觉通道回包 (choices[0].message.content 解析 + 围栏剥离后): 字段键 → 值 (值统一字符串)。
 * 具名 record 而非裸 Map —— 读出参一律具名 (ArchUnit: Map 出参绕过字段治理与脱敏)。
 */
public record GlmExtractResult(Map<String, String> fields) {
}
