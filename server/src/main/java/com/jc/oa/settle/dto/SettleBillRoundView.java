package com.jc.oa.settle.dto;

import java.util.List;

/** 结算单轮次归档条目 (V345 settle_bill.rounds[]): 财务驳回时那一轮材料的快照。 */
public record SettleBillRoundView(Integer ver, String at, String by, String result, String note,
        List<SettleFileItemView> stampFiles, List<SettleFileItemView> invFiles) {
}
