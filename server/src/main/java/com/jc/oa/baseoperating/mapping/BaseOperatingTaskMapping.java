package com.jc.oa.baseoperating.mapping;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleDailyEntity;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.PricingDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyLogRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * 基地经营任务读侧视图装配 (final static 纯函数)。
 */
public final class BaseOperatingTaskMapping {

    private BaseOperatingTaskMapping() {
    }

    public record OpTaskRowView(long id, String projectCode, String projectName,
            long baseId, String baseName, Long pricingDetailId, String title,
            int status, String statusText, String dataType, String unit, String stage,
            String comboText, BigDecimal estQty, boolean calcPerf, String calcPerfText,
            Long leaderEmpId, String leaderName, long memberCount, long activeSettleMonths,
            String remark) {
    }

    public record OpPricingDetailOptionView(long detailId, long projectId, String projectCode,
            String projectName, String stage, String dataType, String unit, String queue,
            String comboText, boolean mountedToBase, BigDecimal baseApPrice) {
    }

    public record OpEmployeeOptionView(long empId, String empNo, String empName,
            String deptName, Long ownBaseId, String ownBaseName,
            boolean externalSupport, String supportWarning) {
    }

    public record OpTaskOptionsView(List<OpPricingDetailOptionView> pricingDetails,
            List<OpEmployeeOptionView> employees, List<BaseOperatingMapping.BaseOptionView> bases) {
    }

    public record OpTaskMemberView(long id, long empId, String empName, String empNo,
            String deptName, Long ownBaseId, String ownBaseName,
            boolean externalSupport, String supportWarning,
            String joinDate, String quitDate, boolean active) {
    }

    public record OpSettleDailySnapshotView(long empId, String empName, String reportDate,
            BigDecimal qty) {
    }

    public record OpSettleEmpSummaryView(long empId, String empName, BigDecimal totalQty) {
    }

    public record OpSettleVersionView(long id, long taskId, String ym, int versionNo,
            String status, String statusText, BigDecimal totalQty,
            String settledName, String settledAt,
            String unlockedName, String unlockedAt, String unlockReason,
            List<OpSettleEmpSummaryView> empTotals,
            List<OpSettleDailySnapshotView> dailies) {
    }

    public record OpTaskDetailView(OpTaskRowView task, List<OpTaskMemberView> members,
            List<OpSettleVersionView> settles, boolean canManageTask, boolean canOperateTask) {
    }

    public record OpReconDayCellView(String date, BigDecimal qty, boolean dailyLocked,
            long editCount, Integer attStatus, String attStatusText,
            Integer adjustValue, String adjustValueText,
            Long shiftId, String shiftName, boolean attCalcMissing,
            String discrepancyType, String discrepancyText, boolean highlight) {
    }

    public record OpReconMemberView(long empId, String empName, String deptName,
            boolean externalSupport, String supportWarning, boolean activeInTask,
            Long attendanceGroupId, String attendanceGroupName, Integer attendanceType,
            boolean attendanceLocked, int filledDays, BigDecimal totalQty,
            BigDecimal attendDays, boolean hasDiscrepancy,
            List<OpReconDayCellView> cells) {
    }

    public record OpTaskReconView(OpTaskRowView task, String ym, boolean settled,
            Integer activeVersionNo, BigDecimal totalQty, boolean zeroQtyExempt,
            boolean canProxyEdit, boolean canEditSchedule, boolean canEditAdjust,
            List<String> days, List<OpReconMemberView> members,
            List<OpSettleVersionView> monthVersions) {
    }

    public record OpDailyLogView(long id, String oldQty, String newQty, boolean selfFlag,
            String operatorName, String createdAt) {
    }

    public static OpTaskRowView taskRow(OperatingTaskRow row, long memberCount, long activeSettleMonths) {
        return new OpTaskRowView(
                row.id(), row.projectCode(), OaTexts.text(row.projectName()),
                row.baseId(), OaTexts.text(row.baseName()), row.pricingDetailId(),
                taskTitleOf(row), row.status(), statusText(row.status()),
                OaTexts.text(row.dataType()), OaTexts.text(row.unit()), OaTexts.text(row.stage()),
                comboText(row.dataType(), row.unit(), row.stage()),
                row.estQty(), row.calcPerf(), calcPerfText(row.calcPerf()),
                row.leaderEmpId(), OaTexts.text(row.leaderName()),
                memberCount, activeSettleMonths, OaTexts.text(row.remark()));
    }

    public static String taskTitleOf(OperatingTaskRow row) {
        String title = OaTexts.blankToNull(OaTexts.trim(row.title()));
        return title != null ? title : OaTexts.text(row.projectName()) + "×" + OaTexts.text(row.baseName());
    }

    public static String calcPerfText(boolean calcPerf) {
        return calcPerf ? "计算绩效" : "不计绩效";
    }

    public static String settleStatusText(String status) {
        return BaseOperatingConstants.SETTLE_STATUS_ACTIVE.equals(status) ? "生效中" : "已解锁";
    }

    public static OpPricingDetailOptionView pricingOption(PricingDetailRow row) {
        String baseCombo = comboText(row.dataType(), row.unit(), row.stage());
        String label = OaTexts.hasText(row.queue()) ? baseCombo + "（" + row.queue() + "）" : baseCombo;
        return new OpPricingDetailOptionView(
                row.id(), row.projectId(), OaTexts.text(row.projectCode()),
                OaTexts.text(row.projectName()), OaTexts.text(row.stage()),
                OaTexts.text(row.dataType()), OaTexts.text(row.unit()), OaTexts.text(row.queue()),
                label, row.mountedToBase(), row.baseApPrice());
    }

    public static OpEmployeeOptionView employeeOption(EmpRow emp, String deptName,
            Long ownBaseId, String ownBaseName, Long targetBaseId) {
        boolean external = targetBaseId != null && !Objects.equals(ownBaseId, targetBaseId);
        return new OpEmployeeOptionView(
                emp.employeeId(), OaTexts.text(emp.empNo()), OaTexts.text(emp.empName()),
                OaTexts.text(deptName), ownBaseId, OaTexts.text(ownBaseName),
                external, external ? BaseOperatingConstants.EXTERNAL_SUPPORT_WARNING : "");
    }

    public static OpTaskMemberView memberView(TaskMemberRow row, EmpRow emp, String deptName,
            Long ownBaseId, String ownBaseName, long taskBaseId) {
        boolean external = !Objects.equals(ownBaseId, taskBaseId);
        return new OpTaskMemberView(
                row.id(), row.empId(), OaTexts.text(row.empName()),
                emp == null ? "" : OaTexts.text(emp.empNo()),
                OaTexts.text(deptName), ownBaseId, OaTexts.text(ownBaseName),
                external, external ? BaseOperatingConstants.EXTERNAL_SUPPORT_WARNING : "",
                row.joinDate() == null ? "" : OaTime.DATE.format(row.joinDate()),
                row.quitDate() == null ? "" : OaTime.DATE.format(row.quitDate()),
                row.quitDate() == null);
    }

    public static OpSettleVersionView settleVersion(BaseOpTaskSettleEntity entity,
            List<OpSettleEmpSummaryView> empTotals, List<BaseOpTaskSettleDailyEntity> dailies) {
        String status = OaTexts.text(entity.getStatus());
        String statusText = BaseOperatingConstants.SETTLE_STATUS_ACTIVE.equals(status) ? "生效中" : "已解锁";
        List<OpSettleDailySnapshotView> dailyViews = dailies.stream()
                .map(d -> new OpSettleDailySnapshotView(
                        d.getEmpId(), OaTexts.text(d.getEmpName()),
                        d.getReportDate() == null ? "" : OaTime.DATE.format(d.getReportDate()),
                        d.getQty()))
                .toList();
        return new OpSettleVersionView(
                entity.getId(), entity.getTaskId(), entity.getYm(),
                entity.getVersionNo() == null ? 1 : entity.getVersionNo(),
                status, statusText, entity.getTotalQty(),
                OaTexts.text(entity.getSettledName()),
                entity.getSettledAt() == null ? "" : OaTime.DATE_TIME.format(entity.getSettledAt()),
                OaTexts.text(entity.getUnlockedName()),
                entity.getUnlockedAt() == null ? "" : OaTime.DATE_TIME.format(entity.getUnlockedAt()),
                OaTexts.text(entity.getUnlockReason()),
                empTotals, dailyViews);
    }

    public static OpDailyLogView dailyLog(TaskDailyLogRow row) {
        return new OpDailyLogView(
                row.id(),
                row.oldQty() == null ? null : row.oldQty().toPlainString(),
                row.newQty() == null ? "" : row.newQty().toPlainString(),
                row.selfFlag(),
                OaTexts.text(row.operatorName()),
                row.createdAt() == null ? "" : OaTime.MINUTE.format(row.createdAt()));
    }

    public static BaseOperatingMapping.BaseOptionView baseOption(BaseRow row) {
        return BaseOperatingMapping.baseOption(row);
    }

    public static String comboText(String dataType, String unit, String stage) {
        StringJoiner joiner = new StringJoiner("/");
        for (String seg : new String[]{dataType, unit, stage}) {
            String value = OaTexts.text(seg);
            if (!value.isEmpty()) {
                joiner.add(value);
            }
        }
        return joiner.toString();
    }

    public static String statusText(int status) {
        return switch (status) {
            case BaseOperatingConstants.TASK_STATUS_RUNNING -> "进行中";
            case BaseOperatingConstants.TASK_STATUS_DONE -> "已完成";
            case BaseOperatingConstants.TASK_STATUS_TERMINATED -> "已终止";
            default -> "未知";
        };
    }
}
