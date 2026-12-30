package com.jc.oa.hros.payroll.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchRowView;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import java.math.BigDecimal;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 工资发放行视图映射 (刀6; 纯函数单向 entity→view, 拼列参数化传入 —— 红线 E20)。
 */
public final class PayrollPayMapping {

    private PayrollPayMapping() {
    }

    /** 批次行视图 (人数/实发合计批级聚合由调用方传入) */
    public static PayrollPayBatchRowView payBatchRow(PayrollPayBatchEntity batch,
            int employeeCount, BigDecimal totalNet) {
        return new PayrollPayBatchRowView(batch.getId(), OaTexts.text(batch.getName()),
                batch.getStatYear(), batch.getStatMonth(), batch.getStatus(),
                PayrollPayBatchStatusEnum.textOf(batch.getStatus()), employeeCount, totalNet,
                dateText(batch.getPayDate()), dateTime(batch.getCreatedAt()));
    }

    /** 批行明细视图 (员工名/卡号/银行拼列) */
    public static PayrollPayBatchReadResult.SlipRow paySlipRow(PayrollPayslipEntity slip,
            PayrollEmployeeRef row) {
        return new PayrollPayBatchReadResult.SlipRow(slip.getId(), slip.getEmployeeId(),
                row == null ? PayrollConstants.EMPLOYEE_DELETED_TEXT : OaTexts.text(row.empName()),
                row == null ? OaConstants.EMPTY : OaTexts.text(row.wageCardNo()),
                row == null ? OaConstants.EMPTY : OaTexts.text(row.bankName()),
                slip.getGrossAmount(), slip.getTaxAmount(), slip.getNetPay());
    }

    /** 批详情视图 */
    public static PayrollPayBatchReadResult.BatchDetailView payBatchDetail(PayrollPayBatchEntity batch,
            List<PayrollPayBatchReadResult.SlipRow> slips,
            PayrollPayBatchReadResult.PayStatistics statistics) {
        return new PayrollPayBatchReadResult.BatchDetailView(batch.getId(), OaTexts.text(batch.getName()),
                batch.getStatYear(), batch.getStatMonth(), batch.getStatus(),
                PayrollPayBatchStatusEnum.textOf(batch.getStatus()), dateText(batch.getPayDate()),
                OaTexts.text(batch.getRemark()), slips, statistics);
    }

    /** 员工卡行投影 (paySlipRow 消费; 独立形状防 mapper record 泛型外泄) */
    public record PayrollEmployeeRef(long employeeId, String empName, String wageCardNo, String bankName) {
    }

    private static String dateText(LocalDate value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE);
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME);
    }
}
