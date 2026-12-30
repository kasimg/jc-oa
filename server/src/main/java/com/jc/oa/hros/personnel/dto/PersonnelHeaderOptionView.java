package com.jc.oa.hros.personnel.dto;

/** 列宽/停靠/提示视图 (原站 option 对象: width/fixed/tooltip/width_type)。 */
public record PersonnelHeaderOptionView(int width, String fixed, boolean tooltip, String widthType) {
}
