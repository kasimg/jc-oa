package com.jc.oa.settle.dto;

/**
 * 经营看板查询条件 (ticket 08/09/10): 总览/汇总/分析/AI 查询共用的期间与多维筛选入参单源;
 * 空值不筛, 核算状态等合法性仍由服务内 Filters.of 统一校验 (STL-0005).
 */
public record OperatingBoardQuery(String periodType, String month, String from, String to,
        String project, String customer, String industry, String owner, String supplier,
        String payer, String asOf, String accountingState) {
}
