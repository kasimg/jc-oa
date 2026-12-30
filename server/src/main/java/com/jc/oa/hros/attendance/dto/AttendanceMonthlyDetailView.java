package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 单人月明细 = 月汇总行 + 当月日结行 (归属日倒序, 与 /dailies 面板同源复用 dailyPage)。
 * 行窗上限走 OaConstants.PAGE_MAX_SIZE (自然月 ≤31 行, 演示量级一页兜住〔自研定案, 不做二次分页〕)。
 * missingDays (刀 A 缺日结指标): 日历应出勤天数 − 实际日结行数, 读时派生不入库; 0 = 不占位。
 */
public record AttendanceMonthlyDetailView(
        AttendanceMonthlyView monthly,
        List<AttendanceDailyView> days,
        int missingDays) {
}
