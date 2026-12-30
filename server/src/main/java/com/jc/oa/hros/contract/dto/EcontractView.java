package com.jc.oa.hros.contract.dto;

/**
 * 合同台账行视图 (分页/写端点回显共用)。
 * employeeName 由调用方从员工维表带入 (缺失折空串, 同薪酬口径);
 * status/statusText 为读时现算展示态 (1 履行中/2 即将到期/3 已到期/4 已解除, V122 裁剪注);
 * 日期出 yyyy-MM-dd 字符串词面 (到期日无固定期限 = 空串)。
 */
public record EcontractView(
        Long id,
        Long employeeId,
        String employeeName,
        String contractNo,
        Integer contractType,
        String contractTypeText,
        Integer termType,
        String termTypeText,
        String startDate,
        String endDate,
        Integer status,
        String statusText,
        String remark) {
}
