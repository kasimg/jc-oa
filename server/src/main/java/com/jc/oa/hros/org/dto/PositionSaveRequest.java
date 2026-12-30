package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/position/save 请求体 (新增/编辑合一, id 空 = 新增)。
 * 新键名对齐原站 job_title/info 行全集 (§7.3): add 必填仅 name, update 必填 name;
 * 旧 web 键 code/categoryId/description/jobLevelId/onDutyCount 继续作别名接收
 * (前端不改的兼容面), 同名新键优先。更新语义: 键缺省 (null) 保留原值,
 * 空串 = 清空 (可空外键/文本), 布尔/数字 null = 不动。
 */
public record PositionSaveRequest(
        String id,
        @NotBlank(message = "岗位名称为必填") @Size(max = 100, message = "岗位名称过长") String name,
        @Size(max = 30, message = "岗位编号过长") String jobTitleNumber,
        @Size(max = 100, message = "岗位别名过长") String alias,
        String jobTitleGroupId,
        String departmentId,
        @Size(max = 500, message = "岗位职责过长") String duty,
        @Size(max = 200, message = "学历要求过长") String educationRequirement,
        @Size(max = 1000, message = "任职要求过长") String jobTitleRequirement,
        Boolean isManagement,
        Boolean isKeyRole,
        Boolean isDeveloper,
        String defaultJobLevelId,
        String jobLevelTopId,
        String jobLevelFloorId,
        @Size(max = 1000, message = "父岗文本过长") String parentJobTitleText,
        @Size(max = 1000, message = "子岗文本过长") String childrenJobTitleText,
        @Size(max = 500, message = "备注过长") String remark,
        String openDate,
        // ==== 旧 web 契约别名 (只读兼容; 新键优先) ====
        String code,
        String categoryId,
        String description,
        String jobLevelId,
        Integer onDutyCount) {
}
