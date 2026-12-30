package com.jc.oa.hros.attendance.dto;

/**
 * POST /api/attendance/simulate/dry-run 响应视图 (V218 预演, 不落库)。
 * 未挂组 (noGroup) / 无班次锚〔休息班或非出勤日〕(noShift) 时班次列折空串、状态/分钟列折 null;
 * leaveCovering = 已批假覆盖当日, leavePortion: 1=整天覆盖 / 2=半天覆盖 / 3=小时假 (V300)
 * (展示口径: 半天假免打卡半边 = 离岗、照打半边 = 返岗; 小时假窗外按卡判); cardWindow = 可打卡时段起~止词面。
 */
public record AttendanceSimulateDryRunView(
        String shiftName,
        String shiftSpan,
        Integer graceMinutes,
        String cardWindow,
        Integer statusCode,
        String statusText,
        Integer lateMinutes,
        Integer earlyMinutes,
        Boolean missCard,
        Boolean leaveCovering,
        Integer leavePortion,
        Boolean noGroup,
        Boolean noShift) {
}
