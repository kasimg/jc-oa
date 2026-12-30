package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 客户对账执行计价明细子行: 归属某条客户计价行, 挂该明细下已结算供应商行并合计应付。
 */
public record SettleCustomerDetailView(String detailId, String comboId, String customerPricingId,
        String stage, String type, String unit, String queue, String pricingRemark,
        Object supplierTotal, List<SettleCustomerSupplierLineView> supplierLines) {
}
