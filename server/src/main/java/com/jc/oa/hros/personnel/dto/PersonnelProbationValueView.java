package com.jc.oa.hros.personnel.dto;

/** 试用期三元组 ({text,type,value}); type 恒 2 = 月数型 (原站 probation.id 形状)。 */
public record PersonnelProbationValueView(String text, int type, int value) {
}
