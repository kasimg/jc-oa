package com.jc.oa.expense;

/**
 * 费用域共享常量 (ticket 05): 权限点/读键/费用类别值域/凭证类型/留痕动作。
 * 类别展示词面与 constants/state-texts.json {@code expense.kind} 族逐字一致。
 */
public final class ExpenseConstants {

    /** 权限点: 费用登记与维护 (复用既有「维护成本」点, 财务/管理员/总监基线持有) */
    public static final String EDIT_POINT = "cost.edit";

    public static final String DOMAIN = "expense";
    public static final String KEY_EXPENSES = "expenses";

    /** 费用类别值域 (fin_expense.kind) 与展示词 (state-texts.json expense.kind) */
    public static final String KIND_PROJECT = "project";
    public static final String KIND_PENDING = "pending";
    public static final String KIND_PUBLIC = "public";
    public static final String KIND_PROJECT_TEXT = "项目专项费用";
    public static final String KIND_PENDING_TEXT = "待归属费用";
    public static final String KIND_PUBLIC_TEXT = "公司公共费用";

    /** 凭证类型值域 (fin_expense_voucher.voucher_type) 与展示词 */
    public static final String VOUCHER_INVOICE = "invoice";
    public static final String VOUCHER_REIM = "reim";
    public static final String VOUCHER_OTHER = "other";
    public static final String VOUCHER_BANK_FLOW = "bank_flow";
    public static final String VOUCHER_INVOICE_TEXT = "发票";
    public static final String VOUCHER_REIM_TEXT = "项目报销单";
    public static final String VOUCHER_OTHER_TEXT = "其他凭证";
    public static final String VOUCHER_BANK_FLOW_TEXT = "银行流水";

    /** 留痕动作值域 (fin_expense_log.action) */
    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_CORRECT = "CORRECT";
    public static final String ACTION_REFUND = "REFUND";
    public static final String ACTION_ATTRIBUTE = "ATTRIBUTE";
    public static final String ACTION_PAY = "PAY";
    public static final String ACTION_LINK = "LINK";

    /** 单号前缀与随机字符表 (FY+8 位, 查重重试) */
    public static final String CODE_PREFIX = "FY";
    public static final String CODE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    /** 快照字段键 (留痕前后 JSONB) */
    public static final String SNAP_KIND = "kind";
    public static final String SNAP_PROJECT = "project";
    public static final String SNAP_PROJECT_NAME = "projectName";
    public static final String SNAP_MONTH = "attributionMonth";
    public static final String SNAP_OCCURRED = "occurredOn";
    public static final String SNAP_AMOUNT = "amount";
    public static final String SNAP_CATEGORY = "category";
    public static final String SNAP_PAYEE = "payee";
    public static final String SNAP_REMARK = "remark";
    public static final String SNAP_PAID_ON = "paidOn";
    public static final String SNAP_PAID_AMOUNT = "paidAmount";
    public static final String SNAP_VOUCHER_TYPE = "voucherType";
    public static final String SNAP_VOUCHER_REF = "voucherRef";
    public static final String SNAP_REFUND_AMOUNT = "refundAmount";
    public static final String SNAP_REFUND_DATE = "refundDate";

    private ExpenseConstants() {
    }
}
