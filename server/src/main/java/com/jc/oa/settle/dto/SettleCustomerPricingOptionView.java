package com.jc.oa.settle.dto;

/**
 * 客户结算「添加计价项」候选 (ticket 09): 项目全部客户计价行当前配置, 含停用标记;
 * 新录入默认只提供启用项, 更正时显式查看停用项后可补录历史工作 (不重新启用配置)。
 */
public record SettleCustomerPricingOptionView(String customerPricingId, String pricingKey,
        String customerStageId, String customerStageName, String stage, String type, String unit,
        String queue, String pricingRemark, Object ar, boolean disabled, boolean available) {
}
