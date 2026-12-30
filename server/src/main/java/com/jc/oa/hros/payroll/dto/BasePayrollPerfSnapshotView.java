package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 基地薪酬项目绩效算薪依据与封账对账快照视图 (V465 ticket 08).
 */
public record BasePayrollPerfSnapshotView(
        boolean snapshotExists,
        String status,
        String statusText,
        Integer sealVersion,
        String calculatedAt,
        String sealedAt,
        String sealedByName,
        boolean basisChanged,
        List<String> basisChangeReasons,
        List<TaskSettleSnapshot> tasks,
        List<RuleSnapshot> rules,
        List<EmpSnapshotRow> employees) {

    public record RuleSnapshot(Long ruleId, Long pricingDetailId, String cycleType,
            BigDecimal floorQty, BigDecimal basePerf, BigDecimal overUnitPrice,
            Integer version, String updatedAt) {
    }

    public record ZeroReason(String code, Long pricingDetailId, String detailLabel,
            Long taskId, String taskTitle, BigDecimal unsettledQty, String message) {
    }

    public record DailyTaskItem(Long taskId, String taskTitle, Long settleId,
            Integer versionNo, BigDecimal qty) {
    }

    public record DailyDetailRow(String reportDate, BigDecimal mergedQty, BigDecimal dailyPerf,
            List<DailyTaskItem> taskItems) {
    }

    public record UnsettledTaskItem(Long taskId, String taskTitle, String settleStatus, BigDecimal qty) {
    }

    public record DetailPerfResult(Long pricingDetailId, Long projectId, String projectCode, String projectName,
            String stage, String dataType, String unit, Long ruleId, Integer ruleVersion,
            String cycleType, BigDecimal floorQty, BigDecimal basePerf, BigDecimal overUnitPrice,
            BigDecimal settledMonthlyQty, BigDecimal unsettledMonthlyQty, BigDecimal perfAmount,
            List<ZeroReason> zeroReasons, List<DailyDetailRow> dailyRows,
            List<UnsettledTaskItem> unsettledTasks) {
    }

    public record AttStatsSnapshot(BigDecimal attendDays, Integer shouldDays, Integer lateCount,
            Integer earlyCount, Integer missCardCount, Integer absentDays,
            BigDecimal leaveDays, Integer confirmStatus) {
    }

    public record TaskSettleSnapshot(Long taskId, String title, Long projectId, String projectCode,
            String projectName, Long pricingDetailId, String stage, String dataType, String unit,
            Long settleId, Integer versionNo, String settleStatus, String settledAt, String settledName,
            BigDecimal totalQty, boolean hasPositiveDailyQty, BigDecimal positiveDailyQtySum) {
    }

    public record EmpSnapshotRow(Long monthlyId, Long employeeId, String empNo, String employeeName,
            AttStatsSnapshot attStats, BigDecimal perfAmount, BigDecimal grossAmount,
            BigDecimal taxAmount, BigDecimal netAmount, Integer status, boolean hasWarning,
            List<ZeroReason> zeroReasons, List<DetailPerfResult> details) {
    }

    public record SnapshotData(Long baseId, Long groupId, Long attGroupId, String groupName,
            Integer year, Integer month, String ym,
            List<TaskSettleSnapshot> tasks, List<RuleSnapshot> rules,
            List<EmpSnapshotRow> employees) {
    }
}
