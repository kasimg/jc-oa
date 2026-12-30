package com.jc.oa.hros.attendance.util;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import java.util.List;
import org.springframework.util.CollectionUtils;

/**
 * 组工作日位图纯函数 (2026-11-14 打卡解禁线刀①自 {@link AttendanceStageUtils} 抽出防超 300 行):
 * 周序号列表 ↔ 位图 (bit0=周一 .. bit6=周日), 组保存 (本周/下周位图) 写侧单源。
 */
public final class AttendanceWorkdayUtils {

    private AttendanceWorkdayUtils() {
    }

    /** 周序号列表 → 位图 (bit0=周一; 值域 1~7, 空列表/元素非法 ATT-1006) */
    public static int workdayBitmap(List<Integer> workdays) {
        if (CollectionUtils.isEmpty(workdays)) {
            throw AttendanceErrorCode.WORKDAYS_INVALID.of();
        }
        int bitmap = 0;
        for (Integer day : workdays) {
            if (day == null || day < AttendanceConstants.WEEKDAY_MIN
                    || day > AttendanceConstants.WEEKDAY_MAX) {
                throw AttendanceErrorCode.WORKDAYS_INVALID.of();
            }
            bitmap |= 1 << (day - 1);
        }
        return bitmap;
    }

    /** 可空周序号列表 → 位图 (空列表/空值折 null, 双周下周位图未传语义) */
    public static Integer workdayBitmapOptional(List<Integer> workdays) {
        return CollectionUtils.isEmpty(workdays) ? null : workdayBitmap(workdays);
    }
}
