package com.jc.oa.hros.payroll.dto;

/** 薪酬操作记录行 (moduleText/actionText 词面枚举单源; createdAt ISO 串) */
public record PayrollOpLogRowView(
        Long id,
        Integer module,
        String moduleText,
        Integer action,
        String actionText,
        String target,
        String detail,
        String operatorName,
        String createdAt) {
}
