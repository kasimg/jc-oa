package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendancePlanRunRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlanSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleSetRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceSchedulePlanEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceSchedulePlanMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;

/**
 * 排班写服务 (V148 刀4): 手动设班/清班 (revive 幂等铺位, source=1) + 周期计划 upsert +
 * 铺排执行 (启用计划×组成员, 按周循环物化未来 N 周, source=2, 重铺覆盖)。
 * 组闸: 只对排班制组 (attendance_type=2, ATT-1077)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceScheduleWriteService {

    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendanceSchedulePlanMapper planMapper;
    private final AttendanceCalendarService calendarService;
    private final AttendanceQueryService queryService;
    private final AttendancePlanRunValidator planRunValidator;
    private final AttendanceScheduleWriteValidator writeValidator;

    /** 手动设班/清班: 员工现组闸 (排班制) → 逐日 revive (shiftId 空 = 软删清班) */
    @Transactional
    public int setSchedule(AttendanceScheduleSetRequest req) {
        Long employeeId = requireEmployee(req.employeeId());
        Long groupId = requireScheduledGroup(employeeId);
        LocalDate from = requireDate(req.startDate());
        LocalDate to = OaTexts.hasText(req.endDate()) ? requireDate(req.endDate()) : from;
        if (to.isBefore(from)) {
            throw AttendanceErrorCode.SCHEDULE_RANGE_INVALID.of(
                    String.format(AttendanceConstants.TEXT_SCHEDULE_RANGE, to, from));
        }
        Long shiftId = OrgIdUtils.parseOrNull(req.shiftId());
        if (shiftId != null) {
            AttendanceErrorCode.SHIFT_NOT_FOUND.require(calendarService.shiftById(shiftId));
        }
        writeValidator.requirePeriodOpen(queryService.findGroupOrNull(groupId), from, to);
        int count = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            upsertDay(employeeId, date, shiftId, groupId,
                    AttendanceConstants.SCHEDULE_SOURCE_MANUAL, false);
            count++;
        }
        return count;
    }

    /** 调换班回写口 (监听器消费): 改某员工某日班次 (source=3), 幂等 upsert;
     *  目标班次存在闸照 setSchedule (悬空 shiftId 落矩阵会致日结缺锚清行, 拒即整单审批回滚) */
    @Transactional
    public void exchangeShift(Long employeeId, LocalDate workDate, Long targetShiftId,
            Long groupId) {
        AttendanceErrorCode.SHIFT_NOT_FOUND.require(calendarService.shiftById(targetShiftId));
        writeValidator.requirePeriodOpen(queryService.findGroupOrNull(groupId), workDate, workDate);
        upsertDay(employeeId, workDate, targetShiftId, groupId,
                AttendanceConstants.SCHEDULE_SOURCE_EXCHANGE, false);
    }

    /** 周期计划 upsert: 组闸 → 序列 7 位闸 → 落库; 返回计划 id */
    @Transactional
    public Long savePlan(AttendanceSchedulePlanSaveRequest req) {
        Long groupId = OrgIdUtils.parseOrNull(req.groupId());
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(groupId));
        requireScheduledGroupType(group);
        List<Long> seq = parseSeq(req.shiftSeq());
        Long planId = OrgIdUtils.parseOrNull(req.id());
        AttendanceSchedulePlanEntity entity = planId == null ? null : planMapper.selectById(planId);
        if (planId != null && entity == null) {
            throw AttendanceErrorCode.PLAN_NOT_FOUND.of();
        }
        boolean isNew = entity == null;
        if (isNew) {
            entity = new AttendanceSchedulePlanEntity();
            entity.setGroupId(groupId);
        }
        entity.setName(OaTexts.text(OaTexts.trim(req.name())));
        entity.setShiftSeq(OaJsonb.write(seq));
        entity.setStartDate(requireDate(req.startDate()));
        entity.setEnabled(req.enabled() == null || req.enabled());
        if (isNew) {
            planMapper.insert(entity);
        } else {
            planMapper.updateById(entity);
        }
        return entity.getId();
    }

    /** 删除计划 (软删; 已铺排的矩阵行不回滚 —— 铺排是物化不是引用) */
    @Transactional
    public void deletePlan(String rawId) {
        AttendanceSchedulePlanEntity plan = AttendanceErrorCode.PLAN_NOT_FOUND.require(
                planMapper.selectById(OrgIdUtils.parseOrNull(rawId)));
        planMapper.deleteById(plan.getId());
    }

    /**
     * 铺排执行: 启用计划 × 组在册成员, 自生效周起铺 weeks 周 (source=2, 覆盖周期铺排格;
     * 手动改班与已批调换班格不覆盖 —— 2026-11-01 缺陷 F13)。
     * 返回物化格数 (人数×天数, 清班格不计)。
     */
    @Transactional
    public int runPlan(AttendancePlanRunRequest req) {
        AttendanceSchedulePlanEntity plan = AttendanceErrorCode.PLAN_NOT_FOUND.require(
                planMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        int weeks = planRunValidator.weeksOrReject(req.weeks());
        List<Long> seq = parseSeq(plan.getShiftSeq());
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(plan.getGroupId()));
        requireScheduledGroupType(group);
        LocalDate monday = plan.getStartDate().minusDays(
                plan.getStartDate().getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue());
        LocalDate planEnd = monday.plusDays(weeks * 7L - 1);
        writeValidator.requirePeriodOpen(group, monday, planEnd);
        Long restShiftId = seq.contains(null)
                ? writeValidator.requirePlanRestShift(group).getId() : null;
        List<Long> memberIds = queryService.membersOf(group.getId()).stream()
                .map(AttendanceGroupMemberEntity::getEmployeeId)
                .toList();
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = queryService.allEmployeeRows()
                .stream().collect(Collectors.toMap(
                        AttendanceEmployeeRefMapper.EmployeeRow::employeeId, r -> r, (a, b) -> a));
        int count = 0;
        for (Long employeeId : memberIds) {
            AttendanceEmployeeRefMapper.EmployeeRow row = employees.get(employeeId);
            if (row == null || row.workStatus() < AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                    || row.workStatus() > AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
                continue; // 非在职成员不铺 (批量口径静默跳过, 同组保存部门展开; 单人 set 走 ATT-1079 显式拒)
            }
            for (int w = 0; w < weeks; w++) {
                for (int d = 0; d < 7; d++) {
                    Long dayShiftId = seq.get(d) == null ? restShiftId : seq.get(d);
                    upsertDay(employeeId, monday.plusDays(w * 7L + d), dayShiftId, group.getId(),
                            AttendanceConstants.SCHEDULE_SOURCE_PLAN, true);
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 单日 upsert (shiftId 空 = 软删清班并记来源; 幂等): 设班走 mapper.revive 一体化复活+更新
     * (活跃行与已删行同一路径, 免「已删行 update 后仍不可见」坑);
     * manualProtect = 铺排口径 (F13): 同键最新一行 (含手动清班) 来源为手动/调换班 → 整格跳过。
     */
    private void upsertDay(Long employeeId, LocalDate date, Long shiftId, Long groupId,
            int source, boolean manualProtect) {
        if (manualProtect && isManualCell(employeeId, date)) {
            return;
        }
        if (shiftId == null) {
            scheduleMapper.softClear(employeeId, date, source);
            return;
        }
        int revived = scheduleMapper.revive(employeeId, date, shiftId, groupId, source);
        if (revived == 0) {
            AttendanceScheduleEntity entity = new AttendanceScheduleEntity();
            entity.setEmployeeId(employeeId);
            entity.setWorkDate(date);
            entity.setShiftId(shiftId);
            entity.setGroupId(groupId);
            entity.setSource(source);
            scheduleMapper.insert(entity);
        }
    }

    /** 人工格 (F13 扩展): 非周期铺排写入格 (手动/调换班/自助/导入, 含已清行) 铺排不覆盖 */
    private boolean isManualCell(Long employeeId, LocalDate date) {
        Integer latest = scheduleMapper.latestSource(employeeId, date);
        return latest != null && latest != AttendanceConstants.SCHEDULE_SOURCE_PLAN;
    }

    /** 员工在册 + 在职闸 (排班入口; 查无 ATT-1010 / 非在职 ATT-1079 —— 离职/待入职不发未来排班) */
    private Long requireEmployee(String rawId) {
        Long employeeId = OrgIdUtils.parseOrNull(rawId);
        AttendanceEmployeeRefMapper.EmployeeRow row = employeeId == null ? null
                : queryService.allEmployeeRows().stream()
                        .filter(r -> employeeId.equals(r.employeeId()))
                        .findFirst().orElse(null);
        if (row == null) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(rawId));
        }
        if (row.workStatus() < AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                || row.workStatus() > AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_ON_DUTY.of(row.empName());
        }
        return employeeId;
    }

    /** 员工现挂组 (排班制闸; 未挂组 ATT-1033) */
    private Long requireScheduledGroup(Long employeeId) {
        AttendanceGroupMemberEntity member =
                queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = AttendanceErrorCode.EMPLOYEE_NO_GROUP.require(
                member == null ? null : queryService.findGroupOrNull(member.getGroupId()));
        requireScheduledGroupType(group);
        return group.getId();
    }

    /** 排班制组闸 (ATT-1077) */
    private void requireScheduledGroupType(AttendanceGroupEntity group) {
        if (!Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType())) {
            throw AttendanceErrorCode.SCHEDULE_GROUP_TYPE_INVALID.of(
                    OaTexts.text(group.getName()));
        }
    }

    /** 周循环序列解析闸 (7 位; 班次存在性; 休位占位 0 折 null) */
    private List<Long> parseSeq(String raw) {
        List<String> raws = OaJsonb.readStrList(OaTexts.text(raw));
        if (raws.size() != 7) {
            throw AttendanceErrorCode.PLAN_SEQ_INVALID.of();
        }
        List<Long> seq = new ArrayList<>();
        for (String item : raws) {
            boolean rest = OaTexts.hasText(item)
                    && !AttendanceConstants.SEQ_REST_PLACEHOLDER.equals(OaTexts.trim(item));
            Long shiftId = rest ? OrgIdUtils.parseOrNull(item) : null;
            if (rest) {
                AttendanceErrorCode.SHIFT_NOT_FOUND.require(calendarService.shiftById(shiftId));
            }
            seq.add(shiftId);
        }
        return seq;
    }

    private LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(OaTexts.text(raw));
        }
        return date;
    }
}
