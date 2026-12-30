package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyAggregateQueryService.AggregateRow;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyScopeQuery.ScopeMember;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlySealSupport;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 整组封账/解封规则闸 (V292 方案 v2 第二刀 D10/D11/D13; 红线 I-24 多行规则外置):
 * ① 封账前置 = 月份已结束 (调用方) + 在册口径人人有月报行 + 在职全已确认 + 当月离职者
 *    「全零月报且当年调休余额 0」豁免确认、否则须已确认 + 干跑聚合与库内 11 列 digest 一致
 *    (有改判者跳过比对); 失败一律点名。
 * ② 封账行状态 = 已封账不可重复封 / 未封账不可解封; 解封理由必填; 对应组当月计薪已封账拒解封。
 * 干跑口径: {@link AttendanceMonthlyAggregateQueryService} 与重算落库同聚合规则, 只比不写。
 */
@Component
@RequiredArgsConstructor
public class AttendanceGroupMonthSealValidator {

    private final AttendanceGroupMonthQueryService groupMonthQueryService;
    private final AttendanceMonthlyScopeQuery scopeQuery;
    private final AttendanceMonthlyAggregateQueryService aggregateQueryService;
    private final AttendanceMonthlyWriteService monthlyWriteService;
    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceArchiveValidator archiveValidator;
    private final AttendancePayrollDetachQuery payrollDetachQuery;

    /** 封账前置全闸通过 → 返回在册口径成员 id 列表 (封账动作据此定格快照与折钱) */
    public List<Long> assertSealable(AttendanceGroupEntity group, int statYear, int statMonth) {
        AttendanceGroupMonthEntity existing = groupMonthQueryService.findOrNull(
                group.getId(), statYear, statMonth);
        if (existing != null && Boolean.TRUE.equals(existing.getSealed())) {
            throw AttendanceErrorCode.GROUP_MONTH_ALREADY_SEALED.of(group.getName(), statYear, statMonth);
        }
        List<ScopeMember> members = scopeQuery.membersInScope(group.getId(),
                YearMonth.of(statYear, statMonth));
        if (members.isEmpty()) {
            return List.of();
        }
        Map<Long, AttendanceMonthlyEntity> monthlies = monthlyRows(members, statYear, statMonth);
        requireAllHaveMonthly(members, monthlies);
        requireOnDutyConfirmed(members, monthlies);
        requireResignedSettled(members, monthlies, statYear);
        requireDryRunMatched(members, monthlies, statYear, statMonth);
        return members.stream().map(ScopeMember::employeeId).toList();
    }

    /** 解封闸: 已封账行 + 理由必填 (ATT-1086) + 计薪未封账; 返回去空白后理由 */
    public String assertUnsealable(AttendanceGroupMonthEntity row, String groupName,
            int statYear, int statMonth, String remark) {
        if (row == null || !Boolean.TRUE.equals(row.getSealed())) {
            throw AttendanceErrorCode.GROUP_MONTH_NOT_SEALED.of(groupName, statYear, statMonth);
        }
        String reason = archiveValidator.requireRemark(remark);
        if (payrollDetachQuery.payrollSealed(row.getGroupId(), statYear, statMonth)) {
            throw AttendanceErrorCode.PAYROLL_MONTH_SEALED.of(groupName, statYear, statMonth);
        }
        return reason;
    }

    private Map<Long, AttendanceMonthlyEntity> monthlyRows(List<ScopeMember> members,
            int statYear, int statMonth) {
        Map<Long, AttendanceMonthlyEntity> rows = new LinkedHashMap<>();
        for (ScopeMember member : members) {
            AttendanceMonthlyEntity row = monthlyWriteService.findRow(member.employeeId(),
                    statYear, statMonth);
            if (row != null) {
                rows.put(member.employeeId(), row);
            }
        }
        return rows;
    }

    /** 前置①: 在册口径人人有月报行 (缺失点名) */
    private void requireAllHaveMonthly(List<ScopeMember> members,
            Map<Long, AttendanceMonthlyEntity> monthlies) {
        List<String> missing = members.stream()
                .filter(member -> !monthlies.containsKey(member.employeeId()))
                .map(ScopeMember::employeeName)
                .toList();
        if (!missing.isEmpty()) {
            throw AttendanceErrorCode.SEAL_MEMBER_MONTHLY_MISSING.of(names(missing));
        }
    }

    /** 前置②: 在职成员全部已确认 (未确认点名) */
    private void requireOnDutyConfirmed(List<ScopeMember> members,
            Map<Long, AttendanceMonthlyEntity> monthlies) {
        List<String> unconfirmed = members.stream()
                .filter(ScopeMember::onDuty)
                .filter(member -> unconfirmed(monthlies.get(member.employeeId())))
                .map(ScopeMember::employeeName)
                .toList();
        if (!unconfirmed.isEmpty()) {
            throw AttendanceErrorCode.SEAL_MEMBER_UNCONFIRMED.of(names(unconfirmed));
        }
    }

    /** 前置③: 当月离职者有未结清款项 (月报任一非零 或 当年调休余额>0) 时仍须已确认 */
    private void requireResignedSettled(List<ScopeMember> members,
            Map<Long, AttendanceMonthlyEntity> monthlies, int statYear) {
        List<String> unconfirmed = members.stream()
                .filter(member -> !member.onDuty())
                .filter(member -> unconfirmed(monthlies.get(member.employeeId())))
                .filter(member -> unsettled(monthlies.get(member.employeeId()),
                        member.employeeId(), statYear))
                .map(ScopeMember::employeeName)
                .toList();
        if (!unconfirmed.isEmpty()) {
            throw AttendanceErrorCode.SEAL_RESIGNED_UNCONFIRMED.of(names(unconfirmed));
        }
    }

    /** 前置④: 干跑聚合与库内 11+4 列 digest 逐人比对; 该月有改判者跳过 (改判即人工终值) */
    private void requireDryRunMatched(List<ScopeMember> members,
            Map<Long, AttendanceMonthlyEntity> monthlies, int statYear, int statMonth) {
        Map<Long, AggregateRow> aggregates = aggregateQueryService.aggregates(
                        members.stream().map(ScopeMember::employeeId).toList(), statYear, statMonth)
                .stream().collect(Collectors.toMap(AggregateRow::employeeId, row -> row, (a, b) -> a));
        List<String> mismatched = new ArrayList<>();
        for (ScopeMember member : members) {
            if (archiveValidator.adjustCount(member.employeeId(), statYear, statMonth) > 0) {
                continue;
            }
            int remaining = adjustService.remainingMinutes(member.employeeId(), statYear);
            String expected = AttendanceMonthlySealSupport.digest(
                    aggregates.get(member.employeeId()).monthly(), remaining);
            String stored = AttendanceMonthlySealSupport.digest(
                    monthlies.get(member.employeeId()), remaining);
            if (!expected.equals(stored)) {
                mismatched.add(member.employeeName());
            }
        }
        if (!mismatched.isEmpty()) {
            throw AttendanceErrorCode.SEAL_DRY_RUN_MISMATCH.of(names(mismatched));
        }
    }

    private boolean unsettled(AttendanceMonthlyEntity monthly, Long employeeId, int statYear) {
        return AttendanceMonthlySealSupport.hasNonZeroValues(monthly)
                || adjustService.remainingMinutes(employeeId, statYear) > 0;
    }

    private static boolean unconfirmed(AttendanceMonthlyEntity monthly) {
        return monthly.getConfirmStatus() == null
                || monthly.getConfirmStatus() != AttendanceConstants.CONFIRM_CONFIRMED;
    }

    private static String names(List<String> values) {
        return String.join(AttendanceConstants.NAME_SEPARATOR, values);
    }
}