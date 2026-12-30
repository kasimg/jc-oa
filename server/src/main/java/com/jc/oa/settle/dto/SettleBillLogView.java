package com.jc.oa.settle.dto;

/** 结算单留痕条目出参 (at/act/who/acct/detail, 与老 loadBillLogs 逐键一致)。 */
public record SettleBillLogView(String at, String act, String who, String acct, String detail) {
}
