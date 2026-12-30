package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 打卡组闸外置 (2026-11-05 F-D7): 管理补录口「未分组拒打卡」(口述规则收编;
 * 补卡审批回写与自助/App 口维持「先打卡后挂组」现状不动)。无组无班次锚, 补录只产脏流水。
 */
@Component
@RequiredArgsConstructor
public class AttendancePunchGroupValidator {

    private final AttendanceQueryService queryService;

    /** 无组即拒 ATT-1090 (人名带进拒因); 挂组放行 */
    public void requireGrouped(Long employeeId, String empName) {
        if (queryService.memberOfEmployee(employeeId) == null) {
            throw AttendanceErrorCode.PUNCH_NO_GROUP.of(empName);
        }
    }
}
