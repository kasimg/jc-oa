package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/department/merge 请求体。
 * 键名照 §7.1 前端 chunk 实证 {src_id,dest_id}; 语义 = 只迁源部门在编员工到目标部门,
 * 源部门原地保留启用、不留合并痕迹 (原站实测, 与岗位/职务合并「源消失」相反)。
 */
public record DepartmentMergeRequest(
        @NotBlank(message = "源部门 id 为必填") String srcId,
        @NotBlank(message = "目标部门 id 为必填") String destId) {
}
