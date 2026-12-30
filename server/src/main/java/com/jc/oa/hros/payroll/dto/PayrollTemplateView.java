package com.jc.oa.hros.payroll.dto;

import java.util.List;

/**
 * 工资表模板行视图 (分页/详情/写端点回显共用)。
 * itemIds = 项目 id 字符串有序数组 (列定义快照; 项目名由前端查 GET /api/payroll/items 自拼,
 * 同考勤组 scope_* 快照口径〔自研定案〕); createdAt 出 yyyy-MM-dd HH:mm:ss 词面 (视图列恒 string)。
 */
public record PayrollTemplateView(
        Long id,
        String name,
        List<String> itemIds,
        String createdAt) {
}
