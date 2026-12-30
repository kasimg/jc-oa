package com.jc.oa.reconcile;

import java.util.List;
import java.util.Map;
/**
 * 跨月对账异常与待办中心常量 (ticket 10): 分类/类型词面与 state-texts.json
 * reconcile.exception_kind / reconcile.exception_category 族逐字一致;
 * 待办与异常分开, 累计超支按项目累计口径识别, 不因单月只有支出误报。
 */
public final class ReconcileExceptionConstants {

    /** 类型: 待办 */
    public static final String KIND_TODO = "TODO";
    /** 类型: 异常 */
    public static final String KIND_EXCEPTION = "EXCEPTION";
    /** 类型展示词: 待办 */
    public static final String KIND_TODO_TEXT = "待办";
    /** 类型展示词: 异常 */
    public static final String KIND_EXCEPTION_TEXT = "异常";

    /** 分类: 先开票待关联结算 (待办) */
    public static final String CAT_INVOICE_PENDING_LINK = "INVOICE_PENDING_LINK";
    /** 分类: 客户已结算未开票 (待办) */
    public static final String CAT_SETTLE_UNINVOICED = "SETTLE_UNINVOICED";
    /** 分类: 逐票结算开票差异 (异常) */
    public static final String CAT_INVOICE_DIFF = "INVOICE_DIFF";
    /** 分类: 回款金额差异 (异常, 已回款改票后的到账金额与发票价税合计差额) */
    public static final String CAT_RECEIPT_DIFF = "RECEIPT_DIFF";
    /** 分类: 已开票未回款 (账期内待办) */
    public static final String CAT_INVOICE_UNPAID = "INVOICE_UNPAID";
    /** 分类: 已开票未回款 (逾期异常) */
    public static final String CAT_INVOICE_OVERDUE = "INVOICE_OVERDUE";
    /** 分类: 供应商已结算未成单 (待办) */
    public static final String CAT_APPLY_UNBILLED = "APPLY_UNBILLED";
    /** 分类: 结算单未付清 (待办) */
    public static final String CAT_BILL_UNPAID = "BILL_UNPAID";
    /** 分类: 累计超支 (异常) */
    public static final String CAT_CUMULATIVE_OVERSPEND = "CUMULATIVE_OVERSPEND";

    /** 分类展示词 (与 state-texts.json 同源) */
    public static final String TEXT_INVOICE_PENDING_LINK = "先开票待关联结算";
    public static final String TEXT_SETTLE_UNINVOICED = "客户已结算未开票";
    public static final String TEXT_INVOICE_DIFF = "逐票结算开票差异";
    public static final String TEXT_RECEIPT_DIFF = "回款金额差异";
    public static final String TEXT_INVOICE_UNPAID = "已开票未回款";
    public static final String TEXT_INVOICE_OVERDUE = "已开票未回款（逾期）";
    public static final String TEXT_APPLY_UNBILLED = "供应商已结算未成单";
    public static final String TEXT_BILL_UNPAID = "结算单未付清";
    public static final String TEXT_CUMULATIVE_OVERSPEND = "累计超支";

    /** 分类展示序 (列表排序) */
    public static final List<String> CATEGORY_ORDER = List.of(CAT_INVOICE_PENDING_LINK,
            CAT_SETTLE_UNINVOICED, CAT_INVOICE_DIFF, CAT_RECEIPT_DIFF, CAT_INVOICE_UNPAID,
            CAT_INVOICE_OVERDUE, CAT_APPLY_UNBILLED, CAT_BILL_UNPAID, CAT_CUMULATIVE_OVERSPEND);

    /** 分类码 → 展示词单源 (与 state-texts.json 同族) */
    private static final Map<String, String> CATEGORY_TEXTS = Map.of(
            CAT_INVOICE_PENDING_LINK, TEXT_INVOICE_PENDING_LINK,
            CAT_SETTLE_UNINVOICED, TEXT_SETTLE_UNINVOICED,
            CAT_INVOICE_DIFF, TEXT_INVOICE_DIFF,
            CAT_RECEIPT_DIFF, TEXT_RECEIPT_DIFF,
            CAT_INVOICE_UNPAID, TEXT_INVOICE_UNPAID,
            CAT_INVOICE_OVERDUE, TEXT_INVOICE_OVERDUE,
            CAT_APPLY_UNBILLED, TEXT_APPLY_UNBILLED,
            CAT_BILL_UNPAID, TEXT_BILL_UNPAID,
            CAT_CUMULATIVE_OVERSPEND, TEXT_CUMULATIVE_OVERSPEND);

    /** 引用单据类型 */
    public static final String REF_INVOICE = "invoice";
    public static final String REF_RECEIVABLE = "receivable";
    public static final String REF_SETTLE = "settle";
    public static final String REF_APPLY = "apply";
    public static final String REF_BILL = "bill";
    public static final String REF_PROJECT = "project";

    /** 结算单状态: 支付成功 (整单付清); 已退回释放申请不计 */
    public static final int BILL_PAID_STATUS = 3;
    public static final int BILL_RETURNED_STATUS = 7;
    /** 结算申请状态: 已结算 */
    public static final int APPLY_SETTLED_STATUS = 5;

    private ReconcileExceptionConstants() {
    }

    public static String kindText(String kind) {
        return KIND_EXCEPTION.equals(kind) ? KIND_EXCEPTION_TEXT : KIND_TODO_TEXT;
    }

    public static String categoryText(String code) {
        if (code == null) {
            return "";
        }
        return CATEGORY_TEXTS.getOrDefault(code, code);
    }

    /** 分类码归一 (接受码或展示词; 未识别返回空串) */
    public static String categoryCode(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        for (String code : CATEGORY_ORDER) {
            if (code.equalsIgnoreCase(value) || categoryText(code).equals(value)) {
                return code;
            }
        }
        return "";
    }

    /** 是否客户侧分类 (非金额/执行侧角色不可见) */
    public static boolean customerSide(String code) {
        return CAT_INVOICE_PENDING_LINK.equals(code) || CAT_SETTLE_UNINVOICED.equals(code)
                || CAT_INVOICE_DIFF.equals(code) || CAT_RECEIPT_DIFF.equals(code)
                || CAT_INVOICE_UNPAID.equals(code) || CAT_INVOICE_OVERDUE.equals(code)
                || CAT_CUMULATIVE_OVERSPEND.equals(code);
    }

    public static int categoryOrder(String code) {
        int index = CATEGORY_ORDER.indexOf(code);
        return index < 0 ? CATEGORY_ORDER.size() : index;
    }
}
