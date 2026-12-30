package com.jc.oa.report.service.support;

import com.jc.oa.report.ReportConstants;
import java.math.BigDecimal;

/**
 * 日报结算阶梯金额 (纯函数, 方案档 §2.3): 迟交 10/30/100 (第 3 次起每次 100),
 * 漏交 20/50/200 (第 3 次起每次 200); 月合计不封顶。次数 = max(0, 系统 + 人事调整)。
 */
public final class ReportSettleAmountSupport {

    private ReportSettleAmountSupport() {
    }

    /** 迟交扣款 (n = 结算次数) */
    public static BigDecimal late(int count) {
        int n = Math.max(0, count);
        if (n == 0) {
            return BigDecimal.ZERO;
        }
        long amount = n == 1 ? ReportConstants.LATE_AMOUNT_1
                : n == 2 ? ReportConstants.LATE_AMOUNT_1 + ReportConstants.LATE_AMOUNT_2
                : ReportConstants.LATE_AMOUNT_1 + ReportConstants.LATE_AMOUNT_2
                        + (long) ReportConstants.LATE_AMOUNT_3 * (n - 2);
        return BigDecimal.valueOf(amount);
    }

    /** 漏交扣款 (n = 结算次数) */
    public static BigDecimal miss(int count) {
        int n = Math.max(0, count);
        if (n == 0) {
            return BigDecimal.ZERO;
        }
        long amount = n == 1 ? ReportConstants.MISS_AMOUNT_1
                : n == 2 ? ReportConstants.MISS_AMOUNT_1 + ReportConstants.MISS_AMOUNT_2
                : ReportConstants.MISS_AMOUNT_1 + ReportConstants.MISS_AMOUNT_2
                        + (long) ReportConstants.MISS_AMOUNT_3 * (n - 2);
        return BigDecimal.valueOf(amount);
    }

    /** 结算次数 = max(0, 系统次数 + 调整次数) */
    public static int settledCount(int systemCount, int adjustCount) {
        return Math.max(0, systemCount + adjustCount);
    }
}