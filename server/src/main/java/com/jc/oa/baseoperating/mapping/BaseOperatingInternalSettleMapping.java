package com.jc.oa.baseoperating.mapping;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLineEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLogEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.MountedDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.util.List;
import java.util.StringJoiner;

/**
 * 基地内部结算读侧视图装配与快照构造 (final static 纯函数)。
 */
public final class BaseOperatingInternalSettleMapping {

    private BaseOperatingInternalSettleMapping() {
    }

    public record InternalSettleHeaderView(
            Long id, long projectId, String projectCode, String projectName,
            long baseId, String baseName, String attributionMonth,
            int activeLineCount, BigDecimal amountTotal, String status, String statusText,
            int mountedCount, boolean canEdit) {
    }

    public record InternalSettleMountedDetailView(
            long detailId, long projectId, String projectCode, String projectName,
            long baseId, String baseName, String stage, String dataType, String unit,
            String queue, String comboText, String baseApPrice, String refDailyQty,
            int taskCount, int activeLineCount) {
    }

    public record InternalSettleLineView(
            long id, long settlementId, long pricingDetailId,
            String stage, String dataType, String unit, String queue, String comboText,
            String refDailyQty, String snapshotRefDailyQty, String approvedQty,
            String unitPrice, int coef, BigDecimal bonus, String rawAmount,
            BigDecimal lineAmount, String ruleVersion, String remark, String updatedAt) {
    }

    public record InternalSettleLogView(
            long id, long settlementId, Long lineId, String action, String actionText,
            String reason, String beforeSnapshot, String afterSnapshot,
            BigDecimal headerTotalBefore, BigDecimal headerTotalAfter,
            Long operatorId, String operatorName, String createdAt) {
    }

    public record InternalSettleDetailView(
            InternalSettleHeaderView header, List<InternalSettleMountedDetailView> mountedDetails,
            List<InternalSettleLineView> lines, List<InternalSettleLogView> logs, boolean canEdit) {
    }

    public record ProjectOptionView(long id, String code, String name) {
    }

    public record InternalSettleOptionsView(
            List<ProjectOptionView> projects, List<BaseOperatingMapping.BaseOptionView> bases,
            List<InternalSettleMountedDetailView> mountedDetails) {
    }

    /** 审计留痕 JSON 快照结构 */
    public record LineSnapshot(
            long lineId, long pricingDetailId, String comboText,
            String refDailyQty, String approvedQty, String unitPrice,
            int coef, String bonus, String lineAmount, String remark) {
    }

    public static InternalSettleHeaderView headerView(
            BaseInternalSettlementEntity entity, int mountedCount, boolean canEdit) {
        int lineCount = entity.getActiveLineCount() == null ? 0 : entity.getActiveLineCount();
        BigDecimal total = OaMoneyUtils.cents(entity.getAmountTotal());
        String status = resolveStatus(lineCount, total);
        return new InternalSettleHeaderView(
                entity.getId(),
                entity.getProjectId(),
                OaTexts.text(entity.getProjectCode()),
                OaTexts.text(entity.getProjectName()),
                entity.getBaseId(),
                OaTexts.text(entity.getBaseName()),
                OaTexts.text(entity.getAttributionMonth()),
                lineCount,
                total,
                status,
                statusText(status),
                mountedCount,
                canEdit);
    }

    public static InternalSettleHeaderView virtualHeaderView(
            long projectId,
            String projectCode,
            String projectName,
            long baseId,
            String baseName,
            String attributionMonth,
            int mountedCount,
            boolean canEdit) {
        String status = BaseOperatingConstants.INTERNAL_SETTLE_STATUS_UNSETTLED;
        return new InternalSettleHeaderView(
                null,
                projectId,
                OaTexts.text(projectCode),
                OaTexts.text(projectName),
                baseId,
                OaTexts.text(baseName),
                OaTexts.text(attributionMonth),
                0,
                OaMoneyUtils.cents(BigDecimal.ZERO),
                status,
                statusText(status),
                mountedCount,
                canEdit);
    }

    public static InternalSettleMountedDetailView mountedDetailView(
            MountedDetailRow row,
            BigDecimal refDailyQty,
            int taskCount,
            int activeLineCount) {
        return new InternalSettleMountedDetailView(
                row.detailId(),
                row.projectId(),
                OaTexts.text(row.projectCode()),
                OaTexts.text(row.projectName()),
                row.baseId(),
                OaTexts.text(row.baseName()),
                OaTexts.text(row.stage()),
                OaTexts.text(row.dataType()),
                OaTexts.text(row.unit()),
                OaTexts.text(row.queue()),
                comboWithQueue(row.dataType(), row.unit(), row.stage(), row.queue()),
                row.baseApPrice() == null ? "" : OaMoneyUtils.decText(row.baseApPrice()),
                OaMoneyUtils.decText(OaTexts.nvl(refDailyQty)),
                taskCount,
                activeLineCount);
    }

    public static InternalSettleLineView lineView(
            BaseInternalSettlementLineEntity line, BigDecimal liveRefDailyQty) {
        return new InternalSettleLineView(
                line.getId(),
                line.getSettlementId(),
                line.getPricingDetailId(),
                OaTexts.text(line.getStage()),
                OaTexts.text(line.getDataType()),
                OaTexts.text(line.getUnit()),
                OaTexts.text(line.getQueue()),
                comboWithQueue(line.getDataType(), line.getUnit(), line.getStage(), line.getQueue()),
                OaMoneyUtils.decText(OaTexts.nvl(liveRefDailyQty)),
                OaMoneyUtils.decText(OaTexts.nvl(line.getRefDailyQty())),
                OaMoneyUtils.decText(OaTexts.nvl(line.getApprovedQty())),
                OaMoneyUtils.decText(OaTexts.nvl(line.getUnitPrice())),
                line.getCoef() == null ? 100 : line.getCoef(),
                OaMoneyUtils.cents(line.getBonus()),
                OaMoneyUtils.effectiveText(OaTexts.nvl(line.getRawAmount())),
                OaMoneyUtils.cents(line.getLineAmount()),
                OaTexts.text(line.getRuleVersion()),
                OaTexts.text(line.getRemark()),
                line.getUpdatedAt() == null ? "" : OaTime.MINUTE.format(line.getUpdatedAt()));
    }

    public static InternalSettleLogView logView(BaseInternalSettlementLogEntity log) {
        return new InternalSettleLogView(
                log.getId(),
                log.getSettlementId(),
                log.getLineId(),
                OaTexts.text(log.getAction()),
                actionText(log.getAction()),
                OaTexts.text(log.getReason()),
                log.getBeforeSnapshot(),
                log.getAfterSnapshot(),
                OaMoneyUtils.cents(log.getHeaderTotalBefore()),
                OaMoneyUtils.cents(log.getHeaderTotalAfter()),
                log.getOperatorId(),
                OaTexts.text(log.getOperatorName()),
                log.getCreatedAt() == null ? "" : OaTime.MINUTE.format(log.getCreatedAt()));
    }

    public static ProjectOptionView projectOption(ProjectRow row) {
        return new ProjectOptionView(row.id(), OaTexts.text(row.code()), OaTexts.text(row.name()));
    }

    public static BaseOperatingMapping.BaseOptionView baseOption(BaseRow row) {
        return BaseOperatingMapping.baseOption(row);
    }

    public static String lineSnapshotJson(BaseInternalSettlementLineEntity line) {
        if (line == null) {
            return null;
        }
        LineSnapshot snap = new LineSnapshot(
                line.getId() == null ? 0L : line.getId(),
                line.getPricingDetailId() == null ? 0L : line.getPricingDetailId(),
                comboWithQueue(line.getDataType(), line.getUnit(), line.getStage(), line.getQueue()),
                OaMoneyUtils.decText(OaTexts.nvl(line.getRefDailyQty())),
                OaMoneyUtils.decText(OaTexts.nvl(line.getApprovedQty())),
                OaMoneyUtils.decText(OaTexts.nvl(line.getUnitPrice())),
                line.getCoef() == null ? 100 : line.getCoef(),
                OaMoneyUtils.moneyText(line.getBonus()),
                OaMoneyUtils.moneyText(line.getLineAmount()),
                OaTexts.text(line.getRemark()));
        return OaJsonb.write(snap);
    }

    public static String resolveStatus(int activeLineCount, BigDecimal amountTotal) {
        if (activeLineCount <= 0) {
            return BaseOperatingConstants.INTERNAL_SETTLE_STATUS_UNSETTLED;
        }
        if (OaMoneyUtils.cents(amountTotal).compareTo(BigDecimal.ZERO) == 0) {
            return BaseOperatingConstants.INTERNAL_SETTLE_STATUS_ZERO;
        }
        return BaseOperatingConstants.INTERNAL_SETTLE_STATUS_SETTLED;
    }

    public static String statusText(String status) {
        if (BaseOperatingConstants.INTERNAL_SETTLE_STATUS_ZERO.equals(status)) {
            return BaseOperatingConstants.INTERNAL_SETTLE_TEXT_ZERO;
        }
        if (BaseOperatingConstants.INTERNAL_SETTLE_STATUS_SETTLED.equals(status)) {
            return BaseOperatingConstants.INTERNAL_SETTLE_TEXT_SETTLED;
        }
        return BaseOperatingConstants.INTERNAL_SETTLE_TEXT_UNSETTLED;
    }

    public static String actionText(String action) {
        if (BaseOperatingConstants.INTERNAL_SETTLE_ACTION_UPDATE.equals(action)) {
            return "更正明细";
        }
        if (BaseOperatingConstants.INTERNAL_SETTLE_ACTION_DELETE.equals(action)) {
            return "软删除明细";
        }
        return "新增明细";
    }

    public static String comboWithQueue(String dataType, String unit, String stage, String queue) {
        StringJoiner joiner = new StringJoiner("/");
        for (String seg : new String[]{dataType, unit, stage}) {
            String value = OaTexts.text(seg);
            if (!value.isEmpty()) {
                joiner.add(value);
            }
        }
        String base = joiner.toString();
        String q = OaTexts.text(queue);
        return q.isEmpty() ? base : base + "（" + q + "）";
    }
}
