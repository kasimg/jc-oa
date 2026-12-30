package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/payroll/template/save 请求体 (新增/编辑工资表模板)。
 * id 空 = 新增; itemIds = 工资项目 id 字符串有序数组 (列定义; 去重保序落 JSONB,
 * 非数字/已删项目 SAL-1013; 停用项目允许快照引用 —— 同渠道快照口径〔自研定案〕)。
 */
public record PayrollTemplateSaveRequest(
        String id,
        @NotBlank(message = "模板名称为必填") @Size(max = 50, message = "模板名称过长") String name,
        @NotEmpty(message = "工资项目列表为必填") List<String> itemIds) {
}
