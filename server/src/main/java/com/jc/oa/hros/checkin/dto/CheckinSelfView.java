package com.jc.oa.hros.checkin.dto;

import java.util.List;

/**
 * 打卡页总览行 (GET /api/checkin/self): 服务端时间 + 今日班次锚 + 当日请假免卡段 + 打卡点台账 +
 * 是否已有人脸底片 + 今日记录。faceReady = 已有底片; 首次打卡会自动采集,
 * 页面据此提示「首次打卡将采集人脸底片」; shift = 今日班次锚 (null = 未挂考勤组);
 * leaveFreeSlot = 当日已批假免卡段 (V222 G3 / V281, AttendanceConstants.LEAVE_FREE_* 值域:
 * 1 无假 / 2 整天假 / 3 免上午〔下午返岗〕 / 4 免下午〔上午在岗, 中午可打离岗卡〕 / 5 班中假窗〔离岗+返岗〕),
 * App 圆钮据此出提示词面。leaveFreeFrom/To = 班中假窗起止时刻 HH:mm (仅 slot=5 非空, 圆钮返岗卡推荐用)。
 */
public record CheckinSelfView(
        String serverTime,
        String workDate,
        CheckinShiftView shift,
        Integer leaveFreeSlot,
        String leaveFreeFrom,
        String leaveFreeTo,
        Boolean faceReady,
        Boolean photoRequired,
        String locationProvider,
        List<CheckinCardPointView> points,
        List<CheckinTodayView> today,
        Integer attendanceType,
        Boolean selfShiftEditable,
        Boolean selfShiftSelected,
        Long selfShiftId,
        /** 当前排班制考勤组可自选的工作班 (按组配置过滤, 空配置 = 全部工作班; 非排班制组为空表) */
        List<CheckinSelfShiftOptionView> selfShiftOptions) {
}
