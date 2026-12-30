package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 基地薪酬经营台账聚合视图（仅供 baseoperating 经营台账消费；严格仅含考勤组/批次级汇总人数与总金额，严禁含逐人工资信息）。
 */
public record BasePayrollLedgerAggView(
        List<SealedGroupSummary> sealedGroups,
        List<PayBatchSummary> payBatches) {

    /** 已封账考勤组×月汇总行（不含逐人信息） */
    public record SealedGroupSummary(
            long baseId,
            long groupId,
            String groupName,
            String attributionMonth,
            int sealVersion,
            String sealedAt,
            String sealedByName,
            int headcount,
            BigDecimal grossTotal,
            BigDecimal taxTotal,
            BigDecimal netTotal) {
    }

    /** 工资发放批汇总行（不含逐人信息） */
    public record PayBatchSummary(
            long batchId,
            long baseId,
            String batchName,
            String attributionMonth,
            int status,
            String statusText,
            String payDate,
            String remark,
            int headcount,
            BigDecimal grossTotal,
            BigDecimal taxTotal,
            BigDecimal netTotal) {
    }
}
