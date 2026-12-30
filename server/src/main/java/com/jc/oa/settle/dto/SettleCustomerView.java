package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 客户结算读/存出参 (GET /api/settleCustomer 与 POST /api/settle/customer-save 同形):
 * exists/entered=false 时 lines 为按当前客户计价行铺的模板 (未结算); exists/entered=true 且
 * total="0.00" 表示已保存零元 (有效金额); total = 项目应收 (当月各归属期金额合计);
 * periods = 当月全部客户结算期 (逐笔可追溯); customerCycle = 项目级默认结算周期;
 * supplierTotal = 同项目同月所有已结算申请金额之和; pendingTotal = 审批中待结算金额单列;
 * apply = 同月最新非草稿申请批 (兼容核对); supplierLines = 已结算执行侧明细。
 */
public record SettleCustomerView(String project, String projectName, String month, boolean exists,
        boolean entered, Object total, List<SettleCustomerLineView> lines, SettleCustomerApplyView apply,
        Object supplierTotal, List<SettleCustomerSupplierLineView> supplierLines,
        Object pendingTotal, SettleCustomerCycleView customerCycle,
        List<SettleCustomerPeriodView> periods, boolean needsVerify,
        List<SettleCustomerPricingOptionView> pricingOptions) {
}
