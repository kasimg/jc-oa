package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;

/**
 * 多维经营分析行 (GET /api/operatingAnalysis, ticket 08):
 * 支持项目盈亏/客户贡献/供应商支出/资金缺口/异常项目/趋势/成本构成视图与
 * 项目/客户/供应商/行业/业务发生时负责人维度; 每行带排名 rank 与本期/环比/同比三段指标;
 * 历史归属未知维度键为空、dimLabel=待核实且 needsVerify=true; 行裁在服务内按角色项目范围完成.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_ANALYSIS)
public record OperatingAnalysisRowView(String view, String dimension, String dimKey, String dimLabel,
        int rank, String proj, String projectName, String customer,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY)
        String customerName,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY)
        String customerShort,
        String industry, String owner, List<String> owners, List<String> pendingVerify,
        boolean needsVerify, String metadataSource, String month, String periodType, String from,
        String to, boolean fullPeriod, String forecastScope, String abnormalCategory,
        String abnormalCategoryText, OperatingAnalysisMetricsView current,
        OperatingAnalysisMetricsView previousPeriod, OperatingAnalysisMetricsView yearAgo) {
}
