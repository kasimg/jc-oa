package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateCleanupRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateCleanupView;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateDryRunRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateDryRunView;
import com.jc.oa.hros.attendance.dto.AttendanceSimulatePunchRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSimulatePunchResultView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper.ApprovedLeaveRow;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendancePunchMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.AttendanceDailyMinutesQueryService.DailyMinutes;
import com.jc.oa.hros.attendance.service.AttendanceSimulateValidator.CleanupScope;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.Evaluation;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.StageWindow;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打卡模拟写服务 (V218, 系统管理「打卡模拟」页签专用, 择期整刀删除 —— 删除预案见
 * docs/归档/任务计划-打卡模拟-2026-11-05.md): 预演 (只读, 假卡并入当日流水同源评估) /
 * 真打 (source=7, 落库+当日日结重算) / 清理 (source=7 逻辑删 + 受影响员工区间重算)。
 * 全部走真实考勤链路 —— 班次锚 workShiftFor、判定 AttendanceStageUtils.evaluate、
 * 重算 recalcForWriteBack 均与日结引擎单源; 不碰 checkin 反作弊域 (默认全部正规)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceSimulateWriteService {

    private final AttendanceSimulateValidator validator;
    private final AttendancePunchWriteService punchWriteService;
    private final AttendanceDailyWriteService dailyWriteService;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceDailyMinutesQueryService minutesQueryService;
    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendancePunchMapper punchMapper;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceFactory factory;

    /** 预演 (只读): 假卡并入当日流水 → 班次锚/已批假/分钟面 → evaluate 同源出「会判成什么」 */
    @Transactional(readOnly = true)
    public AttendanceSimulateDryRunView dryRun(AttendanceSimulateDryRunRequest req) {
        validator.checkPunchType(req.punchType());
        EmployeeRow employee = employeeRowOf(req.employeeId());
        LocalDateTime effective = factory.optionalDateTime(req.punchedAt());
        if (effective == null) {
            effective = OaTime.now();
        }
        LocalDate date = effective.toLocalDate();
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employee.employeeId());
        AttendanceGroupEntity group = member == null ? null
                : queryService.findGroupOrNull(member.getGroupId());
        if (group == null) {
            return noAnchorView(true);
        }
        AttendanceShiftEntity shift = calendarService.workShiftFor(group, employee.employeeId(), date);
        if (shift == null) {
            return noAnchorView(false);
        }
        return evaluateView(employee, shift, date, effective, req.punchType());
    }

    /**
     * 真打: 闸链 + 落库 (source=7) 单源在 PunchWriteService.simulate (同管理端补录闸链),
     * 此处只补当日日结重算 + 日结行回显 (未挂组/休息班重算留痕跳过 → daily 为 null)。
     */
    @Transactional
    public AttendanceSimulatePunchResultView punch(AttendanceSimulatePunchRequest req) {
        validator.checkPunchType(req.punchType());
        EmployeeRow employee = employeeRowOf(req.employeeId());
        AttendancePunchView punch = punchWriteService.simulate(req);
        LocalDate date = factory.requireDate(punch.workDate());
        dailyWriteService.recalcForWriteBack(employee.employeeId(), date, date);
        AttendanceDailyEntity daily = dailyMapper.selectOne(dailyOf(employee.employeeId(), date));
        AttendanceDailyView dailyView = daily == null ? null : AttendanceMapping.dailyView(daily,
                employee.empName(), groupNameOf(daily.getGroupId()));
        return new AttendanceSimulatePunchResultView(punch, dailyView);
    }

    /** 清理: source=7 逻辑删 (BaseEntity @TableLogic, 同 clearDaily 口径; 主数据禁物理删) + 区间重算 */
    @Transactional
    public AttendanceSimulateCleanupView cleanup(AttendanceSimulateCleanupRequest req) {
        CleanupScope scope = validator.checkCleanupScope(req);
        List<AttendancePunchEntity> targets = punchMapper.selectList(simScope(scope));
        if (targets.isEmpty()) {
            return new AttendanceSimulateCleanupView(0, 0);
        }
        punchMapper.delete(simScope(scope));
        Map<Long, List<LocalDate>> byEmployee = targets.stream().collect(Collectors.groupingBy(
                AttendancePunchEntity::getEmployeeId,
                Collectors.mapping(AttendancePunchEntity::getWorkDate, Collectors.toList())));
        byEmployee.forEach((employeeId, dates) -> dailyWriteService.recalcForWriteBack(employeeId,
                Collections.min(dates), Collections.max(dates)));
        log.info(AttendanceConstants.LOG_SIM_CLEANUP, targets.size(), byEmployee.size());
        return new AttendanceSimulateCleanupView(targets.size(), byEmployee.size());
    }

    // ==== 私有件 ====

    /** 预演主体: 班次锚非空后的同源评估 (假卡升序插入 → 已批假/分钟面 → evaluate) */
    private AttendanceSimulateDryRunView evaluateView(EmployeeRow employee,
            AttendanceShiftEntity shift, LocalDate date, LocalDateTime effective,
            Integer punchType) {
        List<StageWindow> windows = AttendanceStageUtils.windows(shift);
        int grace = shift.getGraceMinutes() == null ? 0 : shift.getGraceMinutes();
        List<AttendancePunchEntity> punches = new ArrayList<>(
                queryService.punchesOf(employee.employeeId(), date));
        insertSorted(punches, candidateOf(employee.employeeId(), date, effective, punchType,
                AttendanceStageUtils.stageNoAt(windows, effective.toLocalTime())));
        ApprovedLeaveRow leave = approvedLeaveOf(employee, date);
        DailyMinutes minutes = minutesQueryService.resolve(employee.employeeId(),
                employee.sysUserId(), date, shift, leave);
        AttendanceLeaveUtils.LeaveFree free = freeOf(shift, leave, date);
        Evaluation evaluation = AttendanceStageUtils.evaluate(punches, shift, windows, grace,
                minutes.tripDay(), minutes.tripFree(), free);
        return new AttendanceSimulateDryRunView(OaTexts.text(shift.getName()),
                AttendanceStageUtils.spanText(shift), grace, cardWindowOf(shift),
                evaluation.status().code(), AttendanceDailyStatusEnum.textOf(evaluation.status().code()),
                evaluation.lateMinutes(), evaluation.earlyMinutes(), evaluation.missCard(),
                leave != null, leavePortionOf(leave, date, free), false, false);
    }

    /** 假卡按时刻升序插入 (firstOnOf/lastOffOf 依赖升序扫描) */
    private static void insertSorted(List<AttendancePunchEntity> punches,
            AttendancePunchEntity candidate) {
        int at = 0;
        while (at < punches.size()
                && !punches.get(at).getPunchedAt().isAfter(candidate.getPunchedAt())) {
            at++;
        }
        punches.add(at, candidate);
    }

    /** 合成假卡 (不落库; source=7 仅词面对齐真打) */
    private static AttendancePunchEntity candidateOf(Long employeeId, LocalDate date,
            LocalDateTime effective, Integer punchType, int stageNo) {
        AttendancePunchEntity candidate = new AttendancePunchEntity();
        candidate.setEmployeeId(employeeId);
        candidate.setWorkDate(date);
        candidate.setPunchType(punchType);
        candidate.setPunchedAt(effective);
        candidate.setStageNo(stageNo);
        candidate.setSource(AttendanceConstants.PUNCH_SOURCE_SIMULATED);
        return candidate;
    }

    /** 已批假覆盖当日查询 (与日结引擎同款: 桥接账号缺失或无命中 = null, 多条命中取首) */
    private ApprovedLeaveRow approvedLeaveOf(EmployeeRow employee, LocalDate date) {
        if (employee.sysUserId() == null) {
            return null;
        }
        List<ApprovedLeaveRow> leaves =
                approvalRefMapper.approvedLeavesCovering(employee.sysUserId(), date);
        return leaves.isEmpty() ? null : leaves.get(0);
    }

    /** 冲抵档展示位 (1=整天 2=半天 3=小时假; 无已批假 null) */
    private static Integer leavePortionOf(ApprovedLeaveRow leave, LocalDate date,
            AttendanceLeaveUtils.LeaveFree free) {
        if (leave == null) {
            return null;
        }
        if (free.slot() == AttendanceConstants.LEAVE_FREE_TIME) {
            return AttendanceConstants.DAILY_PORTION_HOUR;
        }
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        return AttendanceLeaveUtils.dailyPortion(date, leave.startDate(), end,
                leave.startSlot(), leave.endSlot());
    }

    /** 免卡段 (V222 G3 半日档 + V300 小时假窗口, 与日结引擎同款): 非请假日 NONE (单源 AttendanceLeaveUtils.freeOf) */
    private static AttendanceLeaveUtils.LeaveFree freeOf(AttendanceShiftEntity shift,
            ApprovedLeaveRow leave, LocalDate date) {
        if (leave == null) {
            return AttendanceLeaveUtils.LeaveFree.of(AttendanceConstants.LEAVE_FREE_NONE);
        }
        LocalDate end = leave.endDate() == null ? leave.startDate() : leave.endDate();
        return AttendanceLeaveUtils.freeOf(shift.getWorkStart(), shift.getWorkEnd(), date,
                leave.startDate(), end, leave.startSlot(), leave.endSlot(), leave.ext());
    }

    /** 可打卡时段起~止词面 (缺列折空串) */
    private static String cardWindowOf(AttendanceShiftEntity shift) {
        if (shift.getCardStart() == null || shift.getCardEnd() == null) {
            return OaConstants.EMPTY;
        }
        return String.join(AttendanceConstants.SPAN_SEP, shift.getCardStart().toString(),
                shift.getCardEnd().toString());
    }

    /** 无锚预演视图 (noGroup = 未挂考勤组 / noShift = 休息班或非出勤日; 状态/分钟列折 null) */
    private static AttendanceSimulateDryRunView noAnchorView(boolean noGroup) {
        return new AttendanceSimulateDryRunView(OaConstants.EMPTY, OaConstants.EMPTY, null,
                OaConstants.EMPTY, null, OaConstants.EMPTY, null, null, null, false, null,
                noGroup, !noGroup);
    }

    /** source=7 清理范围 wrapper (select/delete 两走, 每次新造防复用串味) */
    private Wrapper<AttendancePunchEntity> simScope(CleanupScope scope) {
        return Wrappers.<AttendancePunchEntity>lambdaQuery()
                .eq(AttendancePunchEntity::getSource, AttendanceConstants.PUNCH_SOURCE_SIMULATED)
                .eq(scope.employeeId() != null, AttendancePunchEntity::getEmployeeId,
                        scope.employeeId())
                .ge(scope.from() != null, AttendancePunchEntity::getWorkDate, scope.from())
                .le(scope.to() != null, AttendancePunchEntity::getWorkDate, scope.to());
    }

    /** 日结行查询 (员工×归属日唯一) */
    private static Wrapper<AttendanceDailyEntity> dailyOf(Long employeeId, LocalDate date) {
        return Wrappers.<AttendanceDailyEntity>lambdaQuery()
                .eq(AttendanceDailyEntity::getEmployeeId, employeeId)
                .eq(AttendanceDailyEntity::getWorkDate, date)
                .last(OaConstants.SQL_LIMIT_ONE);
    }

    /** 组名词面 (组已删折空串) */
    private String groupNameOf(Long groupId) {
        AttendanceGroupEntity group = groupId == null ? null : queryService.findGroupOrNull(groupId);
        return group == null ? OaConstants.EMPTY : OaTexts.text(group.getName());
    }

    /** 员工行取行单行式 (同管理端补录: 全量行反查, 员工不存在 ATT-1010) */
    private EmployeeRow employeeRowOf(String rawEmployeeId) {
        Long employeeId = OrgIdUtils.parseOrNull(rawEmployeeId);
        Map<Long, EmployeeRow> employees = queryService.allEmployeeRows().stream().collect(
                Collectors.toMap(EmployeeRow::employeeId, row -> row, (a, b) -> a));
        return AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(employeeId == null ? null
                : employees.get(employeeId));
    }
}
