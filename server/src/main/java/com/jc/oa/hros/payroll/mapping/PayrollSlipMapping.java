package com.jc.oa.hros.payroll.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.dto.PayrollSelfSlipsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipFeedbacksReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipStatsReadResult;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipConfirmStatusEnum;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import com.jc.oa.common.base.OaTime;

/**
 * 工资条行视图映射 (刀8; 纯函数单向 entity→view, 拼列参数化传入 —— 红线 E20)。
 */
public final class PayrollSlipMapping {

    private PayrollSlipMapping() {
    }

    /** 批次行视图 (确认/异议计数批级聚合由调用方传入) */
    public static PayrollSlipBatchRowView slipBatchRow(PayrollSlipBatchEntity batch,
            Long confirmedCount, Long disputedCount) {
        return new PayrollSlipBatchRowView(batch.getId(), OaTexts.text(batch.getName()),
                batch.getStatYear(), batch.getStatMonth(), batch.getStatus(),
                PayrollSlipBatchStatusEnum.textOf(batch.getStatus()), dateTimeText(batch.getSentAt()),
                batch.getSlipCount(), confirmedCount, disputedCount, OaTexts.text(batch.getRemark()));
    }

    /** 批详情视图 */
    public static PayrollSlipBatchReadResult.BatchDetailView slipBatchDetail(
            PayrollSlipBatchEntity batch, List<PayrollSlipBatchReadResult.SlipRow> slips,
            PayrollSlipBatchReadResult.ConfirmStatistics statistics) {
        return new PayrollSlipBatchReadResult.BatchDetailView(batch.getId(),
                OaTexts.text(batch.getName()), batch.getStatYear(), batch.getStatMonth(),
                batch.getStatus(), PayrollSlipBatchStatusEnum.textOf(batch.getStatus()),
                dateTimeText(batch.getSentAt()), OaTexts.text(batch.getRemark()), slips, statistics);
    }

    /** 批行明细视图 (员工名拼列; 确认状态词面) */
    public static PayrollSlipBatchReadResult.SlipRow slipRow(PayrollSlipRowEntity row, String employeeName) {
        return new PayrollSlipBatchReadResult.SlipRow(row.getId(), row.getEmployeeId(), employeeName,
                row.getGrossAmount(), row.getTaxAmount(), row.getNetAmount(), row.getConfirmStatus(),
                PayrollSlipConfirmStatusEnum.textOf(row.getConfirmStatus()),
                OaTexts.text(row.getFeedbackText()));
    }

    /** 反馈台账行 (跨批投影: 批年月 + 员工 + 异议 + 处理态) */
    public static PayrollSlipFeedbacksReadResult.FeedbackRow feedbackRow(PayrollSlipRowEntity row,
            String batchName, Integer statYear, Integer statMonth, String employeeName) {
        return new PayrollSlipFeedbacksReadResult.FeedbackRow(row.getId(), row.getBatchId(), batchName,
                statYear, statMonth, row.getEmployeeId(), employeeName, row.getNetAmount(),
                OaTexts.text(row.getFeedbackText()), dateTimeText(row.getFeedbackAt()),
                Boolean.TRUE.equals(row.getFeedbackHandled()), dateTimeText(row.getHandledAt()));
    }

    /** 月统计行 (statistic.month 形态) */
    public static PayrollSlipStatsReadResult.MonthStatRow monthStat(int year, int month,
            long batchCount, long slipCount, long confirmedCount, long disputedCount,
            long unconfirmedCount) {
        return new PayrollSlipStatsReadResult.MonthStatRow(year, month, batchCount, slipCount,
                confirmedCount, disputedCount, unconfirmedCount);
    }

    /** 门户本人工资条行 (列值快照逐项; 年月取自批头, 仅已发送批可见) */
    public static PayrollSelfSlipsReadResult.SelfSlipRow selfSlipRow(PayrollSlipRowEntity row,
            PayrollSlipBatchEntity batch, List<PayrollSelfSlipsReadResult.SlipItem> items) {
        return new PayrollSelfSlipsReadResult.SelfSlipRow(row.getId(), row.getBatchId(),
                batch.getStatYear(), batch.getStatMonth(), row.getGrossAmount(), row.getTaxAmount(),
                row.getNetAmount(), items, row.getConfirmStatus(),
                PayrollSlipConfirmStatusEnum.textOf(row.getConfirmStatus()),
                OaTexts.text(row.getFeedbackText()));
    }

    /** 列值快照项 (照月度单列值形态 [{itemId,itemName,amount}]) */
    public static PayrollSelfSlipsReadResult.SlipItem slipItem(long itemId, String itemName,
            BigDecimal amount) {
        return new PayrollSelfSlipsReadResult.SlipItem(itemId, itemName, amount);
    }

    private static String dateTimeText(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME);
    }
}
