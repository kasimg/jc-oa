package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceDailyRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceRecalcView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper.ApprovedLeaveRow;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.AttendanceDailyMinutesQueryService.DailyMinutes;
import com.jc.oa.hros.attendance.service.AttendanceMonthLockValidator.OpenSpan;
import com.jc.oa.hros.attendance.service.support.AttendanceDailyAdjustSupport;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.Evaluation;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.StageWindow;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日汇总重算引擎 (考勤域核心): 单人区间 / 组维度批量两口径, 幂等 upsert 员工×出勤日一行。
 * 规则〔V144 刀1 班次化〕: ① 多段班 (至多三段) 迟到/早退/缺卡逐段判定; ② 出勤判定单源
 * AttendanceCalendarService, 非出勤日/休息班清行; ③ 状态优先级 (V222 G3): 公差 (按出勤, V199 E2)
 * &gt; 整天假 (恒请假, 判罚分钟清零) &gt; 半天假另半天按卡判 &gt; 旷工 &gt; 缺卡 &gt; 迟到 &gt; 早退 &gt; 正常;
 * ④ 同步重算区间上限 92 天 (ATT-1032); ⑤ 封账锁 (F6/G8/V292): 管理端重算命中员工当前组已封账月拒 ATT-1082,
 * 审批回写只算未封账段; ⑥ V199 G7/B11 在职区间截断 (hire_date 起 / leave_date 止), 分钟面由
 * AttendanceDailyMinutesQueryService 派生; ⑦ 刀 E 日级调整 = 第五类事实恒最高输入 (applyAdjustOverride)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceDailyWriteService {

    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceDailyAdjustSupport dailyAdjustSupport;
    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceDailyMinutesQueryService minutesQueryService;
    private final AttendanceMonthLockValidator monthLock;
    private final AttendanceFactory factory;
    private final AttendanceOvertimeCreditWriteService overtimeCreditService;

    /** 单人区间重算: 员工须在册且已挂组 (ATT-1033), 区间不得触已封账月 (ATT-1082), 按其现组规则逐日结 */
    @Transactional
    public AttendanceRecalcView recalcEmployee(AttendanceDailyRecalcRequest req) {
        Map<Long, EmployeeRow> employees = employeeRows();
        Long parsed = OrgIdUtils.parseOrNull(req.employeeId());
        Long employeeId = AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(
                parsed != null && employees.containsKey(parsed) ? parsed : null);
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = AttendanceErrorCode.EMPLOYEE_NO_GROUP.require(
                member == null ? null : queryService.findGroupOrNull(member.getGroupId()));
        LocalDate from = factory.requireDate(req.startDate());
        LocalDate to = factory.requireDate(req.endDate());
        assertRange(from, to);
        monthLock.requireOpen(employeeId, nameOf(employees, employeeId), from, to);
        return recalc(group, List.of(employeeId), from, to);
    }

    /** 审批回写口 (F4/F6): 未挂组留痕跳过不回滚审批; 已锁月不翻案只算未封账段 (区间不过闸)。 */
    @Transactional
    public void recalcForWriteBack(Long employeeId, LocalDate from, LocalDate to) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = member == null ? null : queryService.findGroupOrNull(member.getGroupId());
        if (group == null) {
            log.info(ApprovalAttendanceTexts.LOG_NO_GROUP_SKIP, employeeId);
            return;
        }
        for (OpenSpan span : monthLock.openSpans(employeeId, from, to)) {
            recalc(group, List.of(employeeId), span.from(), span.to());
        }
    }

    /** 组维度批量重算: employeeIds 空 = 全组在册; 传值 = 组内子集 (非本组 ATT-1012) */
    @Transactional
    public AttendanceRecalcView recalcGroup(AttendanceGroupRecalcRequest req) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(OrgIdUtils.parseOrNull(req.groupId())));
        LocalDate from = factory.requireDate(req.startDate());
        LocalDate to = factory.requireDate(req.endDate());
        assertRange(from, to);
        Set<Long> inGroup = queryService.membersOf(group.getId()).stream()
                .map(AttendanceGroupMemberEntity::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<Long> targets = resolveTargets(req.employeeIds(), inGroup);
        Map<Long, EmployeeRow> employees = employeeRows();
        targets.forEach(id -> monthLock.requireOpen(id, nameOf(employees, id), from, to));
        return recalc(group, targets, from, to);
    }

    /** 逐员工逐日重算主体: employeeCount = 参与人数, dayCount = 实际生成行数 (清行/跳过不计)。 */
    private AttendanceRecalcView recalc(AttendanceGroupEntity group, Collection<Long> employeeIds,
            LocalDate from, LocalDate to) {
        Map<Long, EmployeeRow> employees = employeeRows();
        LocalDate today = OaTime.today();
        List<AttendanceDailyEntity> produced = new ArrayList<>();
        for (Long employeeId : employeeIds) {
            EmployeeRow row = employees.get(employeeId);
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                AttendanceDailyEntity daily = recalcOne(group, employeeId, row, date, today);
                if (daily != null) {
                    produced.add(daily);
                }
            }
        }
        String groupName = group.getName();
        List<AttendanceDailyView> rows = produced.stream()
                .map(d -> AttendanceMapping.dailyView(d, nameOf(employees, d.getEmployeeId()),
                        groupName))
                .toList();
        return new AttendanceRecalcView(employeeIds.size(), rows.size(), rows);
    }

    /** 单员工单日重算: 未来/在职区间外/非出勤日 (含班次缺锚) 清行返 null; 区间 [hire_date, leave_date] (G7)。 */
    private AttendanceDailyEntity recalcOne(AttendanceGroupEntity group, Long employeeId,
            EmployeeRow row, LocalDate date, LocalDate today) {
        if (date.isAfter(today) || outOfEmployment(row, date)) {
            if (!date.isAfter(today)) {
                clearDaily(employeeId, date);
            }
            return null;
        }
        Long sysUserId = row == null ? null : row.sysUserId();
        // OT08 追溯入账 (2026-11-14): 批时无下班卡未入账的加班单, 后补卡后任一次重算即补账。
        // 必须在班次锚闸之前 —— 休息日加班没有日结行, 只有本循环能覆盖 (见 AttendanceOvertimeCreditWriteService)
        overtimeCreditService.catchUp(employeeId, sysUserId, date);
        // 班次锚单源 AttendanceCalendarService (排班制 = 当天排班; 固定制 = 挂接班次 + 日历), 休息班折 null
        AttendanceShiftEntity shift = calendarService.workShiftFor(group, employeeId, date);
        if (shift == null) {
            clearDaily(employeeId, date);
            return null;
        }
        return buildRow(group, shift, employeeId, sysUserId, date);
    }

    /** 在职区间外 (入职日前 / 已确认离职最后工作日后); 维表缺行不截断 */
    private static boolean outOfEmployment(EmployeeRow row, LocalDate date) {
        if (row == null) {
            return false;
        }
        return (row.hireDate() != null && date.isBefore(row.hireDate()))
                || (row.leaveDate() != null && date.isAfter(row.leaveDate()));
    }

    /** 非出勤日/班次缺锚清行 (重算幂等: 既有日结行删除) */
    private void clearDaily(Long employeeId, LocalDate date) {
        dailyMapper.delete(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                .eq(AttendanceDailyEntity::getEmployeeId, employeeId)
                .eq(AttendanceDailyEntity::getWorkDate, date));
    }

    /** 出勤日行构建: 多段卡判定 → 分钟面 → 状态 → 幂等 upsert (存在改/不存在插) */
    private AttendanceDailyEntity buildRow(AttendanceGroupEntity group,
            AttendanceShiftEntity shift, Long employeeId, Long sysUserId, LocalDate date) {
        List<StageWindow> windows = AttendanceStageUtils.windows(shift);
        List<AttendancePunchEntity> punches = queryService.punchesOf(employeeId, date);
        int grace = shift.getGraceMinutes() == null ? 0 : shift.getGraceMinutes();
        ApprovedLeaveRow leave = approvedLeave(sysUserId, date);
        DailyMinutes minutes = minutesQueryService.resolve(employeeId, sysUserId, date, shift, leave);
        // 状态判定共用件 (V218 自本类抽取, 打卡模拟预演同源): 公差日/请假免卡段 (V222 G3 + V300 小时假窗口)/缺卡/迟到早退一次算齐
        AttendanceLeaveUtils.LeaveFree free = freeOf(shift, leave, date);
        AttendanceStageUtils.Evaluation evaluation = AttendanceStageUtils.evaluate(punches, shift,
                windows, grace, minutes.tripDay(), minutes.tripFree(), free);
        Evaluation adjusted = applyAdjustOverride(employeeId, date, evaluation);
        AttendanceDailyEntity entity = factory.daily(employeeId, group.getId(), date,
                AttendanceStageUtils.firstAny(punches), AttendanceStageUtils.lastAny(punches),
                adjusted.lateMinutes(), adjusted.earlyMinutes(), adjusted.status(),
                leave == null ? null : leave.formId(),
                leavePortion(leave, date, free), free.slot(), minutes);
        AttendanceDailyEntity existing = dailyMapper.selectOne(
                Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .eq(AttendanceDailyEntity::getEmployeeId, employeeId)
                        .eq(AttendanceDailyEntity::getWorkDate, date)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (existing == null) {
            dailyMapper.insert(entity);
        } else {
            entity.setId(existing.getId());
            dailyMapper.updateById(entity);
        }
        return entity;
    }

    /**
     * 刀 E 日级调整覆盖 (实现单源 {@link AttendanceDailyAdjustSupport}): 第五类事实恒最高输入,
     * 调整值映射状态 + 判罚分钟清零; 整天假冲抵日不覆盖 (假账列原样保留)。
     */
    private Evaluation applyAdjustOverride(Long employeeId, LocalDate date, Evaluation evaluation) {
        return dailyAdjustSupport.override(employeeId, date, evaluation);
    }

    /** 已批请假单 (桥接账号缺失或无命中 = null 不冲抵; 多条命中取首) */
    private ApprovedLeaveRow approvedLeave(Long sysUserId, LocalDate date) {
        if (sysUserId == null) {
            return null;
        }
        List<ApprovedLeaveRow> leaves = approvalRefMapper.approvedLeavesCovering(sysUserId, date);
        return leaves.isEmpty() ? null : leaves.get(0);
    }

    /** 免卡段单源 (V222 G3 半日档 + V300 小时假窗口): 非请假日 NONE; 推导委托 AttendanceLeaveUtils.freeOf */
    private static AttendanceLeaveUtils.LeaveFree freeOf(AttendanceShiftEntity shift,
            ApprovedLeaveRow leave, LocalDate date) {
        if (leave == null) {
            return AttendanceLeaveUtils.LeaveFree.of(AttendanceConstants.LEAVE_FREE_NONE);
        }
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        return AttendanceLeaveUtils.freeOf(shift.getWorkStart(), shift.getWorkEnd(), date,
                leave.startDate(), end, leave.startSlot(), leave.endSlot(), leave.ext());
    }

    /** 请假冲抵粒度 (V117 单源 AttendanceLeaveUtils.dailyPortion; V222 按日期档; V300 小时假窗口落 HOUR) */
    private int leavePortion(ApprovedLeaveRow leave, LocalDate date, AttendanceLeaveUtils.LeaveFree free) {
        if (leave == null) {
            return AttendanceConstants.DAILY_PORTION_FULL;
        }
        if (free.slot() == AttendanceConstants.LEAVE_FREE_TIME) {
            return AttendanceConstants.DAILY_PORTION_HOUR;
        }
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        return AttendanceLeaveUtils.dailyPortion(date, leave.startDate(), end,
                leave.startSlot(), leave.endSlot());
    }

    /** 区间闸: 止早于起 ATT-1031; 跨度 > 92 天 ATT-1032 */
    private void assertRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw AttendanceErrorCode.DATE_RANGE_INVALID.of(to, from);
        }
        long span = ChronoUnit.DAYS.between(from, to) + 1;
        if (span > AttendanceConstants.RECALC_MAX_DAYS) {
            throw AttendanceErrorCode.RECALC_RANGE_TOO_LONG.of(AttendanceConstants.RECALC_MAX_DAYS);
        }
    }

    /** 组重算目标: 空 = 全组在册; 传值 = 校验每个都在本组 (ATT-1012) */
    private Set<Long> resolveTargets(List<String> rawIds, Set<Long> inGroup) {
        Set<Long> ids = factory.idSet(rawIds);
        if (ids.isEmpty()) {
            return inGroup;
        }
        Map<Long, EmployeeRow> employees = employeeRows();
        for (Long id : ids) {
            if (!inGroup.contains(id)) {
                throw AttendanceErrorCode.MEMBER_NOT_IN_GROUP.of(nameOf(employees, id));
            }
        }
        return ids;
    }

    private String nameOf(Map<Long, EmployeeRow> employees, Long employeeId) {
        EmployeeRow row = employees.get(employeeId);
        return row == null ? String.valueOf(employeeId) : row.empName();
    }

    /** 维表反查本地拼 Map (ArchUnit 零 Map 出参: 跨服务只走 allEmployeeRows List) */
    private Map<Long, EmployeeRow> employeeRows() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                EmployeeRow::employeeId, row -> row, (a, b) -> a));
    }
}
