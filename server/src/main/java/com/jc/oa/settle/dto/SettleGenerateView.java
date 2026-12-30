package com.jc.oa.settle.dto;

import java.util.List;

/** bill-generate 出参 ({created}, 拆批成单一批多单)。 */
public record SettleGenerateView(List<SettleBillView> created) {
}