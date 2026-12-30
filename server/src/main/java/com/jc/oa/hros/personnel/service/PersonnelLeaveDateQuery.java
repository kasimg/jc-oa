package com.jc.oa.hros.personnel.service;

import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事离职口径只读窗口 (数据域清欠期② K 型收编, 2026-11-07): 「已确认离职单最早最后工作日」
 * (min(leave_date), 过滤 = deleted = false and confirm_status = 1) 是人事口径, SQL 单源在
 * PersonnelLeaveMapper, 本窗口只暴露两个读法。原考勤侧 AttendanceEmployeeRefMapper 的
 * 相关子查询随迁; 消费方 = 考勤域 AttendanceEmployeeSource (FACADE_ALLOWLIST 包3 段登记)。
 * 批量读出参 = 窗口内嵌具名 record 行 (读出参禁 Map, 消费方自拼); 只读, 禁写。
 */
@Service
@RequiredArgsConstructor
public class PersonnelLeaveDateQuery {

    /** 已确认离职日行 (员工 id × 最早最后工作日; 无已确认单不在结果集) */
    public record LastWorkDayRow(long employeeId, LocalDate leaveDate) {
    }

    private final PersonnelLeaveMapper leaveMapper;

    /** 全部员工已确认离职最早最后工作日 (在职区间截断/配给在职闸的消费源) */
    @Transactional(readOnly = true)
    public List<LastWorkDayRow> confirmedLastWorkDays() {
        return leaveMapper.confirmedLastWorkDayRows().stream()
                .map(r -> new LastWorkDayRow(r.employeeId(), r.leaveDate()))
                .toList();
    }

    /** 单员工已确认离职最早最后工作日 (可空语义: 无已确认单 = null, 与原投影子查询同) */
    @Transactional(readOnly = true)
    public LocalDate confirmedLastWorkDayOf(long employeeId) {
        return leaveMapper.confirmedLastWorkDayOf(employeeId);
    }
}
