package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.approval.service.ApprovalLeaveFormQuery;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 入账加班分钟读编排 (V199 C2; 包C 跨域 SQL 收窄): 调休转入流水 (本域 hros_leave_balance_log,
 * change_type=5) 按 source_form_id 聚合是本域账本口径; 单据判据 (form_type=12 / status=2
 * 已批加班单) 与单据起日属审批口径 —— 单据起日行集经审批域窗口 {@link ApprovalLeaveFormQuery}
 * 取 (区间形态, 日期过滤在窗口 SQL = 原考勤聚合 join 谓词同面), 本域按单聚合后 Java 侧按
 * (员工, 起日) 合并 —— 原 join hros_approval_form 的跨域聚合 SQL 随特批行退役。
 * 两个读法语义原样 (原 AttendanceApprovalRefMapper.creditedOvertimeMinutes / Rows):
 * ① 某员工某归属日 Σminutes (日结 overtime_minutes); ② 区间内全部员工按 (员工, 起日) 行集
 * (月报 overtime_minutes 单源 + 网格加班行逐日格; 休息日加班无日结行也在内)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceOvertimeCreditQuery {

    /** 员工×归属日入账加班分钟行 (V199: 月报 overtime_minutes 与网格加班行单源) */
    public record OvertimeCreditRow(long employeeId, LocalDate workDate, long minutes) {
    }

    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final ApprovalLeaveFormQuery approvalLeaveFormQuery;

    /** 某员工某归属日已入账加班分钟 (窗口单日区间空 = 无已批加班单, 短路 0) */
    @Transactional(readOnly = true)
    public long minutesOn(long employeeId, LocalDate workDate) {
        Map<Long, LocalDate> formDates = startDatesBetween(workDate, workDate);
        if (formDates.isEmpty()) {
            return 0L;
        }
        return approvalRefMapper.creditedMinuteRowsByFormIds(List.copyOf(formDates.keySet()))
                .stream()
                .filter(r -> r.employeeId() == employeeId)
                .mapToLong(AttendanceApprovalRefMapper.FormCreditRow::minutes)
                .sum();
    }

    /** 区间内全部员工入账加班分钟按 (员工, 单据起日) 行集 (聚合行有界 = 区间已批加班单集) */
    @Transactional(readOnly = true)
    public List<OvertimeCreditRow> rowsBetween(LocalDate monthStart, LocalDate monthEnd) {
        Map<Long, LocalDate> formDates = startDatesBetween(monthStart, monthEnd);
        if (formDates.isEmpty()) {
            return List.of();
        }
        record CreditKey(long employeeId, LocalDate workDate) {
        }
        Map<CreditKey, Long> merged = new LinkedHashMap<>();
        for (AttendanceApprovalRefMapper.FormCreditRow row : approvalRefMapper
                .creditedMinuteRowsByFormIds(List.copyOf(formDates.keySet()))) {
            merged.merge(new CreditKey(row.employeeId(), formDates.get(row.sourceFormId())),
                    row.minutes(), Long::sum);
        }
        return merged.entrySet().stream()
                .map(e -> new OvertimeCreditRow(e.getKey().employeeId(),
                        e.getKey().workDate(), e.getValue()))
                .toList();
    }

    /** 窗口起日行集 → 单据 id→起日 (编排内部折叠, id 出自审批域 1:1 无碰撞) */
    private Map<Long, LocalDate> startDatesBetween(LocalDate monthStart, LocalDate monthEnd) {
        return approvalLeaveFormQuery.overtimeFormStartDatesBetween(monthStart, monthEnd)
                .stream()
                .collect(Collectors.toMap(
                        ApprovalLeaveFormQuery.OvertimeStartDateRow::formId,
                        ApprovalLeaveFormQuery.OvertimeStartDateRow::startDate));
    }
}
