package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 薪资配置行视图 (详情/写端点回显/员工反查共用; V291 合组刀)。
 * id = 配置行 id (hros_sal_group.id), attendanceGroupId = 绑定考勤组 id;
 * name/attendanceGroupName 同取绑定考勤组名 (缺失折空串, 同人名口径), enabled = 考勤组启用位;
 * templateName 由调用方从模板维表带入; memberCount = 绑定考勤组当前成员数 (成员列表长度)。
 */
public record PayrollGroupView(
        Long id,
        String name,
        Long attendanceGroupId,
        String attendanceGroupName,
        Integer payDay,
        Integer periodStartDay,
        Integer periodEndDay,
        Long templateId,
        String templateName,
        Boolean enabled,
        long memberCount,
        String createdAt,
        BigDecimal customDays,
        Integer formalAdjustMode,
        String formalAdjustModeText) {
}
