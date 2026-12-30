package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/department/open 请求体 (回收站逐一还原, 原站无整树一键恢复)。
 * name 必填且须与停用前一致 (任务书口径; 原站「还原可改名」不复刻);
 * openDate 必填 (§7.1 open 必填 id+name+open_date)。
 */
public record DepartmentOpenRequest(
        @NotBlank(message = "部门 id 为必填") String id,
        @NotBlank(message = "还原时组织名称为必填") String name,
        @NotBlank(message = "启用日期为必填") String openDate) {
}
