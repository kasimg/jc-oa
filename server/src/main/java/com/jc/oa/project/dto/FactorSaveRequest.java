package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/project/factorSave 请求体 (id 空 = 新建; code 稳定标识不可改; dictType = 值域字典 code)。 */
public record FactorSaveRequest(String id,
        @NotBlank(message = "因子标识为必填") @Size(max = 64, message = "因子标识过长") String code,
        @NotBlank(message = "因子文案为必填") @Size(max = 100, message = "因子文案过长") String label,
        @NotBlank(message = "因子值域字典为必填") @Size(max = 64, message = "因子值域字典过长") String dictType,
        String semantic, Integer sortNo, Boolean active) {
}
