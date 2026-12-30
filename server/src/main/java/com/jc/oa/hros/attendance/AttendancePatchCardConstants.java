package com.jc.oa.hros.attendance;

/**
 * 补卡时限配置常量 (2026-12-15 补卡时限刀; 照 CheckinFaceConstants 拆分先例自立件,
 * 不加剧已超长的 AttendanceConstants)。sys_config 键为 SystemConstants 同值自持副本
 * (红线 19b: 消费域自持别域词值必须配双源校验 —— AttendanceConfigKeyParityTest 钉逐值一致,
 * 改键/改默认值两处必须同步)。
 */
public final class AttendancePatchCardConstants {

    private AttendancePatchCardConstants() {
    }

    /** 补卡时限天数配置键 (V304; 全局默认, 组级 patch_card_days 优先; 0 = 仅当天) */
    public static final String PATCH_CARD_DAYS_KEY = "attendance.patch_card_days";

    /** 补卡仅限当月开关配置键 (V304; 开 = 补卡日期须与今天同自然月, APR-1151) */
    public static final String PATCH_CARD_CURRENT_MONTH_ONLY_KEY = "attendance.patch_card_current_month_only";

    /** 补卡时限天数全局兜底 (缺行/脏值回落; 与 SystemConstants 同值, parity 钉) */
    public static final int PATCH_CARD_DAYS_DEFAULT = 7;

    /** sys_config 取值参数名 (AttendanceSysConfigRefMapper @Param) */
    public static final String PARAM_CONFIG_KEY = "key";

    /** sys_config 布尔开关关值词面 (仅显式 false 才关, 缺行/脏值保守回离开) */
    public static final String CONFIG_VALUE_FALSE = "false";
}