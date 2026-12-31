package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.service.ApprovalLeaveFormQuery;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月报聚合只读引擎 (V292 方案 v2 第二刀 D11 干跑比对): 与 AttendanceMonthlyWriteService 的重算
 * 落库路径同一份聚合规则 (AttendanceMonthlyAggSupport + 已批加班单计数 + 调休入账分钟).
 * 输出内存实体 (id/审计列空) 供封账干跑逐列比对, 不写任何表 —— 重算写库仍由 MonthlyWriteService 负责。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceMonthlyAggregateQueryService {

    /** 单员工聚合行: hasInputs = 当月有日结行或入账加班, false 时月报应为全零 (在册口径内建零行) */
    public record AggregateRow(Long employeeId, String employeeName, boolean hasInputs,
            AttendanceMonthlyEntity monthly) {
    }

    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceOvertimeCreditQuery overtimeCreditQuery;
    private final ApprovalLeaveFormQuery approvalLeaveFormQuery;
    private final AttendanceQueryService queryService;
    private final AttendanceFactory factory;
    private final AttendanceProps props;
    private final AttendanceConfidentialZoneQuery confidentialZoneQuery;

    /** 目标员工 (去重保序) 该月聚合行; 一次取全月日结/加班/入账/人名, 不按员工逐查 */
    public List<AggregateRow> aggregates(Collection<Long> employeeIds, int statYear, int statMonth) {
        List<Long> targets = new ArrayList<>(new LinkedHashSet<>(employeeIds));
        if (targets.isEmpty()) {
            return List.of();
        }
        Set<Long> confidentialIds = confidentialZoneQuery.confidentialEmployeeIds(targets);
        YearMonth ym = YearMonth.of(statYear, statMonth);
        Map<Long, List<AttendanceDailyEntity>> daysByEmployee = dailyMapper.selectList(
                        Wrappers.<AttendanceDailyEntity>lambdaQuery()
                                .ge(AttendanceDailyEntity::getWorkDate, ym.atDay(1))
                                .le(AttendanceDailyEntity::getWorkDate, ym.atEndOfMonth()))
                .stream().collect(Collectors.groupingBy(AttendanceDailyEntity::getEmployeeId));
        Map<Long, Long> overtimeCounts = approvalLeaveFormQuery.overtimeCounts(
                        ym.atDay(1), ym.atEndOfMonth()).stream().collect(Collectors.toMap(
                        ApprovalLeaveFormQuery.OvertimeCountRow::employeeId,
                        ApprovalLeaveFormQuery.OvertimeCountRow::cnt, (a, b) -> a));
        Map<Long, Integer> creditedMinutes = overtimeCreditQuery.rowsBetween(
                        ym.atDay(1), ym.atEndOfMonth()).stream().collect(Collectors.toMap(
                        AttendanceOvertimeCreditQuery.OvertimeCreditRow::employeeId,
                        row -> (int) row.minutes(), Integer::sum));
        Map<Long, String> names = queryService.allEmployeeRows().stream().collect(
                Collectors.toMap(AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
        List<AggregateRow> rows = new ArrayList<>();
        for (Long employeeId : targets) {
            List<AttendanceDailyEntity> days = daysByEmployee.getOrDefault(employeeId, List.of());
            int credited = creditedMinutes.getOrDefault(employeeId, 0);
            AttendanceMonthlyEntity monthly = factory.monthly(employeeId, statYear, statMonth,
                    AttendanceMonthlyAggSupport.aggregate(days, props, confidentialIds.contains(employeeId)),
                    overtimeCounts.getOrDefault(employeeId, 0L), credited);
            rows.add(new AggregateRow(employeeId, names.get(employeeId),
                    !days.isEmpty() || credited != 0, monthly));
        }
        return rows;
    }
}