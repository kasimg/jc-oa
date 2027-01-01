package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤组薪资配置保存闸 (V291 合组刀, 红线 I-24 多行规则外置):
 * 绑定考勤组须未删存在 (PayrollAttendanceRefMapper 只读投影, SAL-1026);
 * 挂载模板须未删存在 (SAL-1022, 词面照旧)。
 */
@Component
@RequiredArgsConstructor
public class PayrollGroupSaveValidator {

    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollQueryService queryService;
    private final PayrollZoneValidator zoneValidator;

    /** 绑定考勤组未删存在 (SAL-1026); id 数字闸已在 PayrollFactory; 自动判区须等于当前区且非混合 (SAL-1139/1140) */
    public void assertAttendanceGroupExists(Long attGroupId) {
        if (attendanceRefMapper.findAttGroupId(attGroupId) == null) {
            throw PayrollErrorCode.ATT_GROUP_NOT_FOUND.of(OaTexts.text(attGroupId));
        }
        zoneValidator.assertAttendanceGroupInCurrentZone(attGroupId);
        if (PayrollZoneHolder.current() == com.jc.oa.hros.payroll.enums.PayrollZoneEnum.NORMAL
                && Integer.valueOf(2).equals(attendanceRefMapper.attGroupType(attGroupId))) {
            throw PayrollErrorCode.SCHEDULED_GROUP_CONFIDENTIAL_ONLY.of(
                    OaTexts.text(zoneValidator.attGroupDisplayName(attGroupId)));
        }
    }

    /** 挂载模板存在且未删 (SAL-1022; 数字闸已在 PayrollFactory) */
    public void assertTemplateUsable(Long templateId) {
        if (queryService.findTemplateOrNull(templateId) == null) {
            throw PayrollErrorCode.GROUP_TEMPLATE_UNAVAILABLE.of(OaTexts.text(templateId));
        }
    }
}
