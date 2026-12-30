package com.jc.oa.hros.payroll;

import java.math.BigDecimal;

/**
 * 甲方 v7 薪酬细则常量 (刀① V228/V229; 同域 Constants 多文件, 红线 C21):
 * 公式缺省参数 (对照 oa-src payroll.js DEFAULT_PARAMS) / 全勤奖三条件阈值与折率。
 * 公式单源 PayrollV7CalcSupport; 2026-11-09 组件化刀起不再有「v7 系统项名」词面 ——
 * 引擎按项目计算类型分派、按项目配置绑定取基数列, 不按列名命中 (系统项名只在 V230 播种 SQL 出现一次)。
 */
public final class PayrollV7Constants {

    // ==== 企业参数缺省 (V228 列 DEFAULT 同值; oa-src payroll.js DEFAULT_PARAMS 实证) ====

    /** 加班时薪 (元/h, DEFAULT_PARAMS.otRate) */
    public static final BigDecimal OT_HOURLY_WAGE_DEFAULT = new BigDecimal("30");

    /** 病假比例 (DEFAULT_PARAMS.sickPct 40%) */
    public static final BigDecimal SICK_PERCENT_DEFAULT = new BigDecimal("0.4000");

    /** 工龄系数 (元/年, DEFAULT_PARAMS.seniority) */
    public static final BigDecimal SENIORITY_PER_YEAR_DEFAULT = new BigDecimal("50");

    // ==== 全勤奖三条件 (BR-SAL-3) 与全勤扣除 (BR-SAL-6) ====

    /** 迟到早退宽限次数 (合计恰 1 次 × 90%, >1 次清零) */
    public static final int FULL_ATTENDANCE_LATE_LIMIT = 1;

    /** 全勤奖宽限内折率 (迟到/早退合计 1 次发 90%; 差额 10% 进「日报及迟到早退扣款」行) */
    public static final BigDecimal FULL_ATTENDANCE_RATE = new BigDecimal("0.9");

    /** 全勤奖清零线: 事假派生天数 > 1 天清零 */
    public static final BigDecimal FULL_ATTENDANCE_LEAVE_DAYS_LIMIT = BigDecimal.ONE;

    private PayrollV7Constants() {
    }
}
