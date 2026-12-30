package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowSupView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 供应商×打款主体余额行 (ticket 06; GET /api/settleSupplierBalances)。
 * 三级余额: 项目未付清结算金额在 {@link SettlePayableMonthView} 侧; 本行输出结算单未付余额与供应商实际未付余额,
 * 以及供应商实际未付余额三组成 (未成单已结算申请全额 + 已成单未打款 + 部分付款单剩余)。
 * 供应商会话只下发本家行且付款备注/操作人脱敏 (客户侧金额与其他供应商数据不出)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_SUPPLIER_BALANCES)
public record SettleSupplierBalanceView(String sup, String supplierName, String payer,
        String from, String to,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String settledTotal,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String paidInPeriod,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String billUnpaidBalance,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String unbilledSettled,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String formedUnpaid,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String partialRemaining,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String actualUnpaidBalance,
        List<BillView> bills, List<UnbilledApplyView> unbilledApplies) implements RowSupView {

    /** supplier self 白名单行归属: 行 sup = 供应商编号 S-xxxx */
    @Override
    public Object rowSup() {
        return sup;
    }

    /** 结算单行: 在用单的未付余额按付款流水截至期末累计净付款计算; 历史缺实际打款日标待核实 */
    public record BillView(String id, boolean active, String state, String amount, String paidAsOf,
            String unpaidBalance, String payMonth, String payer, List<String> periods,
            String paidDate, String paidMonth, String paidDateStatus,
            List<SettlePayableMonthView.PaymentView> payments) {
    }

    /** 未关联在用结算单的已结算申请 (只从申请侧计一次) */
    public record UnbilledApplyView(String id, String proj, String projectName, String period,
            String amount, String state) {
    }
}
