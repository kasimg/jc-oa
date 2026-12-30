package com.jc.oa.pricinghistory.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import java.util.List;
import java.util.Map;

/**
 * 历史计价台账行 (GET /api/pricingHistory, ticket 06): 客户侧与执行侧独立留存报价、参考价、
 * 结算与调价留痕; 客户侧单价/金额/客户全称 @Masked HIDE 登记, 仅客户侧可见基线放行;
 * 项目经理行内只出执行侧记录, 不泄露承接单价、客户结算价与项目利润.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = PricingHistoryConstants.READ_KEY)
public record PricingHistoryView(String id, String side, String sideText, String entryKind,
        String entryKindText, String bizDate, String period, String applicableFrom, String applicableTo,
        String counterpartyId, String counterpartyName,
        String customerId,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY)
        String customerName,
        String supplierId, String supplierName,
        String baseId, String baseName,
        String projectId, String projectCode, String projectName, String industry, String owner, String pm,
        String stage, String dataType, String unit, String queue,
        List<PricingHistoryConditionView> conditions, String rawNote,
        String sourceDocKind, String sourceDocKindText, String sourceDocId, String sourceDocCode,
        String sourceLineRef, int sourceVersion, String customerPricingId, String executionDetailId,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String arPrice,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String customerAmount,
        String estQty, String qty, String execRefPrice, String execSettlePrice, String priceBasis,
        boolean manualOverride, Integer coef, String bonus, String finalAmount,
        String priceField, String priceBefore, String priceAfter, String effectiveAt,
        String operatorName, String changeReason,
        Map<String, Object> calcBasis, Map<String, Object> snapshot, List<String> missing)
        implements RowProjView {

    /** 项目范围连带裁行 (scope=mine): 行 proj = 项目编号 */
    @Override
    public Object rowProj() {
        return projectCode;
    }
}
