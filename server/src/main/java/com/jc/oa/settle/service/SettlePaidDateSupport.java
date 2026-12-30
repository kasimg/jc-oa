package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.nvl;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 整单实际付清日单源 (ADR 0012): 剔除所有已被红冲原行及其红冲负数行,
 * 剩余有效正向付款流水合计达到总额时取最晚实际打款日。
 */
final class SettlePaidDateSupport {

    private SettlePaidDateSupport() {
    }

    static LocalDate latestValidPayDate(List<SettleBillPaymentEntity> payments, BigDecimal amount) {
        if (payments == null || payments.isEmpty()) {
            return null;
        }
        if (amount == null || amount.signum() <= 0) {
            return null;
        }
        Set<Long> reversedIds = reversedIdsOf(payments);
        BigDecimal sum = BigDecimal.ZERO;
        LocalDate latest = null;
        for (SettleBillPaymentEntity row : payments) {
            if (!validRow(row, reversedIds)) {
                continue;
            }
            sum = OaMoneyUtils.sum(sum, row.getAmount());
            latest = later(latest, row.getPayDate());
        }
        return latest != null && sum.compareTo(amount) >= 0 ? latest : null;
    }

    private static Set<Long> reversedIdsOf(List<SettleBillPaymentEntity> payments) {
        Set<Long> out = new HashSet<>();
        for (SettleBillPaymentEntity row : payments) {
            if (row.getReversedPaymentId() != null) {
                out.add(row.getReversedPaymentId());
            }
        }
        return out;
    }

    private static boolean validRow(SettleBillPaymentEntity row, Set<Long> reversedIds) {
        if (isRevoked(row, reversedIds)) {
            return false;
        }
        return nvl(row.getAmount()).signum() > 0 && row.getPayDate() != null;
    }

    private static boolean isRevoked(SettleBillPaymentEntity row, Set<Long> reversedIds) {
        return row.getReversedPaymentId() != null
                || row.getId() != null && reversedIds.contains(row.getId());
    }

    private static LocalDate later(LocalDate latest, LocalDate date) {
        return latest == null || date.isAfter(latest) ? date : latest;
    }
}
