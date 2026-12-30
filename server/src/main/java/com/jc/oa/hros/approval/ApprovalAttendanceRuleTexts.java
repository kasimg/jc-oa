package com.jc.oa.hros.approval;

/**
 * 审批×考勤规则词表 (工资考勤全链刀② B2/B3/C1/C3; 自 ApprovalConstants 分文件防 300 行, 同域多文件 红线 21):
 * 请假/加班单 ext 键、余额预检与调休提示文案、@Param 名。两域各自常量不互 import (ext 键字面契约同形)。
 */
public final class ApprovalAttendanceRuleTexts {

    // ==== ext JSON 键 (请假 hours 小时假 / 加班·公出·出差 startTime·endTime HH:mm) ====
    public static final String EXT_KEY_HOURS = "hours";
    public static final String EXT_KEY_START_TIME = "startTime";
    public static final String EXT_KEY_END_TIME = "endTime";
    /** 服务端算好的实际分钟数 (公出/出差/加班/请假; 无时刻不写 —— D38 过渡期) */
    public static final String EXT_KEY_DURATION_MINUTES = "durationMinutes";
    /** 按天请假日历天数 (切片2; 半天档 0.5 —— 详情「X 天」显示用, 按小时假种不写) */
    public static final String EXT_KEY_DURATION_DAYS = "durationDays";

    // ==== MyBatis @Param 名 ====
    public static final String STAT_YEAR = "statYear";
    public static final String LEAVE_TYPE = "leaveType";

    /** 请事假有调休余额时的提示 (C3/C9: 只提示不自动扣; %s = 剩余分钟) */
    public static final String HINT_USE_COMPENSATORY_FIRST = "您当前有调休余额 %s 分钟，建议先请调休假";
    /** 余额文案: 天 / 分钟 */
    public static final String TEXT_DAYS_TEMPLATE = "%s 天";
    public static final String TEXT_MINUTES_TEMPLATE = "%s 分钟";
    /** 假种词面兜底 (字典查无) */
    public static final String TEXT_LEAVE_FALLBACK = "该假种";

    private ApprovalAttendanceRuleTexts() {
    }
}
