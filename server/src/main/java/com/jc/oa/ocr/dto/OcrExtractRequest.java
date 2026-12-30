package com.jc.oa.ocr.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 识别请求 (通用单端点 {@code POST /api/ocr/extract} 入参):
 * type = 单据类型 (归属域 *Parser 声明的 type 值), path = 刚经 /file/upload 落盘、已挂进表单附件组的相对路径
 * (一份图两用: 既是附件又送识别, 不产生游离副本)。
 */
public record OcrExtractRequest(
        @NotBlank String type,
        @NotBlank String path) {
}
