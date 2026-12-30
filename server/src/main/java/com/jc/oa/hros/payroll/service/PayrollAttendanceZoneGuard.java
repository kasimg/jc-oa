package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.attendance.service.AttendanceMemberZoneGuard;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 考勤组薪酬区混组闸 payroll 薄适配 (V333): 最终成员集按部门子树判区, 混合 → ATT-1117。
 */
@Service
@RequiredArgsConstructor
public class PayrollAttendanceZoneGuard implements AttendanceMemberZoneGuard {

    private final PayrollZoneValidator zoneValidator;

    @Override
    public void assertNotMixed(Collection<Long> employeeIds) {
        zoneValidator.assertNotMixed(employeeIds);
    }
}