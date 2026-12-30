package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 仅备案直录附件输入项。
 */
public record BaseExpenseAttachmentInput(
        String id,
        @NotBlank(message = "附件文件名不能为空") String name,
        Long size,
        String type,
        String path) {
}
