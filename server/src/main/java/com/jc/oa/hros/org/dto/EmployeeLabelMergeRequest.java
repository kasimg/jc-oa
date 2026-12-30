package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/employee-label/to-one 请求体 (原站 employee_label_to_one {old_label,new_label})。
 * 两端都是标签 id; 旧标签对外消失, 员工侧打标迁移留到人事刀 (见写服务注释)。
 */
public record EmployeeLabelMergeRequest(
        @NotBlank(message = "源标签为必填") String oldLabel,
        @NotBlank(message = "目标标签为必填") String newLabel) {
}
