package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;

/**
 * 经营总览项目行 (GET /api/operatingOverview, ticket 08):
 * 统计期内有业务发生的项目 (含早期开工存量项目), 并列全期预估 (预报段 scope=full_period)、
 * 已确认收支、实际收付与期末待收待付; 业务发生时归属快照, 历史未知标待核实;
 * 异常四类分列 (亏损/成本超预期/回款逾期/结算缺失), 约定期限内待收仅列待办不计逾期.
 * 行 scope=mine 按 proj 项目并集裁行; 客户侧金额/客户全称/收入预估 HIDE, 执行侧金额 VISIBLE.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_OVERVIEW)
public record OperatingProjectRowView(String proj, String projectName, String customer,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY)
        String customerName,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY)
        String customerShort,
        String industry, List<String> tags, String owner, List<String> owners, String pm,
        String metadataSource, boolean needsVerify, List<String> pendingVerify,
        List<String> businessMonths, String forecastScope, String forecastLabel,
        OperatingForecastView forecast, OperatingMetricsView period,
        int overdueCount, int overdueDays, int pendingCollectionCount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String overdueAmount,
        List<String> abnormalCategories) implements RowProjView {

    @Override
    public Object rowProj() {
        return proj;
    }
}
