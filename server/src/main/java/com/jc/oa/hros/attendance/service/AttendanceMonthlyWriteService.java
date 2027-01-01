package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyGroupRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfMonthlyConfirmRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyAggregateQueryService.AggregateRow;
import com.jc.oa.hros.attendance.service.AttendancePeriodService.PeriodWindow;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月汇总重算引擎 (纯派生第二层; 派生链 punch→daily→monthly 单向不读打卡流水).
 * 重算前前置批量重算日结 (recalcDailyFirst); 封账锁只看当前组周期标签封账
 * (AttendanceMonthLockValidator); 保密区排班制组周期窗口由 AttendancePeriodService 单源:
 * 普通组=自然月, 特殊组=上月 21~本月 20 (标签=结束月). 封账态/折钱列不在本引擎写.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceMonthlyWriteService {

    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceMonthlyAggregateQueryService aggregateQueryService;
    private final AttendanceMonthlyScopeQuery scopeQuery;
    private final AttendanceQueryService queryService;
    private final AttendanceMonthLockValidator monthLock;
    private final AttendanceDailyWriteService dailyWriteService;
    private final AttendanceFactory factory;
    private final AttendanceArchiveValidator archiveValidator;
    private final AttendancePeriodService periodService;

    /** 单人月重算: 员工须在册 (ATT-1010); 年/月严闸 ATT-1035/1036; 封账月拒 ATT-1082; 前置重算该月日结 */
    @Transactional
    public AttendanceMonthlyRecalcView recalcEmployee(AttendanceMonthlyRecalcRequest req) {
        Long employeeId = AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.allEmployeeRows().stream()
                        .map(AttendanceEmployeeRefMapper.EmployeeRow::employeeId)
                        .filter(id -> id.equals(OrgIdUtils.parseOrNull(req.employeeId())))
                        .findFirst().orElse(null));
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        YearMonth ym = YearMonth.of(year, month);
        monthLock.requireOpenLabel(employeeId, employeeName(employeeId), ym);
        // 刀 B 改判置位闸: 有改判时默认拒 ATT-1102 (防无声冲销), 显式 overrideAdjust 才覆盖
        archiveValidator.requireRecalcAllowed(employeeId, employeeName(employeeId), year, month,
                Boolean.TRUE.equals(req.overrideAdjust()));
        recalcDailyFirst(List.of(employeeId), year, month);
        return recalc(List.of(employeeId), scopeIds(employeeId, ym), year, month);
    }
    /**
     * 审批回写口 (V222 起消费方 = 员工自助确认前置兜底): [from, to] 覆盖的每个自然月逐月重算
     * 该员工月报, 已封账月留痕跳过 (前置查询而非 catch ATT-1082 —— 内层抛业务异常会把共享事务
     * 标 rollback-only, 闸必须前移)。
     */
    @Transactional
    public void recalcForWriteBack(Long employeeId, LocalDate from, LocalDate to) {
        AttendanceGroupEntity group = periodService.groupOfEmployee(employeeId);
        for (PeriodWindow window : periodService.overlapping(group, from, to)) {
            YearMonth ym = window.label();
            if (monthLock.isLocked(employeeId, ym)) {
                log.info(ApprovalAttendanceTexts.LOG_MONTH_CONFIRMED_SKIP, employeeId, ym);
            } else {
                recalc(List.of(employeeId), scopeIds(employeeId, ym), ym.getYear(),
                        ym.getMonthValue());
            }
        }
    }
    /** 组维度月重算: 目标 = 该组在册口径成员 (含零行; D25), 组封账月整次拒 ATT-1082 */
    @Transactional
    public AttendanceMonthlyRecalcView recalcGroup(AttendanceMonthlyGroupRecalcRequest req) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(OrgIdUtils.parseOrNull(req.groupId())));
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        YearMonth ym = YearMonth.of(year, month);
        monthLock.requireGroupOpen(group.getId(), group.getName(), year, month);
        List<AttendanceMonthlyScopeQuery.ScopeMember> scopeMembers = scopeQuery.membersInScope(group.getId(), ym);
        // D15 批量重算预检: 在册成员有已确认者默认拒 (重算会退回未确认), 显式 acknowledgeConfirmed 才继续
        archiveValidator.requireRecalcAcknowledged(scopeMembers, year, month,
                Boolean.TRUE.equals(req.acknowledgeConfirmed()));
        List<Long> targets = scopeMembers.stream().map(AttendanceMonthlyScopeQuery.ScopeMember::employeeId).toList();
        // 刀 B 改判置位闸: 组内任一成员有改判即整次拒 (逐个点名到人), 显式 overrideAdjust 才继续
        if (!Boolean.TRUE.equals(req.overrideAdjust())) {
            targets.forEach(id -> archiveValidator.requireRecalcAllowed(id, employeeName(id), year,
                    month, false));
        }
        recalcDailyFirst(targets, year, month);
        return recalc(targets, new LinkedHashSet<>(targets), year, month);
    }
    /**
     * 关口兜底 (V222, 重算入口共用): 月报重算前先把目标员工该月日结按现行规则重算一遍 (逐人调
     * recalcForWriteBack —— 未挂组留痕跳过、已封账段切开不翻案, 幂等), 保证「打卡只记行为、
     * 含义在生成考勤表时赋予」在月度入口成立; 提前请的假月中缺失的日结行在此补齐。
     */
    public void recalcDailyFirst(Collection<Long> employeeIds, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        for (Long employeeId : new LinkedHashSet<>(employeeIds)) {
            PeriodWindow window = periodOfEmployee(employeeId, ym);
            dailyWriteService.recalcForWriteBack(employeeId, window.start(), window.end());
        }
    }
    /**
     * 重算主体: 一次取聚合行 (与封账干跑同源), 逐目标幂等落行; 在册口径内无输入者保留/建全零行,
     * 不在口径内者维持「无日结即删行」。rows = 实际生成/更新月行回显 (清行者不计,
     * employeeCount = 参与重算员工数)。
     */
    private AttendanceMonthlyRecalcView recalc(Collection<Long> employeeIds, Set<Long> inScope,
            int year, int month) {
        List<AttendanceMonthlyView> produced = new ArrayList<>();
        for (AggregateRow row : aggregateQueryService.aggregates(employeeIds, year, month)) {
            AttendanceMonthlyView view = recalcOne(row, year, month,
                    inScope.contains(row.employeeId()));
            if (view != null) {
                produced.add(view);
            }
        }
        return new AttendanceMonthlyRecalcView(new LinkedHashSet<>(employeeIds).size(), produced);
    }
    /** 单员工月落行: 无输入且不在在册口径 = 清旧行; 其余 upsert 且回未确认 (清确认人/时刻) */
    private AttendanceMonthlyView recalcOne(AggregateRow row, int year, int month, boolean inScope) {
        AttendanceMonthlyEntity existing = findRow(row.employeeId(), year, month);
        if (!row.hasInputs() && !inScope) {
            if (existing != null) {
                monthlyMapper.deleteById(existing.getId());
            }
            return null;
        }
        AttendanceMonthlyEntity entity = row.monthly();
        entity.setConfirmStatus(AttendanceConstants.CONFIRM_UNCONFIRMED);
        if (existing == null) {
            monthlyMapper.insert(entity);
        } else {
            entity.setId(existing.getId());
            monthlyMapper.updateById(entity);
            clearConfirmAudit(existing);
        }
        return AttendanceMapping.monthlyView(entity, row.employeeName(), false, null);
    }
    /** 重算回未确认: updateById 空列不覆盖, 确认人/时刻须显式置 null */
    private void clearConfirmAudit(AttendanceMonthlyEntity existing) {
        if (existing.getConfirmedBy() == null && existing.getConfirmedAt() == null) {
            return;
        }
        monthlyMapper.update(null, Wrappers.<AttendanceMonthlyEntity>lambdaUpdate()
                .set(AttendanceMonthlyEntity::getConfirmedBy, null)
                .set(AttendanceMonthlyEntity::getConfirmedAt, null)
                .eq(AttendanceMonthlyEntity::getId, existing.getId()));
    }
    /** 在册口径判定 → 重算零行保留集 (单元素/空集) */
    private Set<Long> scopeIds(Long employeeId, YearMonth ym) {
        return scopeQuery.inScope(employeeId, ym) ? Set.of(employeeId) : Set.of();
    }

    /**
     * 管理端确认某人某月 (attendance.monthly.confirm, D28 代确认): 年/月严闸 + 员工 id 解析 →
     * 兜底重算 (与自助确认同序: 先日结后月报, 封账月跳过不翻案, 随后锁闸拒 ATT-1082) →
     * 该员工当月须有月汇总行 (无行 ATT-1037); 置已确认 + 确认人 = 当前会话。
     */
    @Transactional
    public AttendanceMonthlyView confirm(AttendanceMonthlyConfirmRequest req) {
        Long employeeId = OrgIdUtils.parseOrNull(req.employeeId());
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        recalcBeforeConfirm(employeeId, year, month);
        return doConfirm(employeeId, year, month, ActorUtils.idOrNull());
    }

    /**
     * 门户自助确认「自己」的某月 (attendance.confirm.self): 身份由会话反查 (未绑定 ATT-1040),
     * 禁前端传员工 id; 确认人 = 自己 (会话 sys_user)。闸链与 {@link #confirm} 同 doConfirm 单源。
     * V222 关口兜底: 确认前置重算该员工目标月日结+月报 (封账月跳过不翻案)。
     */
    @Transactional
    public AttendanceMonthlyView confirmSelf(AttendanceSelfMonthlyConfirmRequest req) {
        AttendanceEmployeeRefMapper.EmployeeRow me = queryService.selfEmployeeRow();
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        recalcBeforeConfirm(me.employeeId(), year, month);
        return doConfirm(me.employeeId(), year, month, ActorUtils.idOrNull());
    }

    /** 确认前置兜底重算 (D28 代确认/自助确认共用单源): 先日结后月报, 封账月跳过不翻案 */
    private void recalcBeforeConfirm(Long employeeId, int year, int month) {
        if (employeeId == null) {
            return;
        }
        PeriodWindow window = periodOfEmployee(employeeId, YearMonth.of(year, month));
        dailyWriteService.recalcForWriteBack(employeeId, window.start(), window.end());
        recalcForWriteBack(employeeId, window.start(), window.end());
    }

    /** 取消确认 (仅管理端 attendance.monthly.cancel): 已确认月回落未确认 + 清确认人/时刻; 封账月拒 */
    @Transactional
    public AttendanceMonthlyView cancelConfirm(AttendanceMonthlyConfirmRequest req) {
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        AttendanceMonthlyEntity monthly = AttendanceErrorCode.MONTHLY_NOT_FOUND.require(
                findRow(OrgIdUtils.parseOrNull(req.employeeId()), year, month));
        requireMonthOpen(monthly, year, month);
        if (AttendanceConstants.CONFIRM_CONFIRMED == intOrZero(monthly.getConfirmStatus())) {
            monthlyMapper.update(null, Wrappers.<AttendanceMonthlyEntity>lambdaUpdate()
                    .set(AttendanceMonthlyEntity::getConfirmStatus,
                            AttendanceConstants.CONFIRM_UNCONFIRMED)
                    .set(AttendanceMonthlyEntity::getConfirmedBy, null)
                    .set(AttendanceMonthlyEntity::getConfirmedAt, null)
                    .eq(AttendanceMonthlyEntity::getId, monthly.getId()));
            monthly.setConfirmStatus(AttendanceConstants.CONFIRM_UNCONFIRMED);
            monthly.setConfirmedBy(null);
            monthly.setConfirmedAt(null);
        }
        return AttendanceMapping.monthlyView(monthly, employeeName(monthly.getEmployeeId()),
                false, null);
    }

    /** 确认落库单源: 月行查无 ATT-1037 → 封账月拒 ATT-1082 → 置已确认 (幂等) */
    private AttendanceMonthlyView doConfirm(Long employeeId, int year, int month, Long operatorUserId) {
        AttendanceMonthlyEntity monthly = AttendanceErrorCode.MONTHLY_NOT_FOUND.require(
                findRow(employeeId, year, month));
        requireMonthOpen(monthly, year, month);
        if (AttendanceConstants.CONFIRM_CONFIRMED != intOrZero(monthly.getConfirmStatus())) {
            LocalDateTime now = OaTime.now();
            monthlyMapper.update(null, Wrappers.<AttendanceMonthlyEntity>lambdaUpdate()
                    .set(AttendanceMonthlyEntity::getConfirmStatus,
                            AttendanceConstants.CONFIRM_CONFIRMED)
                    .set(AttendanceMonthlyEntity::getConfirmedBy, operatorUserId)
                    .set(AttendanceMonthlyEntity::getConfirmedAt, now)
                    .eq(AttendanceMonthlyEntity::getId, monthly.getId()));
            monthly.setConfirmStatus(AttendanceConstants.CONFIRM_CONFIRMED);
            monthly.setConfirmedBy(operatorUserId);
            monthly.setConfirmedAt(now);
        }
        return AttendanceMapping.monthlyView(monthly, employeeName(monthly.getEmployeeId()),
                false, null);
    }

    /** 确认口径封账闸 (员工当前组; 未挂组 = 未锁) */
    private void requireMonthOpen(AttendanceMonthlyEntity monthly, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        PeriodWindow window = periodOfEmployee(monthly.getEmployeeId(), ym);
        monthLock.requireOpen(monthly.getEmployeeId(), employeeName(monthly.getEmployeeId()),
                window.start(), window.end());
    }

    private PeriodWindow periodOfEmployee(Long employeeId, YearMonth label) {
        return periodService.ofEmployee(employeeId, label);
    }

    /** 员工×年×月 月行取数 (单表 wrapper, 红线 D19; null = 无行; 封账流程服务复用) */
    @Transactional(readOnly = true)
    public AttendanceMonthlyEntity findRow(Long employeeId, int year, int month) {
        if (employeeId == null) {
            return null;
        }
        return monthlyMapper.selectOne(Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                .eq(AttendanceMonthlyEntity::getEmployeeId, employeeId)
                .eq(AttendanceMonthlyEntity::getStatYear, year)
                .eq(AttendanceMonthlyEntity::getStatMonth, month)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 员工名反查 (维表全量单查; 查无折 id 串; 封账流程服务复用) */
    @Transactional(readOnly = true)
    public String employeeName(Long employeeId) {
        return queryService.allEmployeeRows().stream()
                .filter(row -> employeeId != null && row.employeeId() == employeeId)
                .map(AttendanceEmployeeRefMapper.EmployeeRow::empName)
                .findFirst().orElse(String.valueOf(employeeId));
    }

    private static int intOrZero(Integer value) {
        return value == null ? AttendanceConstants.CONFIRM_UNCONFIRMED : value;
    }
}
