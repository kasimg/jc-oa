package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleLeaveView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleLeavesView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlanView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlansView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulesView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceSchedulePlanEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceSchedulePlanMapper;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.handler.OaJsonb;

/**
 * 排班读服务 (V148): 排班表 (日期区间×组/人) + 周期计划列表; 分页不做
 * (区间×人数演示量级)。人名/班次词面维表反查拼列 (红线 D19b)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceScheduleQueryService {

    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendanceSchedulePlanMapper planMapper;
    private final AttendanceCalendarService calendarService;
    private final AttendanceQueryService queryService;
    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final OrgDataScopeService dataScope;

    /** 排班表: from 缺省折本周一, to 缺省 = from+6; groupId/employeeId 可选; 日期升序 */
    public AttendanceSchedulesView schedules(String from, String to, String groupId,
            String employeeId) {
        LocalDate[] range = resolveRange(from, to);
        LocalDate fromDate = range[0];
        LocalDate toDate = range[1];
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new AttendanceSchedulesView(List.of());
        }
        List<AttendanceScheduleEntity> rows = scheduleMapper.selectList(
                Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                        .ge(AttendanceScheduleEntity::getWorkDate, fromDate)
                        .le(AttendanceScheduleEntity::getWorkDate, toDate)
                        .in(visible != null, AttendanceScheduleEntity::getEmployeeId, visible)
                        .eq(OrgIdUtils.parseOrNull(groupId) != null,
                                AttendanceScheduleEntity::getGroupId,
                                OrgIdUtils.parseOrNull(groupId))
                        .eq(OrgIdUtils.parseOrNull(employeeId) != null,
                                AttendanceScheduleEntity::getEmployeeId,
                                OrgIdUtils.parseOrNull(employeeId))
                        .orderByAsc(AttendanceScheduleEntity::getWorkDate)
                        .orderByAsc(AttendanceScheduleEntity::getEmployeeId));
        Map<Long, String> names = queryService.allEmployeeRows().stream().collect(
                Collectors.toMap(AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
        List<AttendanceScheduleView> views = rows.stream()
                .map(s -> {
                    AttendanceShiftEntity shift = calendarService.shiftById(s.getShiftId());
                    return new AttendanceScheduleView(s.getId(), s.getEmployeeId(),
                            names.getOrDefault(s.getEmployeeId(), OaConstants.EMPTY),
                            s.getWorkDate().toString(), s.getShiftId(),
                            shift == null ? OaConstants.EMPTY : OaTexts.text(shift.getName()),
                            AttendanceStageUtils.spanText(shift), s.getGroupId(), s.getSource(),
                            sourceText(s.getSource()));
                })
                .toList();
        return new AttendanceSchedulesView(views);
    }

    /** 已批假单覆盖 (V149 网格「请假显假种」): 区间重叠行全量, 假种词面表字典优先枚举兜底;
     *  employeeId 可选 (门户自助只取自己, 同 /schedules 口径) */
    public AttendanceScheduleLeavesView leaves(String from, String to, String employeeId) {
        LocalDate fromDate = OaTime.parseDate(from);
        LocalDate toDate = OaTime.parseDate(to);
        if (fromDate == null) {
            fromDate = OaTime.today();
        }
        if (toDate == null || toDate.isBefore(fromDate)) {
            toDate = fromDate.plusDays(6);
        }
        Long empId = OrgIdUtils.parseOrNull(employeeId);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new AttendanceScheduleLeavesView(List.of());
        }
        Map<Integer, String> typeTexts = leaveTypeMapper.selectList(
                        Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()).stream()
                .collect(Collectors.toMap(AttendanceLeaveTypeEntity::getCode,
                        AttendanceLeaveTypeEntity::getName, (a, b) -> a));
        List<AttendanceScheduleLeaveView> views = approvalRefMapper
                .leaveOverlaps(fromDate, toDate).stream()
                .filter(r -> empId == null || r.employeeId() == empId)
                .filter(r -> visible == null || visible.contains(r.employeeId()))
                .map(r -> new AttendanceScheduleLeaveView(r.employeeId(), r.leaveType(),
                        typeTexts.getOrDefault(r.leaveType(),
                                AttendanceLeaveTypeEnum.textOf(r.leaveType())),
                        r.startDate().toString(), r.endDate().toString()))
                .toList();
        return new AttendanceScheduleLeavesView(views);
    }

    /** 周期计划列表 (组可选筛选; id 升序) */
    public AttendanceSchedulePlansView plans(String groupId) {
        List<AttendanceSchedulePlanEntity> rows = planMapper.selectList(
                Wrappers.<AttendanceSchedulePlanEntity>lambdaQuery()
                        .eq(OrgIdUtils.parseOrNull(groupId) != null,
                                AttendanceSchedulePlanEntity::getGroupId,
                                OrgIdUtils.parseOrNull(groupId))
                        .orderByAsc(AttendanceSchedulePlanEntity::getId));
        return new AttendanceSchedulePlansView(rows.stream().map(this::toPlanView).toList());
    }

    /** 计划行视图 (组名/序列反查拼列; 序列解析容错走 TierParser 同族 readStrList) */
    private AttendanceSchedulePlanView toPlanView(AttendanceSchedulePlanEntity p) {
        AttendanceGroupEntity group = queryService.findGroupOrNull(p.getGroupId());
        List<Long> seq = OaJsonb
                .readStrList(OaTexts.text(p.getShiftSeq())).stream()
                .map(item -> OaTexts.hasText(item) && !AttendanceConstants.SEQ_REST_PLACEHOLDER.equals(OaTexts.trim(item))
                        ? OrgIdUtils.parseOrNull(item) : null)
                .toList();
        return new AttendanceSchedulePlanView(p.getId(), p.getGroupId(),
                group == null ? OaConstants.EMPTY : OaTexts.text(group.getName()),
                OaTexts.text(p.getName()), seq,
                p.getStartDate() == null ? OaConstants.EMPTY : p.getStartDate().toString(),
                Boolean.TRUE.equals(p.getEnabled()));
    }

    /** 排班来源词面 */
    private String sourceText(Integer source) {
        if (source == null) {
            return OaConstants.EMPTY;
        }
        return switch (source) {
            case AttendanceConstants.SCHEDULE_SOURCE_MANUAL -> AttendanceConstants.TEXT_SOURCE_MANUAL;
            case AttendanceConstants.SCHEDULE_SOURCE_PLAN -> AttendanceConstants.TEXT_SOURCE_PLAN;
            case AttendanceConstants.SCHEDULE_SOURCE_EXCHANGE -> AttendanceConstants.TEXT_SOURCE_EXCHANGE;
            case AttendanceScheduleConstants.SOURCE_SELF -> AttendanceScheduleConstants.TEXT_SOURCE_SELF;
            case AttendanceScheduleConstants.SOURCE_IMPORT -> AttendanceScheduleConstants.TEXT_SOURCE_IMPORT;
            default -> OaConstants.EMPTY;
        };
    }

    /** from 缺省折当日 (调用侧口径本周一由前端补), to 缺省/倒挂 = from+6 */
    private static LocalDate[] resolveRange(String from, String to) {
        LocalDate fromDate = OaTime.parseDate(from);
        if (fromDate == null) {
            fromDate = OaTime.today();
        }
        LocalDate toDate = OaTime.parseDate(to);
        if (toDate == null || toDate.isBefore(fromDate)) {
            toDate = fromDate.plusDays(6);
        }
        return new LocalDate[]{fromDate, toDate};
    }
}
