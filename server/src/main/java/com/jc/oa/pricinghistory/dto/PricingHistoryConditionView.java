package com.jc.oa.pricinghistory.dto;

/** 历史计价台账结构化计价条件项 (JSONB [{name,value}]) */
public record PricingHistoryConditionView(String name, String value) {
}
