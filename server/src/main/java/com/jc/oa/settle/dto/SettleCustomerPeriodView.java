package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 客户结算期出参 (逐笔记录, 供客户结算明细与后续项目月度对账台账下钻):
 * mode = detail 按客户计价行明细 / gross 含税总额直接登记 (含税总额期 lines 为空, 不反推量价);
 * legacy / pendingVerify 标明存量仅月份记录缺失的起止日期或历史归属待核实, 不以当前值填补。
 */
public record SettleCustomerPeriodView(String id, String attributionMonth, String startOn,
        String endOn, String mode, Object amount, int lineCount, boolean legacy, boolean needsVerify,
        List<String> pendingVerify, SettleCustomerSnapshotView snapshot,
        List<SettleCustomerPeriodLineView> lines, int version, String createdAt, String updatedAt,
        String remark, String createdByName, List<SettleCustomerHistoryView> history) {
}
