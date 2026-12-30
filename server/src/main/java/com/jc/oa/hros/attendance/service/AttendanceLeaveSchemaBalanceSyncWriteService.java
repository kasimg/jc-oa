package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.util.AttendanceSchemaAssignParser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 非年假方案余额同步 (V348): 按「员工 × 假种 × 年度」对比新旧方案分配,
 * 差额补发 (发放流水) / 冲回 (调整流水, 最多扣到余额 0, 不产生负余额);
 * 删除方案冲回全部未使用部分; 调休假走分钟账 (复用 LedgerSupport 折分钟)。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class AttendanceLeaveSchemaBalanceSyncWriteService {

    private final AttendanceBalanceLedgerSupport ledger;

    /** 保存/编辑后同步余额差集 (调用前已取旧快照, 避免原地修改丢旧值) */
    public void sync(Snapshot old, Snapshot now) {
        Set<AllocKey> keys = new LinkedHashSet<>(old.allocations.keySet());
        keys.addAll(now.allocations.keySet());
        for (AllocKey key : keys) {
            BigDecimal oldDays = old.allocations.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal newDays = now.allocations.getOrDefault(key, BigDecimal.ZERO);
            if (newDays.compareTo(oldDays) > 0) {
                grant(key, newDays.subtract(oldDays), grantRemark(now));
            } else if (newDays.compareTo(oldDays) < 0) {
                revoke(key, oldDays.subtract(newDays), revokeRemark(old));
            }
        }
    }

    /** 删除方案: 冲回该方案所有员工 × 年度的未使用余额 */
    public void revokeAll(AttendanceLeaveSchemaEntity schema) {
        Snapshot snapshot = snapshotOf(schema);
        for (Map.Entry<AllocKey, BigDecimal> entry : snapshot.allocations.entrySet()) {
            revoke(entry.getKey(), entry.getValue(), revokeRemark(snapshot));
        }
    }

    /** 实体 → 分配快照 (年假 / 空分配 = 空映射; 0 天年度不落账) */
    Snapshot snapshotOf(AttendanceLeaveSchemaEntity schema) {
        if (schema == null) {
            return new Snapshot("", "", "", Map.of());
        }
        String name = OaTexts.text(schema.getName());
        String start = dateText(schema.getStartDate());
        String end = dateText(schema.getEndDate());
        if (Integer.valueOf(AttendanceLeaveTypeEnum.ANNUAL.code()).equals(schema.getLeaveType())) {
            return new Snapshot(name, start, end, Map.of());
        }
        Map<AllocKey, BigDecimal> allocations = allocationsOf(schema);
        return new Snapshot(name, start, end, allocations);
    }

    private Map<AllocKey, BigDecimal> allocationsOf(AttendanceLeaveSchemaEntity schema) {
        Integer leaveType = schema.getLeaveType();
        List<Long> employees = AttendanceSchemaAssignParser.parseEmployeeIds(schema.getEmployeeIds());
        List<AttendanceLeaveSchemaView.YearDays> yearDays =
                AttendanceSchemaAssignParser.parseYearDays(schema.getYearDays());
        Map<AllocKey, BigDecimal> out = new LinkedHashMap<>();
        for (Long employeeId : employees) {
            for (AttendanceLeaveSchemaView.YearDays day : yearDays) {
                if (day.days() != null && day.days().signum() > 0) {
                    out.put(new AllocKey(employeeId, leaveType, day.year()), day.days());
                }
            }
        }
        return out;
    }

    private void grant(AllocKey key, BigDecimal days, String remark) {
        ledger.ensureBalanceRow(key.employeeId(), key.leaveType(), key.year());
        if (isCompensatory(key.leaveType())) {
            int minutes = ledger.minutesOfDays(key.employeeId(), days);
            if (minutes > 0) {
                ledger.appendLog(key.employeeId(), key.leaveType(), key.year(),
                        AttendanceConstants.BALANCE_GRANT, BigDecimal.ZERO, null, null, remark, minutes, null);
            }
            return;
        }
        BigDecimal after = ledger.balanceAfter(key.employeeId(), key.leaveType(), key.year()).add(days);
        ledger.appendLog(key.employeeId(), key.leaveType(), key.year(), AttendanceConstants.BALANCE_GRANT,
                days, after, null, remark, 0, null);
    }

    private void revoke(AllocKey key, BigDecimal days, String remark) {
        if (isCompensatory(key.leaveType())) {
            revokeCompensatory(key, days, remark);
            return;
        }
        BigDecimal remaining = ledger.balanceAfter(key.employeeId(), key.leaveType(), key.year());
        BigDecimal revoke = days.min(remaining.max(BigDecimal.ZERO));
        if (revoke.signum() <= 0) {
            return;
        }
        ledger.appendLog(key.employeeId(), key.leaveType(), key.year(), AttendanceConstants.BALANCE_ADJUST,
                revoke.negate(), remaining.subtract(revoke), null, remark, 0, null);
    }

    private void revokeCompensatory(AllocKey key, BigDecimal days, String remark) {
        int remaining = ledger.compensatoryMinutesOf(key.employeeId(), key.year());
        int requested = ledger.minutesOfDays(key.employeeId(), days);
        int revoke = Math.min(Math.max(remaining, 0), requested);
        if (revoke <= 0) {
            return;
        }
        ledger.appendLog(key.employeeId(), key.leaveType(), key.year(), AttendanceConstants.BALANCE_ADJUST,
                BigDecimal.ZERO, null, null, remark, -revoke, null);
    }

    private static boolean isCompensatory(Integer leaveType) {
        return Integer.valueOf(AttendanceLeaveTypeEnum.COMPENSATORY.code()).equals(leaveType);
    }

    private static String grantRemark(Snapshot snapshot) {
        return String.format(AttendanceLeaveSchemaConstants.REMARK_SCHEME_GRANT, snapshot.name,
                snapshot.startDate, snapshot.endDate);
    }

    private static String revokeRemark(Snapshot snapshot) {
        return String.format(AttendanceLeaveSchemaConstants.REMARK_SCHEME_REVOKE, snapshot.name,
                snapshot.startDate, snapshot.endDate);
    }

    private static String dateText(LocalDate date) {
        return date == null ? "" : date.format(OaTime.DATE);
    }

    /** 分配键 (员工 × 假种 × 年度) */
    record AllocKey(Long employeeId, Integer leaveType, Integer year) {
    }

    /** 方案分配快照 (名称/起止日期用于流水备注; 字段包级可见, 不暴露 Map 访问器) */
    static final class Snapshot {
        final String name;
        final String startDate;
        final String endDate;
        final Map<AllocKey, BigDecimal> allocations;

        Snapshot(String name, String startDate, String endDate,
                Map<AllocKey, BigDecimal> allocations) {
            this.name = name;
            this.startDate = startDate;
            this.endDate = endDate;
            this.allocations = allocations;
        }
    }
}