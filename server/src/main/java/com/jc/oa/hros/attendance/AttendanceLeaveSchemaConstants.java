package com.jc.oa.hros.attendance;

import java.math.BigDecimal;

/**
 * 假期方案非年假员工分配常量 (V348, 2026-12-24):
 * 有效期模式 3=起止日期 + 年度天数 JSON 键/边界 + 方案发放/冲回流水备注模板。
 */
public final class AttendanceLeaveSchemaConstants {

    /** 有效期模式: 起止日期 (非年假方案专用) */
    public static final int EXPIRY_DATE_RANGE = 3;
    /** 有效期模式词面 (与前端「起止日期」同词) */
    public static final String TEXT_EXPIRY_DATE_RANGE = "起止日期";
    /** 年度天数 JSON 键 */
    public static final String YEAR_DAY_KEY_YEAR = "year";
    public static final String YEAR_DAY_KEY_DAYS = "days";
    /** 单年度天数上限 (与余额列口径一致) */
    public static final int YEAR_DAYS_MAX = 366;
    /** 天数步进 (半天粒度) */
    public static final BigDecimal YEAR_DAYS_STEP = new BigDecimal("0.5");
    /** 非年假方案额度发放流水备注模板 (%s=方案名, %s=开始日期, %s=结束日期) */
    public static final String REMARK_SCHEME_GRANT = "假期方案发放：%s（%s ~ %s）";
    /** 非年假方案额度冲回流水备注模板 (%s=方案名, %s=开始日期, %s=结束日期) */
    public static final String REMARK_SCHEME_REVOKE = "假期方案冲回：%s（%s ~ %s）";

    private AttendanceLeaveSchemaConstants() {
    }
}