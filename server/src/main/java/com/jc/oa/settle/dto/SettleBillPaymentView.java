package com.jc.oa.settle.dto;

/** 结算单 payments[] 条目出参 (付款登记台账: 日期/金额/备注/操作人/登记时刻/是否已冲正/被冲原始行 id)。 */
public record SettleBillPaymentView(Long id, String date, Object amount, String note, String who,
        String at, boolean reversed, Long reversedPaymentId) {
}
