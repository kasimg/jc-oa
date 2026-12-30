package com.jc.oa.pricinghistory;

import java.util.Map;

/**
 * 历史计价台账中文词面单点: 侧别/记录类型/来源单据/缺失标记文案.
 * 状态词与展示词集中一处, 与 Web 端展示口径对应.
 */
public final class PricingHistoryTexts {

    private static final Map<String, String> SIDE = Map.of(
            PricingHistoryConstants.SIDE_CUSTOMER, "客户侧",
            PricingHistoryConstants.SIDE_EXECUTION, "执行侧");

    private static final Map<String, String> ENTRY_KIND = Map.of(
            PricingHistoryConstants.KIND_INQUIRY, "询报价",
            PricingHistoryConstants.KIND_CUSTOMER_PRICING, "承接报价",
            PricingHistoryConstants.KIND_CUSTOMER_SETTLEMENT, "客户结算",
            PricingHistoryConstants.KIND_CUSTOMER_GROSS, "客户含税总额结算",
            PricingHistoryConstants.KIND_EXECUTION_DETAIL, "执行计价明细",
            PricingHistoryConstants.KIND_SUPPLIER_REFERENCE, "供应商参考价",
            PricingHistoryConstants.KIND_SUPPLIER_REMOVED, "移除供应商挂载",
            PricingHistoryConstants.KIND_BASE_REFERENCE, "基地参考价",
            PricingHistoryConstants.KIND_EXECUTION_SETTLEMENT, "执行结算",
            PricingHistoryConstants.KIND_PRICE_CHANGE, "价格变动");

    private static final Map<String, String> SOURCE_DOC = Map.of(
            PricingHistoryConstants.DOC_INQUIRY, "询报价记录",
            PricingHistoryConstants.DOC_PROJECT_PRICING, "项目计价",
            PricingHistoryConstants.DOC_CUSTOMER_SETTLEMENT, "客户结算",
            PricingHistoryConstants.DOC_SETTLE_APPLY, "结算申请");

    private static final Map<String, String> MISSING = Map.ofEntries(
            Map.entry(PricingHistoryConstants.MISSING_PROJECT, "项目归属缺失"),
            Map.entry(PricingHistoryConstants.MISSING_INDUSTRY, "行业缺失"),
            Map.entry(PricingHistoryConstants.MISSING_OWNER, "负责人缺失"),
            Map.entry(PricingHistoryConstants.MISSING_AR_PRICE, "客户侧单价缺失"),
            Map.entry(PricingHistoryConstants.MISSING_CUSTOMER_SETTLE_PRICE, "客户结算单价缺失"),
            Map.entry(PricingHistoryConstants.MISSING_QTY, "数量缺失"),
            Map.entry(PricingHistoryConstants.MISSING_CUSTOMER_PRICING, "客户计价行归属缺失"),
            Map.entry(PricingHistoryConstants.MISSING_EXEC_REF_PRICE, "执行参考价缺失"),
            Map.entry(PricingHistoryConstants.MISSING_PRICE_SOURCE, "取价来源缺失"),
            Map.entry(PricingHistoryConstants.MISSING_APPLICABLE_PERIOD, "适用期间缺失"),
            Map.entry(PricingHistoryConstants.MISSING_CUSTOMER_ARCHIVE, "客户档案缺失"),
            Map.entry(PricingHistoryConstants.MISSING_OWNERSHIP, "归属缺失"));

    private static final Map<String, String> PRICE_FIELD = Map.of(
            PricingHistoryConstants.PRICE_FIELD_AR, "承接/客户单价",
            PricingHistoryConstants.PRICE_FIELD_EXEC_REF, "执行参考价");

    private PricingHistoryTexts() {
    }

    public static String side(String code) {
        return SIDE.getOrDefault(code == null ? "" : code, code == null ? "" : code);
    }

    public static String entryKind(String code) {
        return ENTRY_KIND.getOrDefault(code == null ? "" : code, code == null ? "" : code);
    }

    public static String sourceDocKind(String code) {
        return SOURCE_DOC.getOrDefault(code == null ? "" : code, code == null ? "" : code);
    }

    public static String missing(String code) {
        return MISSING.getOrDefault(code == null ? "" : code, code == null ? "" : code);
    }

    public static String priceField(String code) {
        return PRICE_FIELD.getOrDefault(code == null ? "" : code, code == null ? "" : code);
    }
}
