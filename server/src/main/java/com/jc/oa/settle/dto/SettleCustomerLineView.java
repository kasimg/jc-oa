package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 客户结算明细行出参 (模板/快照同形): 一行 = 一条客户计价行汇总 (同计价项多行数量/金额聚合,
 * id 仅单行时有值; 逐行明细见 periods[].lines 的 id); 下挂关联执行计价明细及各供应商结算侧
 * (按执行计价明细归属合计供应商应付, 客户金额只计一次)。
 * supplierTotal = 该客户计价行关联的已结算供应商应付; diff = 最终客户金额 − supplierTotal (未录入客户结算时 null)。
 */
public record SettleCustomerLineView(String id, String customerPricingId, String pricingKey,
        String customerStageId, String customerStageName, String stage, String type, String unit,
        String queue, String pricingRemark, Object ar, Object qty, Object amount, Object coef,
        Object bonus, Object finalAmount, String remark,
        Object supplierTotal, Object diff, List<SettleCustomerDetailView> details,
        MoneyCalcBasisView calc) {
}
