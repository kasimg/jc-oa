package com.jc.oa.hros.attendance.util;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 年资档解析纯函数 (V146, 住 util/): seniorityTiers JSON → 数值对列表;
 * 读侧容错 (脏档跳过), 写侧形状闸在 AttendanceLeaveSchemaWriteService (ATT-1068)。
 */
public final class AttendanceSchemaTierParser {

    private AttendanceSchemaTierParser() {
    }

    /** 解析 (minYears 升序输出; 脏值跳过不炸列表) */
    public static List<AttendanceLeaveSchemaView.SeniorityTier> parse(String raw) {
        List<AttendanceLeaveSchemaView.SeniorityTier> tiers = new ArrayList<>();
        if (!OaTexts.hasText(raw)) {
            return tiers;
        }
        for (Map<String, Object> item : OaJsonb.readList(raw)) {
            Integer minYears = intOf(item.get(AttendanceConstants.TIER_KEY_MIN_YEARS));
            BigDecimal days = decimalOf(item.get(AttendanceConstants.TIER_KEY_DAYS));
            if (minYears != null && days != null) {
                tiers.add(new AttendanceLeaveSchemaView.SeniorityTier(minYears, days));
            }
        }
        return tiers;
    }

    private static Integer intOf(Object raw) {
        return raw == null ? null : OaTexts.intOr(String.valueOf(raw), null);
    }

    private static BigDecimal decimalOf(Object raw) {
        return raw == null ? null : OaTexts.num(String.valueOf(raw));
    }
}
