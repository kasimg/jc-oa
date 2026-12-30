package com.jc.oa.common.trail.enums;

import java.util.ArrayList;
import java.util.List;

/**
 * 统一业务留痕单据类型 (ticket 02 覆盖五类业务链 + 对账): 客户侧/执行侧/对账侧三分用于读侧脱敏。
 * 未知类型按客户敏感侧处理 (fail-closed: 非金额角色看不到未知单据的敏感金额)。
 */
public enum TrailDocTypeEnum {

    CUSTOMER_SETTLEMENT("customer_settlement", "客户结算", Side.CUSTOMER),
    /** 询报价记录 (ticket 03): 客户侧报价与未成交记录, 执行侧非金额角色整类不可见 */
    INQUIRY_QUOTE("inquiry_quote", "询报价记录", Side.CUSTOMER),
    SALES_INVOICE("sales_invoice", "销项发票", Side.CUSTOMER),
    RECEIVABLE("receivable", "应收单", Side.CUSTOMER),
    RECEIPT("receipt", "客户回款", Side.CUSTOMER),
    SETTLE_APPLY("settle_apply", "结算申请", Side.EXECUTION),
    SETTLE_BILL("settle_bill", "结算单", Side.EXECUTION),
    SETTLE_PAYMENT("settle_payment", "供应商付款", Side.EXECUTION),
    RECONCILE_DIFF("reconcile_diff", "结算开票差异", Side.RECONCILIATION),
    RECONCILE_CONFIRM("reconcile_confirm", "对账确认", Side.RECONCILIATION),
    /** 项目经营核算 (ticket 07): 预估调整/核算确认/受影响重算结果变更; 含客户收入与隐藏利润, 归客户敏感侧 */
    PROJECT_ACCOUNTING("project_accounting", "项目经营核算", Side.CUSTOMER);

    /** 单据侧: 客户侧(客户金额) / 执行侧(供应商执行) / 对账侧(差异与确认快照) */
    public enum Side {
        CUSTOMER, EXECUTION, RECONCILIATION
    }

    private final String code;
    private final String text;
    private final Side side;

    TrailDocTypeEnum(String code, String text, Side side) {
        this.code = code;
        this.text = text;
        this.side = side;
    }

    public String code() {
        return code;
    }

    public String text() {
        return text;
    }

    public Side side() {
        return side;
    }

    public static TrailDocTypeEnum of(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        for (TrailDocTypeEnum item : values()) {
            if (item.code.equalsIgnoreCase(value) || item.text.equals(value)) {
                return item;
            }
        }
        return null;
    }

    public static String textOf(String code) {
        TrailDocTypeEnum item = of(code);
        return item == null ? (code == null ? "" : code) : item.text;
    }

    /** 客户敏感侧 (客户侧 + 对账侧): 非金额角色读时间线整类不发 */
    public static List<String> customerSensitiveCodes() {
        List<String> out = new ArrayList<>();
        for (TrailDocTypeEnum item : values()) {
            if (item.side != Side.EXECUTION) {
                out.add(item.code);
            }
        }
        return out;
    }

    /** 执行侧单据编码 (供应商会话只看执行侧) */
    public static List<String> executionCodes() {
        List<String> out = new ArrayList<>();
        for (TrailDocTypeEnum item : values()) {
            if (item.side == Side.EXECUTION) {
                out.add(item.code);
            }
        }
        return out;
    }

    /** 是否客户敏感侧 (客户侧/对账侧/未知类型 fail-closed) */
    public static boolean isCustomerSensitive(String code) {
        TrailDocTypeEnum item = of(code);
        return item == null || item.side != Side.EXECUTION;
    }
}
