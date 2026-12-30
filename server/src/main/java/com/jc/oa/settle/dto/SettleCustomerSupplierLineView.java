package com.jc.oa.settle.dto;

/**
 * 客户结算执行侧子行 (同表同轴挂在客户计价行/执行计价明细下): pricingKey 兼容键;
 * customerPricingId/detailId 显式归属; amount = ROUND(amount×coef/100)+bonus (有效金额);
 * coef/bonus 供展开核查原始系数与奖惩; price 空 = 待定价出 ""。
 */
public record SettleCustomerSupplierLineView(String pricingKey, String customerStageId, String stage,
        String sup, String supplierName, String applyCode, String type, String unit, String queue,
        String pricingRemark, Object qty, Object price, Object coef, Object bonus, Object amount,
        String customerPricingId, String detailId) {
}
