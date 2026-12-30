package com.jc.oa.hros.payroll.dto;

import java.util.List;

/** 月表统计头出参 (原站 month_statistics 形态自研对齐; 词面: 新入职/转正/离职/调薪)。
 *  slipSent = 当月该组已有发给本组员工的工资条 (V292 D21 解封弹窗理由/勾选判据; 缺年月折 false)。 */
public record PayrollMonthlyStatsView(
        long empCount,
        long newNum,
        long formalNum,
        long leavedNum,
        long salaryChangeNum,
        String templateName,
        boolean slipSent,
        List<StatsHint> hints) {

    /** 提示行 (组×月批口径的警示位, attUnconfirmed 计数等) */
    public record StatsHint(String label, long count) {
    }
}
