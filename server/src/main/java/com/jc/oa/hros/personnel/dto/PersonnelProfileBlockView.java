package com.jc.oa.hros.personnel.dto;

import java.util.Map;

/** 详情单块行 (block = base/work/personal/contact/other/tax; fields 键序照原站样本)。 */
public record PersonnelProfileBlockView(String block, Map<String, Object> fields) {
}
