package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.attendance.service.AttendanceConfidentialZoneQuery;
import java.util.Collection;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 保密区员工判定 payroll 薄适配 (迟到累计计次刀): 部门子树分类单源委托 PayrollZoneService。 */
@Service
@RequiredArgsConstructor
public class PayrollAttendanceConfidentialQuery implements AttendanceConfidentialZoneQuery {

    private final PayrollZoneService zoneService;

    @Override
    public Set<Long> confidentialEmployeeIds(Collection<Long> employeeIds) {
        return zoneService.confidentialEmployeeIds(employeeIds);
    }
}