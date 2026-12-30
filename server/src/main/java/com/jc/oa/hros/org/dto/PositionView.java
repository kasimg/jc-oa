package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.jc.oa.common.config.MillisSerializer;
import java.time.LocalDate;
import java.util.List;

/**
 * 岗位行视图 (GET /api/org/positions 分页行; 写端点回读同形)。
 * 键名对齐原站 job_title/info + paged_list 行全集 (§7.3): 全字段 + 在职统计列 + 维名;
 * sortText 按 id 现算 ("9999"+8 位, 原站建档自增形态), addDt 毫秒。
 * 末段 code/categoryId/categoryName/description/jobLevelId/onDutyCount 是旧 web 契约别名,
 * 只为不改前端而保留 (真值列已改名, 见 V131 头注)。
 */
public record PositionView(
        Long id,
        String name,
        String jobTitleNumber,
        String alias,
        Long jobTitleGroupId,
        String jobTitleGroupFullname,
        Long departmentId,
        String departmentName,
        String duty,
        String educationRequirement,
        String jobTitleRequirement,
        Boolean isManagement,
        Boolean isKeyRole,
        Boolean isDeveloper,
        Integer status,
        LocalDate openDate,
        LocalDate closeDate,
        String closeReason,
        Long defaultJobLevelId,
        Long jobLevelTopId,
        Long jobLevelFloorId,
        String parentJobTitleText,
        String childrenJobTitleText,
        String remark,
        String sortText,
        @JsonSerialize(using = MillisSerializer.class) Long addDt,
        int currentEmpCount,
        int fullEmpCount,
        int onleaveEmpCount,
        int departingEmpCount,
        int intentEmpCount,
        int subEmpCount,
        List<Long> depSet,
        // ==== 旧 web 契约别名 (与上方真值同源) ====
        String code,
        Long categoryId,
        String categoryName,
        String description,
        Long jobLevelId,
        Integer onDutyCount,
        // ==== 刀2 岗位对应角色回显 (2026-11-01; 未映射 = 空串) ====
        String postRoleName) {
}
