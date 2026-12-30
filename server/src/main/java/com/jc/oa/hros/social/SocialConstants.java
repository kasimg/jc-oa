package com.jc.oa.hros.social;

import java.math.BigDecimal;

/**
 * 社保公积金域常量 (读键 / 写权限点 / 台账桩闸值), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class SocialConstants {

    // ==== 读键 (GET /api/social/* 响应壳 @PolicyKey 引用) ====
    /** 缴纳记录分页读键 */
    public static final String KEY_RECORDS = "socialRecords";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    /** 登记/编辑/停缴两写端点共用一个点 (照 payroll.monthly 多点共用语义) */
    public static final String EDIT_POINT = "social.edit";

    // ==== 台账桩闸值 ====

    /** 缴纳年值域 (V123 DB CHECK 双钉; 越界走请求 @Min/@Max 契约闸 + SOC-1008 入口防御) */
    public static final int STAT_YEAR_MIN = 1970;
    public static final int STAT_YEAR_MAX = 2100;

    /** 金额上限 (NUMERIC(12,2) 列宽口径, 同 PayrollConstants.AMOUNT_MAX; 负数/越界 SOC-1005) */
    public static final BigDecimal AMOUNT_MAX = new BigDecimal("99999999.99");

    /** 金额统一标度 (分位; 写路径 setScale 单点, 同薪酬口径) */
    public static final int MONEY_SCALE = 2;

    /** 年月复合筛选 SQL 尾巴 (apply 参数化 {0} = yyyy*100+MM 整数; 业务代码不拼串, 红线 21e) */
    public static final String YM_GE_SQL = "stat_year * 100 + stat_month >= {0}";
    public static final String YM_LE_SQL = "stat_year * 100 + stat_month <= {0}";

    /** 缴纳年月展示词面模板 (yyyy-MM; String.format 单源, 红线 21e) */
    public static final String YM_TEXT_FORMAT = "%d-%02d";


    private SocialConstants() {
    }
}
