package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/department/leader 与 /branch-leader 请求体。
 * empId 空串 = 卸任 (§7.1 实测 leader/update、branch_leader/update 均传空串卸任);
 * 负责人姓名由服务端按员工档案快照回填, 不信前端文本。
 */
public record DepartmentLeaderRequest(
        @NotBlank(message = "部门 id 为必填") String id,
        String empId) {
}
