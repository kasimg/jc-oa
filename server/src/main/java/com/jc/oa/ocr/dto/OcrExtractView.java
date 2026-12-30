package com.jc.oa.ocr.dto;

import java.util.List;
import java.util.Map;

/**
 * 识别结果: fields = 声明字段键 → 清洗后的建议值 (只含有值的键, 键名 = 各域表单字段名, 前端零映射回填);
 * missing = 声明了但没识别到的键 (前端 toast 提示手填)。识别只出建议值, 落库走各域既有写链 (人工确认)。
 */
public record OcrExtractView(String type, Map<String, String> fields, List<String> missing) {
}
