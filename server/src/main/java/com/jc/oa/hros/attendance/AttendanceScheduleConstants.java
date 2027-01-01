package com.jc.oa.hros.attendance;

import java.util.Set;

/**
 * 排班改造刀常量 (V485 来源扩展 + 休息班识别 + 导入上限), 独立于 AttendanceConstants (≤300 行闸).
 */
public final class AttendanceScheduleConstants {

    private AttendanceScheduleConstants() {
    }

    /** 新增排班来源词面 (1-3 见 AttendanceConstants) */
    public static final String TEXT_SOURCE_SELF = "自助选班";
    public static final String TEXT_SOURCE_IMPORT = "Excel导入";
    /** 排班导入文件上限 (10MB) */
    public static final long IMPORT_MAX_BYTES = 10L * 1024 * 1024;
    /** 排班导入单元格「休息」识别词面集 */
    public static final Set<String> REST_NAMES = Set.of("休息", "休", "休息班");
    /** 多个休息班时按名称精确择优的词面集 (Q22) */
    public static final Set<String> REST_SHIFT_NAMES = Set.of("休息", "休息班");
    /** 排班来源: 4 App自助选班 / 5 Excel导入 */
    public static final int SOURCE_SELF = 4;
    public static final int SOURCE_IMPORT = 5;
}
