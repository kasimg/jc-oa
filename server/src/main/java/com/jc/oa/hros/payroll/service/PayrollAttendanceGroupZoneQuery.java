package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.attendance.service.AttendanceGroupZoneQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤判区窄咨询的 payroll 薄适配 (attendance 定义端口 AttendanceGroupZoneQuery):
 * 复用薪酬区判定单源 {@link PayrollZoneService#zoneOfGroup} (镇江保密区部门子树 = CONFIDENTIAL)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PayrollAttendanceGroupZoneQuery implements AttendanceGroupZoneQuery {

    private final PayrollZoneService zoneService;

    @Override
    public boolean isConfidentialGroup(Long attendanceGroupId) {
        return attendanceGroupId != null && zoneService.zoneOfGroup(attendanceGroupId)
                == PayrollZoneService.AttendanceGroupZone.CONFIDENTIAL;
    }
}