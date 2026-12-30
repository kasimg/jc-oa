package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper.ApprovedOvertimeRow;
import com.jc.oa.hros.attendance.service.support.AttendanceOvertimeSupport;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 加班入账写服务 (工资考勤全链刀② C1–C4 账务动作, 2026-11-14 打卡解禁线刀① 抽出单源):
 * ① 审批通过即时入账 (AttendanceOvertimeHandler 直调), ② 日结重算追溯入账 (OT08: 审批时
 * 没有下班卡不入账, 后补卡后任一次重算即补账)。两口径共用本类同一份分钟计算与按单幂等入口。
 * 入账不过月锁 (OT10); 分钟 ≤ 0 / 已入账 / 无下班卡 均不入。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceOvertimeCreditWriteService {

    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceApprovalRefMapper approvalRefMapper;

    /**
     * 按单入账: 当天班次锚 (工作日 / 休息日退组挂接班次) + 当日卡 → 分钟 → 调休转入 (按单幂等)。
     * 返回是否本次新入账。
     */
    @Transactional
    public boolean credit(Long employeeId, Long formId, LocalDate date, LocalTime start,
            LocalTime end) {
        var member = queryService.memberOfEmployee(employeeId);
        AttendanceGroupEntity group = member == null ? null
                : queryService.findGroupOrNull(member.getGroupId());
        AttendanceShiftEntity workShift = group == null ? null
                : calendarService.workShiftFor(group, employeeId, date);
        AttendanceShiftEntity anchor = workShift != null ? workShift
                : calendarService.punchShiftFor(group, employeeId, date);
        List<AttendancePunchEntity> punches = queryService.punchesOf(employeeId, date);
        var lastWindow = AttendanceStageUtils.lastWindow(anchor);
        var firstOn = lastWindow == null ? AttendanceStageUtils.firstAny(punches)
                : AttendanceStageUtils.firstOnOf(punches, 1);
        var lastOff = lastWindow == null ? AttendanceStageUtils.lastAny(punches)
                : AttendanceStageUtils.lastOffOf(punches, lastWindow.no());
        if (lastOff == null) {
            log.info(AttendanceArchiveConstants.LOG_OVERTIME_NO_OFF_CARD, formId, date);
            return false;
        }
        int minutes = AttendanceOvertimeSupport.minutes(workShift != null, anchor, start, end,
                firstOn, lastOff);
        if (adjustService.overtimeTransferMinutes(employeeId, date.getYear(), minutes, formId)) {
            log.info(AttendanceArchiveConstants.LOG_OVERTIME_CREDITED, formId, minutes);
            return true;
        }
        if (minutes > 0) {
            log.info(AttendanceArchiveConstants.LOG_OVERTIME_ALREADY, formId);
        }
        return false;
    }

    /**
     * 追溯入账 (OT08): 该日已批加班单逐张补账, 已入账/无时刻/无下班卡跳过 (无下班卡的等下次重算)。
     * 由日结重算逐日调用 —— 休息日加班无日结行, 故必须挂在重算循环而非日结建行处。返回新入账张数。
     */
    @Transactional
    public int catchUp(Long employeeId, Long sysUserId, LocalDate date) {
        if (sysUserId == null) {
            return 0;
        }
        int credited = 0;
        for (ApprovedOvertimeRow row : approvalRefMapper.approvedOvertimesOn(sysUserId, date)) {
            if (adjustService.hasOvertimeCredit(row.formId())) {
                continue;
            }
            Map<String, Object> ext = OaTexts.hasText(row.ext()) ? OaJsonb.readMap(row.ext())
                    : Map.of();
            LocalTime start = AttendanceOvertimeHandler.timeOf(
                    ext.get(AttendanceArchiveConstants.EXT_KEY_START_TIME));
            LocalTime end = AttendanceOvertimeHandler.timeOf(
                    ext.get(AttendanceArchiveConstants.EXT_KEY_END_TIME));
            if (start == null || end == null) {
                continue;
            }
            if (credit(employeeId, row.formId(), date, start, end)) {
                credited++;
            }
        }
        return credited;
    }
}
