package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.attendance.service.AttendancePayrollDetachQuery;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤摘人/删组闸的 payroll 薄适配 (attendance 定义端口 AttendancePayrollDetachQuery,
 * payroll 实现; 反向形态照 AttendancePunchIntervalQuery, 保 hros 子域单向无环)。
 * 工资单口径 = hros_sal_monthly 员工×月行, status=3 已确认锁定即封账; 当月与上月都封账
 * 才视为「已结清」(任一缺失或未封账 → 摘人需确认, 方案 v2 D7)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PayrollAttendanceDetachQuery implements AttendancePayrollDetachQuery {

    private final PayrollGroupMapper groupMapper;
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollSalaryConfigReleaseWriteService releaseWriteService;

    @Override
    public List<String> unsettledEmployeeNames(Collection<Long> employeeIds, YearMonth month) {
        return PayrollZoneHolder.callCross(() -> unsettledEmployeeNamesInZone(employeeIds, month));
    }

    private List<String> unsettledEmployeeNamesInZone(Collection<Long> employeeIds, YearMonth month) {
        if (employeeIds.isEmpty()) {
            return List.of();
        }
        YearMonth previous = month.minusMonths(1);
        Map<Long, Set<YearMonth>> sealedMonths = new LinkedHashMap<>();
        for (PayrollMonthlyEntity row : monthlyRows(employeeIds, month, previous)) {
            if (PayrollMonthlyStatusEnum.LOCKED.code() == row.getStatus()) {
                sealedMonths.computeIfAbsent(row.getEmployeeId(), key -> new LinkedHashSet<>())
                        .add(YearMonth.of(row.getStatYear(), row.getStatMonth()));
            }
        }
        Map<Long, String> names = new LinkedHashMap<>();
        for (PayrollEmployeeRefMapper.EmployeeRow row : employeeRefMapper.activeEmployees()) {
            names.put(row.employeeId(), row.empName());
        }
        List<String> unsettled = new ArrayList<>();
        for (Long employeeId : employeeIds) {
            Set<YearMonth> sealed = sealedMonths.getOrDefault(employeeId, Set.of());
            if (!sealed.contains(month) || !sealed.contains(previous)) {
                unsettled.add(names.getOrDefault(employeeId, String.valueOf(employeeId)));
            }
        }
        return unsettled;
    }

    @Override
    public boolean hasSalaryOrders(Long attendanceGroupId) {
        return PayrollZoneHolder.callCross(() -> {
            List<PayrollGroupEntity> groups = groupMapper.selectList(
                    PayrollZoneSqlSupport.query(Wrappers.<PayrollGroupEntity>lambdaQuery()
                            .eq(PayrollGroupEntity::getAttGroupId, attendanceGroupId), PayrollGroupEntity::getZone));
            for (PayrollGroupEntity group : groups) {
                long count = monthlyMapper.selectCount(PayrollZoneSqlSupport.query(
                        Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getGroupId, group.getId()), PayrollMonthlyEntity::getZone));
                if (count > 0) {
                    return true;
                }
            }
            return false;
        });
    }

    @Override
    public boolean payrollSealed(Long attendanceGroupId, int statYear, int statMonth) {
        return PayrollZoneHolder.callCross(() -> payrollSealedInZone(attendanceGroupId, statYear, statMonth));
    }

    private boolean payrollSealedInZone(Long attendanceGroupId, int statYear, int statMonth) {
        List<Long> snapshot = attendanceRefMapper.snapshotEmployees(attendanceGroupId, statYear, statMonth);
        if (snapshot.isEmpty()) {
            return false;
        }
        List<PayrollGroupEntity> groups = groupMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollGroupEntity>lambdaQuery()
                        .eq(PayrollGroupEntity::getAttGroupId, attendanceGroupId), PayrollGroupEntity::getZone));
        for (PayrollGroupEntity group : groups) {
            List<PayrollMonthlyEntity> rows = monthlyMapper.selectList(PayrollZoneSqlSupport.query(
                    Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                    .eq(PayrollMonthlyEntity::getGroupId, group.getId())
                    .eq(PayrollMonthlyEntity::getStatYear, statYear)
                    .eq(PayrollMonthlyEntity::getStatMonth, statMonth)
                    .in(PayrollMonthlyEntity::getEmployeeId, snapshot), PayrollMonthlyEntity::getZone));
            if (!rows.isEmpty() && rows.stream()
                    .allMatch(row -> PayrollMonthlyStatusEnum.LOCKED.code() == row.getStatus())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void releaseSalaryConfig(Long attendanceGroupId) {
        PayrollZoneHolder.callCross(() -> {
            releaseWriteService.releaseByAttendanceGroupId(attendanceGroupId);
            return null;
        });
    }

    /** 目标两月的工资单行 (年份+月份粗筛, 精确年月在 Java 侧按 YearMonth 集判定) */
    private List<PayrollMonthlyEntity> monthlyRows(Collection<Long> employeeIds,
            YearMonth month, YearMonth previous) {
        return monthlyMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .in(PayrollMonthlyEntity::getEmployeeId, employeeIds)
                .in(PayrollMonthlyEntity::getStatYear, List.of(month.getYear(), previous.getYear()))
                .in(PayrollMonthlyEntity::getStatMonth,
                        List.of(month.getMonthValue(), previous.getMonthValue())), PayrollMonthlyEntity::getZone));
    }
}