package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.util.AttendanceAttributionUtils;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 加班按打卡计时纯函数 (工资考勤全链刀② C1–C5; 11-01 规则 C3/C4):
 * 工作日 = 申请开始时刻 → 当天下班卡 (超出申请结束时刻的部分不算; 下班卡早于申请开始 = 0);
 * 休息日/节假日 = 申请时段 ∩ 实际上下班卡 − 落在其中的午休 (读组挂接班次的休息段);
 * 按分钟计、不取整、无门槛 (C5)。单据无时刻 (旧载荷) 折 0 —— 加班唯一来源 = 带时刻的加班审批单。
 * 纯静态拆分件 (红线 16b 住 service/support/), 回写监听器与集成测试共用。
 *
 * <p>跨日口径 (2026-11-14 打卡解禁线刀②补遗, 与 {@link AttendanceAttributionUtils} 归属日同源):
 * 流水按 work_date 取, 归属日为 D 的凌晨界 (04:00) 前下班卡实发生在 D+1 —— 直接拿
 * {@code toLocalTime()} 与 D 当天的 start/end 比会把次日 01:00 卡当「当天凌晨」, 交集恒空 → 加班算 0。
 * 故全部折算到秒数轴计算, 界前下班卡 +1 天 (上班卡恒归自然日, 不加; 班次跨夜被写侧闸
 * ATT-1004 拒, 故界前下班卡恒为次日)。</p>
 */
public final class AttendanceOvertimeSupport {

    private static final long SECONDS_PER_DAY = Duration.ofDays(1).getSeconds();

    private AttendanceOvertimeSupport() {
    }

    /**
     * 加班分钟。
     * @param workday 当天是否出勤日 (有出勤班次)
     * @param shift   休息日计时用的班次 (休息段来源; 工作日不消费)
     * @param start   申请开始时刻 (空 = 0)
     * @param end     申请结束时刻 (空 = 0)
     * @param firstOn 当天最早上班卡 (休息日交集用; 空 = 0)
     * @param lastOff 当天最晚下班卡 (空 = 0 —— 下班卡未到不入账, C2/OT08)
     */
    public static int minutes(boolean workday, AttendanceShiftEntity shift, LocalTime start,
            LocalTime end, LocalDateTime firstOn, LocalDateTime lastOff) {
        if (start == null || end == null || !end.isAfter(start) || lastOff == null) {
            return 0;
        }
        long startSec = secondOf(start, false);
        long endSec = secondOf(end, false);
        long offSec = secondOf(lastOff.toLocalTime(), true);
        if (workday) {
            long capped = Math.min(offSec, endSec);
            return capped > startSec ? (int) Duration.ofSeconds(capped - startSec).toMinutes() : 0;
        }
        if (firstOn == null) {
            return 0;
        }
        long from = Math.max(secondOf(firstOn.toLocalTime(), false), startSec);
        long to = Math.min(offSec, endSec);
        if (to <= from) {
            return 0;
        }
        return (int) Duration.ofSeconds(to - from).toMinutes() - restOverlap(shift, from, to);
    }

    /** 时刻 → 归属日零点起的秒数 (offDuty 且落在凌晨界前 = 次日时刻, 加一天) */
    private static long secondOf(LocalTime time, boolean offDuty) {
        long second = time.toSecondOfDay();
        return offDuty && AttendanceAttributionUtils.beforeBoundary(time)
                ? second + SECONDS_PER_DAY : second;
    }

    /** 休息段与 [from, to] 的重叠分钟 (班次无休息段折 0; 同一秒数轴, 休息段本身不跨界) */
    private static int restOverlap(AttendanceShiftEntity shift, long from, long to) {
        if (shift == null || shift.getRestStart() == null || shift.getRestEnd() == null) {
            return 0;
        }
        long restFrom = Math.max(secondOf(shift.getRestStart(), false), from);
        long restTo = Math.min(secondOf(shift.getRestEnd(), false), to);
        return restTo > restFrom ? (int) Duration.ofSeconds(restTo - restFrom).toMinutes() : 0;
    }
}
