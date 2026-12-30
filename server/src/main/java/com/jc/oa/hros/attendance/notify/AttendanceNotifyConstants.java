package com.jc.oa.hros.attendance.notify;

/**
 * 考勤月度确认通知: 模板 key / 变量名 / 变量界面标签与示例 (与 V190 迁移逐字对应)。
 *
 * <p>「发送确认邀请」与「提醒未确认」两文案独立成模板, 管理端可分别改;
 * 直投时代的 TEXT_CONFIRM_* 拼装常量随收编退役。</p>
 */
public final class AttendanceNotifyConstants {

    /** 发送确认邀请 → 某月全部月行员工 */
    public static final String TPL_CONFIRM_INVITE = "attendance_confirm_invite";
    /** 提醒未确认 → 某月 confirm_status=0 的员工 */
    public static final String TPL_CONFIRM_REMIND = "attendance_confirm_remind";

    /** 变量名 (英文; 前端显示 LABEL_*) */
    public static final String VAR_YEAR = "year";
    public static final String VAR_MONTH = "month";

    /** 变量界面标签 */
    public static final String LABEL_YEAR = "统计年份";
    public static final String LABEL_MONTH = "统计月份";

    /** 变量示例 (前端编辑/预览用) */
    public static final String SAMPLE_YEAR = "2026";
    public static final String SAMPLE_MONTH = "10";

    private AttendanceNotifyConstants() {
    }
}
