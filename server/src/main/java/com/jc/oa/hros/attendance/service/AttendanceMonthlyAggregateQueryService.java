package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.service.ApprovalLeaveFormQuery;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月报聚合只读引擎 (V292 方案 v2 第二刀 D11 干跑比对; 排班改造刀周期化):
 * 普通组按自然月聚合; 保密区排班制组按「上月 21 ~ 本月 20」(标签=结束月) 聚合,
 * 与 AttendanceMonthlyWriteService 重算落库同源。输出内存实体供封账干跑逐列比对。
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
    private final AttendancePeriodService periodService;
    private final AttendanceConfidentialZoneQuery confidentialZoneQuery;

    /** 目标员工 (去重保序) 该周期标签聚合行; 按员工现组是否特殊周期分组聚合 */
    public List<AggregateRow> aggregates(Collection<Long> employeeIds, int statYear, int statMonth) {
        List<Long> targets = new ArrayList<>(new LinkedHashSet<>(employeeIds));
        if (targets.isEmpty()) {
            return List.of();
        }
        Set<Long> confidentialIds = confidentialZoneQuery.confidentialEmployeeIds(targets);
        YearMonth label = YearMonth.of(statYear, statMonth);
        Map<Long, String> names = queryService.allEmployeeRows().stream().collect(
                Collectors.toMap(AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
        List<Long> specialIds = new ArrayList<>();
        List<Long> normalIds = new ArrayList<>();
        for (Long employeeId : targets) {
            if (specialFor(employeeId)) {
                specialIds.add(employeeId);
            } else {
                normalIds.add(employeeId);
            }
        }
        Map<Long, AggregateRow> rowsById = new LinkedHashMap<>();
        aggregateWindow(normalIds, confidentialIds, label.atDay(1), label.atEndOfMonth(),
                statYear, statMonth, names, rowsById);
        aggregateWindow(specialIds, confidentialIds, label.minusMonths(1).atDay(21),
                label.atDay(20), statYear, statMonth, names, rowsById);
        List<AggregateRow> rows = new ArrayList<>();
        for (Long employeeId : targets) {
            rows.add(rowsById.get(employeeId));
        }
        return rows;
    }

    private boolean specialFor(Long employeeId) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = member == null ? null
                : queryService.findGroupOrNull(member.getGroupId());
        return periodService.isSpecialGroup(group);
    }

    private void aggregateWindow(List<Long> ids, Set<Long> confidentialIds, LocalDate from,
            LocalDate to, int statYear, int statMonth, Map<Long, String> names,
            Map<Long, AggregateRow> out) {
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, List<AttendanceDailyEntity>> daysByEmployee = dailyMapper.selectList(
                        Wrappers.<AttendanceDailyEntity>lambdaQuery()
                                .ge(AttendanceDailyEntity::getWorkDate, from)
                                .le(AttendanceDailyEntity::getWorkDate, to)
                                .in(AttendanceDailyEntity::getEmployeeId, ids))
                .stream().collect(Collectors.groupingBy(AttendanceDailyEntity::getEmployeeId));
        Map<Long, Long> overtimeCounts = approvalLeaveFormQuery.overtimeCounts(from, to).stream()
                .collect(Collectors.toMap(ApprovalLeaveFormQuery.OvertimeCountRow::employeeId,
                        ApprovalLeaveFormQuery.OvertimeCountRow::cnt, (a, b) -> a));
        Map<Long, Integer> creditedMinutes = overtimeCreditQuery.rowsBetween(from, to).stream()
                .collect(Collectors.toMap(AttendanceOvertimeCreditQuery.OvertimeCreditRow::employeeId,
                        row -> (int) row.minutes(), Integer::sum));
        for (Long employeeId : ids) {
            List<AttendanceDailyEntity> days = daysByEmployee.getOrDefault(employeeId, List.of());
            int credited = creditedMinutes.getOrDefault(employeeId, 0);
            AttendanceMonthlyEntity monthly = factory.monthly(employeeId, statYear, statMonth,
                    AttendanceMonthlyAggSupport.aggregate(days, props, confidentialIds.contains(employeeId)),
                    overtimeCounts.getOrDefault(employeeId, 0L), credited);
            out.put(employeeId, new AggregateRow(employeeId, names.get(employeeId),
                    !days.isEmpty() || credited != 0, monthly));
        }
    }
}
