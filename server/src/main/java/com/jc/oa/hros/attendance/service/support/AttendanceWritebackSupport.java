package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤回写 handler 共用支撑 (2026-11-03 表单回写策略化刀): 原 {@code AttendanceApprovalWriteBackNotifier}
 * 拆 {@code Attendance*Handler} 后 sys_user→员工桥接收此处单源, ext 取值静态件随迁
 * (补卡/调班/销假 handler 共用)。V222 统一结算刀摘回写自动重算: 共用重算口退役,
 * 日结重算只由人事手动入口 / 三关口兜底 (员工确认/月报重算/封账) / 打卡模拟驱动。
 * 数据域清欠期② K 型收编后桥接读经 {@link AttendanceEmployeeSource} (人事离职口径窗口合并源)。
 */
@Component
@RequiredArgsConstructor
public class AttendanceWritebackSupport {

    private final AttendanceEmployeeSource employeeSource;

    /** sys_user → 员工 id 桥接 (缺失 null; 申请人都是 sys_user 维度) */
    public Long employeeIdOf(Long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeRow row =
                sysUserId == null ? null : employeeSource.findBySysUserId(sysUserId);
        return row == null ? null : row.employeeId();
    }

    /** ext 取值 trim (null → 空串; 补卡/调班共用) */
    public static String textOf(Object raw) {
        return raw == null ? OaConstants.EMPTY : OaTexts.trim(String.valueOf(raw));
    }

    /** ext 取值 Long (null/脏值 → null, 调班/销假共用) */
    public static Long parseLong(Object raw) {
        return raw == null ? null : OaTexts.longOr(String.valueOf(raw), null);
    }

    /** ext 取值 Integer (null/脏值 → null, 补卡共用) */
    public static Integer intOf(Object raw) {
        return raw == null ? null : OaTexts.intOr(String.valueOf(raw), null);
    }
}
