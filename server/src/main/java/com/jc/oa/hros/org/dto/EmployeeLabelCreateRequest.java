package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/employee-label/add 请求体 (原站 POST employee_label {label_name})。
 * 原站传 id 不更新、当新建 (§7.6) —— 本就只有新建一口, 更新走「合并 + 新建」两步。
 */
public record EmployeeLabelCreateRequest(
        @NotBlank(message = "标签名称为必填") @Size(max = 50, message = "标签名称过长") String labelName) {
}
