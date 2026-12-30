package com.jc.oa.hros.personnel.dto;

/** 详情块试用期三元组 (原站 {text, type, value}, 无试用期时 value=null/text="")。 */
public record PersonnelProbationBlockView(String text, int type, Integer value) {
}
