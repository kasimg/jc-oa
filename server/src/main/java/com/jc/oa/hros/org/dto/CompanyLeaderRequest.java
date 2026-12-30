package com.jc.oa.hros.org.dto;

/**
 * POST /api/org/chart/company-leader 请求体 (原站 company_leader/update)。
 * empId 空 = 卸任; 非空必须命中未删员工, 姓名/职务快照由员工档案回读。
 * 原站「空对象即成功清空」属无入参校验缺陷 (§7.10), 沙箱不复刻: 请求体缺失走参数错误,
 * 空 empId 是显式卸任语义。
 */
public record CompanyLeaderRequest(String empId) {
}
