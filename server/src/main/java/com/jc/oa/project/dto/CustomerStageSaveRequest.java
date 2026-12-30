package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /api/project/customerStageSave 请求体 (id 空 = 新建; stages = 执行环节集合, 引用 acceptStage 字典值)。 */
public record CustomerStageSaveRequest(String id,
        @NotBlank(message = "客户环节名称为必填") @Size(max = 200, message = "客户环节名称过长") String name,
        List<String> stages, Integer sortNo) {
}
