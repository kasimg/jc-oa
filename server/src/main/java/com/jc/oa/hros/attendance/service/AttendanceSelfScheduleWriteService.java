package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendancePunchMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * App 自助选班写服务: 排班制组当天为空/本人自选时选工作班并写排班矩阵 (source=4),
 * 首次打卡前可改选/清空; 当天已有考勤打卡流水后锁定; HR 排班/计划/导入/调换班格不覆盖。
 * 只写 hros_att_schedule, 不动日结/月报/考勤规则 (自选后由既有日结按新班次锚计算)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceSelfScheduleWriteService {

    private final AttendanceQueryService queryService;
    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendancePunchMapper punchMapper;
    private final AttendanceScheduleWriteValidator writeValidator;
    private final AttendanceSelfScheduleValidator selfValidator;

    /** 选班/改选/清空 (rawShiftId 空 = 清空本人自选行); 仅操作服务器当天 */
    @Transactional
    public void selectTodayShift(long employeeId, String rawShiftId) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = selfValidator.requireScheduledGroup(member, employeeId,
                queryService);
        LocalDate today = OaTime.today();
        writeValidator.requirePeriodOpen(group, today, today);
        AttendanceShiftEntity shift = selfValidator.requireWorkShift(rawShiftId, group);
        AttendanceScheduleEntity current = activeRow(employeeId, today);
        selfValidator.requireSelfOwned(current);
        if (current != null) {
            selfValidator.requireNoPunchToday(punchCount(employeeId, today));
            if (shift == null) {
                scheduleMapper.softClear(employeeId, today,
                        AttendanceScheduleConstants.SOURCE_SELF);
                return;
            }
        }
        if (shift == null) {
            return;
        }
        int revived = scheduleMapper.revive(employeeId, today, shift.getId(), group.getId(),
                AttendanceScheduleConstants.SOURCE_SELF);
        if (revived == 0) {
            AttendanceScheduleEntity entity = new AttendanceScheduleEntity();
            entity.setEmployeeId(employeeId);
            entity.setWorkDate(today);
            entity.setShiftId(shift.getId());
            entity.setGroupId(group.getId());
            entity.setSource(AttendanceScheduleConstants.SOURCE_SELF);
            scheduleMapper.insert(entity);
        }
    }

    private AttendanceScheduleEntity activeRow(long employeeId, LocalDate date) {
        return scheduleMapper.selectOne(Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                .eq(AttendanceScheduleEntity::getEmployeeId, employeeId)
                .eq(AttendanceScheduleEntity::getWorkDate, date)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    private long punchCount(long employeeId, LocalDate date) {
        return punchMapper.selectCount(Wrappers.<AttendancePunchEntity>lambdaQuery()
                .eq(AttendancePunchEntity::getEmployeeId, employeeId)
                .eq(AttendancePunchEntity::getWorkDate, date));
    }
}