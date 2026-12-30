package com.jc.oa.settle.dto;

/** 客户结算期明细行 (单期快照: 行 id + 客户计价行 + 数量/承接单价/金额/系数/奖惩/最终金额 + 计算依据) */
public record SettleCustomerPeriodLineView(String id, String customerPricingId, String pricingKey,
        String customerStageId, String customerStageName, String stage, String type, String unit,
        String queue, String pricingRemark, Object ar, Object qty, Object amount, Object coef,
        Object bonus, Object finalAmount, String remark, MoneyCalcBasisView calc) {
}
