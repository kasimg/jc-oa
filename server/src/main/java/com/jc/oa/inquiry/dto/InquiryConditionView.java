package com.jc.oa.inquiry.dto;

/** 高频结构化计价条件项 (JSONB [{name,value}], 特殊要求保留在原始计价备注). */
public record InquiryConditionView(String name, String value) {
}
