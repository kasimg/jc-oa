package com.jc.oa.hros.attendance.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.service.AttendanceGroupMonthQueryService;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月报读面封账态拼装 (V292): 行 sealed/sealedAt 来自员工当前考勤组 × 行年月的
 * hros_att_group_month (archive_status 列停用不读)。分页/确认态读口批量带出, 单人明细单查;
 * 一次取全页成员归属组 + 逐个年月取已封账行, 避免逐行查库。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceMonthlySealViewSupport {

    /** 员工视野封账态 (sealedAt 可空; sealed=false 时恒 null) */
    public record SealedEmployee(Long employeeId, boolean sealed, LocalDateTime sealedAt) {
    }

    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceGroupMonthQueryService groupMonthQueryService;

    /** 单人月行封账态 (无组/无封账行 = 未封账) */
    public SealedEmployee sealOf(Long employeeId, int statYear, int statMonth) {
        if (employeeId == null) {
            return null;
        }
        Map<Long, Long> groupByEmployee = memberMapper.selectList(
                        Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                                .eq(AttendanceGroupMemberEntity::getEmployeeId, employeeId))
                .stream().collect(Collectors.toMap(AttendanceGroupMemberEntity::getEmployeeId,
                        AttendanceGroupMemberEntity::getGroupId, (a, b) -> a));
        AttendanceGroupMonthEntity row = sealedRow(groupByEmployee.get(employeeId), statYear, statMonth);
        return new SealedEmployee(employeeId, row != null, row == null ? null : row.getSealedAt());
    }

    /** 批量月行封账态 (员工 id 对位; 无组成员 = 未封账) */
    public List<SealedEmployee> sealsOf(List<AttendanceMonthlyEntity> monthlies) {
        if (monthlies.isEmpty()) {
            return List.of();
        }
        Set<Long> employeeIds = monthlies.stream().map(AttendanceMonthlyEntity::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, Long> groupByEmployee = memberMapper.selectList(
                        Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                                .in(AttendanceGroupMemberEntity::getEmployeeId, employeeIds))
                .stream().collect(Collectors.toMap(AttendanceGroupMemberEntity::getEmployeeId,
                        AttendanceGroupMemberEntity::getGroupId, (a, b) -> a));
        Map<YearMonth, Map<Long, AttendanceGroupMonthEntity>> sealedByMonth =
                sealedRowsByMonth(monthlies);
        return monthlies.stream().map(monthly -> {
            Long groupId = groupByEmployee.get(monthly.getEmployeeId());
            AttendanceGroupMonthEntity row = groupId == null ? null
                    : sealedByMonth.getOrDefault(
                            YearMonth.of(monthly.getStatYear(), monthly.getStatMonth()), Map.of())
                            .get(groupId);
            return new SealedEmployee(monthly.getEmployeeId(), row != null,
                    row == null ? null : row.getSealedAt());
        }).toList();
    }

    private Map<YearMonth, Map<Long, AttendanceGroupMonthEntity>> sealedRowsByMonth(
            Collection<AttendanceMonthlyEntity> monthlies) {
        Map<YearMonth, Map<Long, AttendanceGroupMonthEntity>> rows = new LinkedHashMap<>();
        monthlies.stream()
                .map(m -> YearMonth.of(m.getStatYear(), m.getStatMonth()))
                .distinct()
                .forEach(ym -> rows.put(ym, groupMonthQueryService.sealedRows(
                                ym.getYear(), ym.getMonthValue()).stream()
                        .collect(Collectors.toMap(AttendanceGroupMonthEntity::getGroupId,
                                row -> row, (a, b) -> a))));
        return rows;
    }

    private AttendanceGroupMonthEntity sealedRow(Long groupId, int statYear, int statMonth) {
        AttendanceGroupMonthEntity row = groupId == null ? null
                : groupMonthQueryService.findOrNull(groupId, statYear, statMonth);
        return row != null && Boolean.TRUE.equals(row.getSealed()) ? row : null;
    }
}