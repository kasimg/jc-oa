package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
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
import org.springframework.stereotype.Component;

/**
 * 月度封账锁闸 (V292 方案 v2 第二刀 D12 重写; 红线 I-24 规则外置):
 * 锁判据 = 员工当前考勤组 × 自然月在 hros_att_group_month 已封账 (未挂组 = 未锁); 每人月报
 * confirm_status / archive_status 不再参与锁判 (V117 已确认锁与 V199 每人封账态均停用)。
 * 管理端动作 (补录/日结重算/日调整/月报重算/改判/确认/取消确认/下发通知) 命中即拒 ATT-1082;
 * 审批回写照旧只重算未锁段 ({@link #openSpans})。门户/App 实时打卡不过本闸。
 */
@Component
@RequiredArgsConstructor
public class AttendanceMonthLockValidator {

    /** 区间按自然月切出的未锁段 (闭区间) */
    public record OpenSpan(LocalDate from, LocalDate to) {
    }

    private final AttendanceGroupMonthQueryService groupMonthQueryService;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceQueryService queryService;

    /** 管理端闸: [from, to] 覆盖的任一自然月已锁 = 拒 ATT-1082 (带员工名与年月) */
    public void requireOpen(Long employeeId, String employeeName, LocalDate from, LocalDate to) {
        for (YearMonth ym = YearMonth.from(from); !ym.isAfter(YearMonth.from(to)); ym = ym.plusMonths(1)) {
            if (isLocked(employeeId, ym)) {
                throw AttendanceErrorCode.MONTH_LOCKED.of(OaTexts.text(employeeName), ym.getYear(),
                        ym.getMonthValue());
            }
        }
    }

    /** 组维度闸 (组重算/组级动作一次查): 该组该月已封账 = 拒 ATT-1082 */
    public void requireGroupOpen(Long groupId, String groupName, int statYear, int statMonth) {
        if (groupMonthQueryService.isSealed(groupId, statYear, statMonth)) {
            throw AttendanceErrorCode.MONTH_LOCKED.of(OaTexts.text(groupName), statYear, statMonth);
        }
    }

    /** 通知闸 (按月批量): 目标月行中任一员工当前组该月已封账 = 拒 ATT-1082 */
    public void requireMonthOpen(int statYear, int statMonth,
            Collection<AttendanceMonthlyEntity> monthlies) {
        if (monthlies.isEmpty()) {
            return;
        }
        Set<Long> sealedGroups = groupMonthQueryService.sealedGroupIds(statYear, statMonth);
        if (sealedGroups.isEmpty()) {
            return;
        }
        Set<Long> employeeIds = monthlies.stream().map(AttendanceMonthlyEntity::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, Long> groupByEmployee = memberMapper.selectList(
                        Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                                .in(AttendanceGroupMemberEntity::getEmployeeId, employeeIds))
                .stream().collect(Collectors.toMap(AttendanceGroupMemberEntity::getEmployeeId,
                        AttendanceGroupMemberEntity::getGroupId, (a, b) -> a));
        Map<Long, String> names = new LinkedHashMap<>();
        for (AttendanceEmployeeRefMapper.EmployeeRow row : queryService.allEmployeeRows()) {
            names.put(row.employeeId(), row.empName());
        }
        for (AttendanceMonthlyEntity monthly : monthlies) {
            if (sealedGroups.contains(groupByEmployee.get(monthly.getEmployeeId()))) {
                throw AttendanceErrorCode.MONTH_LOCKED.of(OaTexts.text(
                        names.get(monthly.getEmployeeId())), statYear, statMonth);
            }
        }
    }

    /** 回写口: [from, to] 按自然月切段, 剔除已锁月 (全锁 = 空表) */
    public List<OpenSpan> openSpans(Long employeeId, LocalDate from, LocalDate to) {
        List<OpenSpan> spans = new ArrayList<>();
        for (YearMonth ym = YearMonth.from(from); !ym.isAfter(YearMonth.from(to)); ym = ym.plusMonths(1)) {
            if (!isLocked(employeeId, ym)) {
                LocalDate start = ym.atDay(1).isBefore(from) ? from : ym.atDay(1);
                LocalDate end = ym.atEndOfMonth().isAfter(to) ? to : ym.atEndOfMonth();
                spans.add(new OpenSpan(start, end));
            }
        }
        return spans;
    }

    /** 员工×自然月是否已锁 (当前组该月封账; 未挂组/无封账行 = 未锁) */
    public boolean isLocked(Long employeeId, YearMonth ym) {
        AttendanceGroupMemberEntity member = employeeId == null ? null
                : memberMapper.selectOne(Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                        .eq(AttendanceGroupMemberEntity::getEmployeeId, employeeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return member != null
                && groupMonthQueryService.isSealed(member.getGroupId(), ym.getYear(), ym.getMonthValue());
    }
}