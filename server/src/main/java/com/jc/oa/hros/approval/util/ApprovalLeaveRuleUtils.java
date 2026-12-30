package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalLeaveRuleTexts;
import java.util.Map;

/**
 * 假种规则参数解析纯函数 (配给刀③, 住 util/): hros_leave_type.ext JSON → 数值对;
 * 读侧容错 (脏值按缺省跳过, 同 {@link com.jc.oa.hros.attendance.util.AttendanceSchemaTierParser}
 * 口径), 种子形状见 V208 头注。
 */
public final class ApprovalLeaveRuleUtils {

    /** 规则参数 (键缺省 = 该项不启用) */
    public record Rule(String attachLabel, Integer attachMinDays, Boolean naturalDays,
            Integer monthlyCapDays, Integer maxDays) {
    }

    private ApprovalLeaveRuleUtils() {
    }

    /** 解析 (null/非 JSON 折空规则 = 全不启用) */
    public static Rule parse(String ext) {
        if (!OaTexts.hasText(ext)) {
            return new Rule(null, null, null, null, null);
        }
        Map<String, Object> map = OaJsonb.readMap(ext);
        return new Rule(
                textOf(map.get(ApprovalLeaveRuleTexts.RULE_KEY_ATTACH_LABEL)),
                intOf(map.get(ApprovalLeaveRuleTexts.RULE_KEY_ATTACH_MIN_DAYS)),
                boolOf(map.get(ApprovalLeaveRuleTexts.RULE_KEY_NATURAL_DAYS)),
                intOf(map.get(ApprovalLeaveRuleTexts.RULE_KEY_MONTHLY_CAP)),
                intOf(map.get(ApprovalLeaveRuleTexts.RULE_KEY_MAX_DAYS)));
    }

    /** ext 布尔字段 (脏值/缺省 false) */
    public static boolean extBool(String ext, String key) {
        if (!OaTexts.hasText(ext)) {
            return false;
        }
        return Boolean.TRUE.equals(boolOf(OaJsonb.readMap(ext).get(key)));
    }

    /** ext 字符串字段 (缺省 null) */
    public static String extText(String ext, String key) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        return textOf(OaJsonb.readMap(ext).get(key));
    }

    /** ext 整数字段 (缺省/脏值 null) */
    public static Integer extInt(String ext, String key) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        return intOf(OaJsonb.readMap(ext).get(key));
    }

    private static String textOf(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = OaTexts.trim(String.valueOf(raw));
        return text.isEmpty() ? null : text;
    }

    private static Boolean boolOf(Object raw) {
        if (raw instanceof Boolean b) {
            return b;
        }
        return raw == null ? null : Boolean.parseBoolean(String.valueOf(raw));
    }

    private static Integer intOf(Object raw) {
        if (raw == null) {
            return null;
        }
        return OaTexts.intOr(String.valueOf(raw), null);
    }
}
