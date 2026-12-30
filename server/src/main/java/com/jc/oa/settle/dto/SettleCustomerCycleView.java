package com.jc.oa.settle.dto;

/** 项目结算周期 (项目级; 自然月/跨月区间/手动指定) */
public record SettleCustomerCycleView(String projectId, String projectName, String type, String label,
        Integer startDay, Integer endDay) {
}
