package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 项目×月供应商应付/实付(项目口径)/未付清余额行 (ticket 06; GET /api/settlePayableRows)。
 * 发生额按申请结算周期月/整单实际付清月归集; projectUnsettled 为截至该月末的余额 (部分付款仍按项目明细全额列示)。
 * applies 含同项目同月已结算+审批中申请执行明细 (含系数/奖惩/计算依据); 草稿与已回退不入。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_PAYABLE_ROWS)
public record SettlePayableMonthView(String proj, String name, String month,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String supplierPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String pendingTotal,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String supplierPaid,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String projectUnsettled,
        List<ApplyView> applies, List<PaidDetailView> paidDetails,
        List<UnsettledDetailView> unsettledDetails) implements RowProjView {

    /** mine 项目并集裁行: 行 proj = 项目编号 */
    @Override
    public Object rowProj() {
        return proj;
    }

    /** 申请执行明细行 (PM 权限内可见系数/奖惩与调整依据) */
    public record ApplyView(String id, String sup, String supplierName, String payer, String period,
            String state, String amount, List<LineView> lines) {
    }

    /** 明细行: 有效金额(未舍入乘积/人工覆盖)、系数、奖惩、最终入账金额与计算依据 */
    public record LineView(String type, String unit, String stage, String queue, String pricingRemark,
            String qty, String price, String effectiveAmount, Integer coef, String bonus,
            String finalAmount, MoneyCalcBasisView calc, boolean priceEdited, boolean amountEdited,
            String note) {
    }

    /** 整单付清后按项目明细归集的实付明细 (归入实际付清月) */
    public record PaidDetailView(String bill, String billState, String sup, String supplierName,
            String payer, String proj, String apply, String amount, String paidDate, String paidMonth,
            String paidDateStatus, List<PaymentView> payments) {
    }

    /** 截至月末尚未计入项目实付的已结算申请 (含待核实旧单) */
    public record UnsettledDetailView(String apply, String sup, String supplierName, String payer,
            String period, String amount, String bill, String billState, String paidDateStatus) {
    }

    /** 付款流水行 (红冲行以负数计入, reversedPaymentId 指向被冲原始行) */
    public record PaymentView(Long id, String date, String amount, boolean reversed,
            Long reversedPaymentId, String note, String who) {
    }
}
