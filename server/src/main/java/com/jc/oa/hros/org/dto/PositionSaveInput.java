package com.jc.oa.hros.org.dto;

import java.time.LocalDate;

/**
 * 岗位写入字段解析结果 (写服务校验/合并后交给 factory 造行)。
 * status/closeDate/closeReason 由写服务按当前行带入: 编辑不清停用周期,
 * 生命周期字段只由 disable/re-enable 改写。
 */
public record PositionSaveInput(
        String name,
        String jobTitleNumber,
        String alias,
        Long jobTitleGroupId,
        Long departmentId,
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
        Integer onDutyCount) {
}
