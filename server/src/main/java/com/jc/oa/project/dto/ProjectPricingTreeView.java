package com.jc.oa.project.dto;

import java.util.List;

/**
 * 三层计价读装配结果 (内部载体, 不直接出参): lines = 新三层; pricingRows = 平铺视图
 * (按客户环节×逻辑行聚合); pricing/parties = legacy 投影 (老前端/门户/App 只读兼容,
 * 由同一组合行单源派生)。
 */
public record ProjectPricingTreeView(List<ProjectPricingTierView> lines,
        List<ProjectPricingRowView> pricingRows,
        List<ProjectPricingLineView> pricing, List<ProjectPartyView> parties) {
}
