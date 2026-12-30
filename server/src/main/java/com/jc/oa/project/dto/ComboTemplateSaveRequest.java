package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /api/project/comboTemplateSave 请求体 (id 空 = 新建; factorCodes 引用因子池 code)。 */
public record ComboTemplateSaveRequest(String id,
        @NotBlank(message = "模板名称为必填") @Size(max = 100, message = "模板名称过长") String name,
        List<String> factorCodes, Integer sortNo) {
}
