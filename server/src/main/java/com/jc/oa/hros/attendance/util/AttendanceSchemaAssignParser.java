package com.jc.oa.hros.attendance.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 非年假方案员工/年度天数 JSONB 读侧解析 (V348): 脏项跳过不炸列表;
 * 写侧形状闸在 AttendanceLeaveSchemaValidator。
 */
public final class AttendanceSchemaAssignParser {

    private AttendanceSchemaAssignParser() {
    }

    /** employeeIds JSONB → 员工 id 列表 (去重保序, 脏项跳过) */
    public static List<Long> parseEmployeeIds(String raw) {
        List<Long> out = new ArrayList<>();
        for (Object item : OaJsonb.readAnyList(OaTexts.text(raw))) {
            Long id = OaTexts.longOr(OaTexts.trim(String.valueOf(item)), null);
            if (id != null && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /** yearDays JSONB → 年度天数列表 (year 升序, 脏项跳过) */
    public static List<AttendanceLeaveSchemaView.YearDays> parseYearDays(String raw) {
        List<AttendanceLeaveSchemaView.YearDays> out = new ArrayList<>();
        if (!OaTexts.hasText(raw)) {
            return out;
        }
        for (Map<String, Object> item : OaJsonb.readList(raw)) {
            Integer year = item.get(AttendanceLeaveSchemaConstants.YEAR_DAY_KEY_YEAR) == null ? null
                    : OaTexts.intOr(String.valueOf(item.get(AttendanceLeaveSchemaConstants.YEAR_DAY_KEY_YEAR)),
                    null);
            BigDecimal days = OaTexts.num(item.get(AttendanceLeaveSchemaConstants.YEAR_DAY_KEY_DAYS));
            if (year != null && days != null) {
                out.add(new AttendanceLeaveSchemaView.YearDays(year, days));
            }
        }
        out.sort(Comparator.comparing(AttendanceLeaveSchemaView.YearDays::year));
        return out;
    }
}