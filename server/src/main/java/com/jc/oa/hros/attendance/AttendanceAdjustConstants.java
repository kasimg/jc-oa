package com.jc.oa.hros.attendance;

/**
 * 日级调整层常量 (刀 E, 设计定案 21⑥; 同域 Constants 多文件, 照 BalanceAdjust 分家先例):
 * 读键 / 写权限点 / source 值域与词面。
 */
public final class AttendanceAdjustConstants {

    // ==== 读键 (GET /api/attendance/* 响应壳 @PolicyKey 引用) ====
    /** 人×日考勤矩阵 (行=人 列=日格状态/班次/调整标记) */
    public static final String KEY_MATRIX = "attendanceMatrix";
    /** 日级调整留痕 (▲历史浮层数据源) */
    public static final String KEY_DAILY_ADJUST_LOGS = "attendanceDailyAdjustLogs";

    /** 日级调整写点 (状态层 adjustDay; 排班层 setDayShift 走既有 SCHEDULE_EDIT_POINT) */
    public static final String ADJUST_EDIT_POINT = "attendance.adjust.edit";

    /** 调整来源 source 值域 (hros_att_daily_adjust.source): 1矩阵手改 / 2审批回写 */
    public static final int ADJUST_SOURCE_MANUAL = 1;
    public static final int ADJUST_SOURCE_APPROVAL = 2;
    /** source 请求词面 (Facade 入参判别) */
    public static final String SOURCE_MANUAL = "manual";
    public static final String SOURCE_APPROVAL = "approval";
    /** source 展示文案 (留痕读口) */
    public static final String TEXT_ADJUST_SOURCE_MANUAL = "矩阵手改";
    public static final String TEXT_ADJUST_SOURCE_APPROVAL = "审批回写";

    private AttendanceAdjustConstants() {
    }
}
