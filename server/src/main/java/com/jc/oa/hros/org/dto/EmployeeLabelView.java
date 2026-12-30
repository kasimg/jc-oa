package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.jc.oa.common.config.MillisSerializer;

/**
 * 员工标签行视图 (GET /api/org/employee-labels, 原站 employee_label_list 行形态超集)。
 * employeeNumber 一期恒 0 (人事绑定表未接入); addDt 为毫秒时间戳。
 */
public record EmployeeLabelView(
        Long id,
        String labelName,
        Boolean disabled,
        Integer employeeNumber,
        Integer sort,
        Long addById,
        @JsonSerialize(using = MillisSerializer.class) Long addDt) {
}
