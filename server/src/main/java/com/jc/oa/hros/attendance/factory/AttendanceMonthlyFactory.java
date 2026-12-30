package com.jc.oa.hros.attendance.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyAdjustLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import org.springframework.stereotype.Component;

/**
 * 考勤月报封账留痕造行单源 (2026-11-14 打卡解禁线刀①自 {@link AttendanceFactory} 抽出防超 300 行;
 * 照 {@link AttendanceCalendarFactory} 先例, 红线 E20 new + set 住 factory/)。
 * 仅封账/改判留痕行 (V202 append-only); 月汇总行与余额/日结/打卡族仍在 AttendanceFactory。
 */
@Component
public class AttendanceMonthlyFactory {

    /**
     * 月报封账/改判留痕行 (V202 append-only; action 1封账/2落档/3解封/4改判, 改判带 field/old/new,
     * 其余三列 null; remark 已由 Validator 闸非空或调用方给默认文案)。
     */
    public AttendanceMonthlyAdjustLogEntity archiveLog(AttendanceMonthlyEntity monthly, int action,
            String field, String oldValue, String newValue, String remark, Long operatorUserId) {
        AttendanceMonthlyAdjustLogEntity log = new AttendanceMonthlyAdjustLogEntity();
        log.setMonthlyId(monthly.getId());
        log.setEmployeeId(monthly.getEmployeeId());
        log.setStatYear(monthly.getStatYear());
        log.setStatMonth(monthly.getStatMonth());
        log.setAction(action);
        log.setField(field);
        log.setOldValue(oldValue);
        log.setNewValue(newValue);
        log.setRemark(OaTexts.text(remark));
        log.setOperatorUserId(operatorUserId);
        return log;
    }
}
