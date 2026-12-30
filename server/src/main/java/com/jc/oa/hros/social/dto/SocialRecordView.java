package com.jc.oa.hros.social.dto;

import java.math.BigDecimal;

/**
 * 缴纳记录行视图 (分页/写端点回显共用)。
 * employeeName 由调用方从员工维表带入 (缺失折空串, 同薪酬口径);
 * ymText = 缴纳年月词面 "yyyy-MM" (String.format 模板单源, 前端免拼);
 * 金额 BigDecimal 直出 (全局 Jackson 序列化为字符串, 红线: 不为前端提前转 String)。
 */
public record SocialRecordView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer statYear,
        Integer statMonth,
        String ymText,
        Integer fundKind,
        String fundKindText,
        BigDecimal baseAmount,
        BigDecimal companyAmount,
        BigDecimal personalAmount,
        Integer status,
        String statusText) {
}
