package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateCleanupRequest;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 打卡模拟校验器 (V218, 红线 I24): 模拟刀的多行规则闸外置本组件, service 只留取行 + 委托校验 + 业务动作。
 */
@Component
@RequiredArgsConstructor
public class AttendanceSimulateValidator {

    private final AttendanceFactory factory;

    /** 清理范围解析结果 (employeeId 空 = 全库语义; from/to 恒成对, 缺省互折单日语义) */
    public record CleanupScope(Long employeeId, LocalDate from, LocalDate to, boolean all) {
    }

    /** 模拟卡类型闸 (同 Factory.punch 值域 1/2; 预演不落库也同口径, ATT-1021) */
    public void checkPunchType(Integer punchType) {
        boolean known = punchType != null && (punchType == AttendancePunchTypeEnum.ON_DUTY.code()
                || punchType == AttendancePunchTypeEnum.OFF_DUTY.code());
        if (!known) {
            throw AttendanceErrorCode.PUNCH_TYPE_INVALID.of(punchType);
        }
    }

    /**
     * 清理范围闸: 日期解析 + 起止顺序 (ATT-1031) + 员工 id 解析 (ATT-1093) + 全库显式确认 (ATT-1092)。
     * 跨度不限 —— 清理后重算走审批回写口 recalcForWriteBack (本就无 92 天闸, 只按未封账段)。
     */
    public CleanupScope checkCleanupScope(AttendanceSimulateCleanupRequest req) {
        boolean hasEmployee = OaTexts.hasText(req.employeeId());
        Long employeeId = hasEmployee ? OrgIdUtils.parseOrNull(req.employeeId()) : null;
        if (hasEmployee && employeeId == null) {
            throw AttendanceErrorCode.SIMULATE_CLEANUP_EMPLOYEE_INVALID.of(req.employeeId());
        }
        LocalDate from = OaTexts.hasText(req.from()) ? factory.requireDate(req.from()) : null;
        LocalDate to = OaTexts.hasText(req.to()) ? factory.requireDate(req.to()) : null;
        if (from != null && to != null && to.isBefore(from)) {
            throw AttendanceErrorCode.DATE_RANGE_INVALID.of(to, from);
        }
        if (from == null && to != null) {
            from = to;
        }
        if (to == null && from != null) {
            to = from;
        }
        boolean all = !hasEmployee && from == null;
        if (all && !Boolean.TRUE.equals(req.confirmAll())) {
            throw AttendanceErrorCode.SIMULATE_CLEANUP_CONFIRM_REQUIRED.of();
        }
        return new CleanupScope(employeeId, from, to, all);
    }
}
