package com.jc.oa.project;

/**
 * 所属客户锁定判定跨域证据词值 (消费域自持; 与归属域常量/枚举的双源校验见
 * ProjectCustomerLockVocabularyTest, 归属域改词表时该测试先红).
 */
public final class ProjectCustomerLockEvidenceConstants {

    /** reim_reimbursement.fee_type 项目费用 (ReimMapping.feeTypeValue(ReimConstants.FEE_PROJECT)). */
    public static final int REIM_FEE_PROJECT = 1;

    /** fin_expense.kind 项目专项费用 (ExpenseConstants.KIND_PROJECT). */
    public static final String EXPENSE_KIND_PROJECT = "project";

    /** fin_invoice.direction 销项 (ArMapping.dirText 销项). */
    public static final int INVOICE_DIRECTION_OUT = 1;

    /** fin_receivable.status 已回款 (ArConstants.REC_STATUS_PAID). */
    public static final int RECEIVABLE_STATUS_PAID = 2;

    /** settle_apply.status 草稿 (SettleConstants.APPLY_STATUS_DRAFT). */
    public static final int SETTLE_APPLY_STATUS_DRAFT = 0;

    /** settle_apply_step.action 正式提交类步骤区间 (V15: 1 提交 ~ 6 财务驳回; 0 存草稿不算). */
    public static final int SETTLE_STEP_ACTION_FIRST = 1;
    public static final int SETTLE_STEP_ACTION_LAST = 6;

    /** biz_trail_record.doc_type / kind / action 与金额归属历史字段词值. */
    public static final String TRAIL_DOC_SALES_INVOICE = "sales_invoice";
    public static final String TRAIL_DOC_RECEIVABLE = "receivable";
    public static final String TRAIL_DOC_RECEIPT = "receipt";
    public static final String TRAIL_DOC_SETTLE_APPLY = "settle_apply";
    public static final String TRAIL_DOC_CUSTOMER_SETTLEMENT = "customer_settlement";
    public static final String TRAIL_KIND_FIELD_CHANGE = "FIELD_CHANGE";
    public static final String TRAIL_KIND_STATUS_CHANGE = "STATUS_CHANGE";
    public static final String TRAIL_ACTION_SUBMIT = "SUBMIT";
    public static final String TRAIL_ACTION_CREATE = "CREATE";
    public static final String TRAIL_ACTION_CORRECT = "CORRECT";
    public static final String TRAIL_FIELD_PROJECT = "project";

    /** prj_change_log.action 发起结算申请 (ProjectLogActionEnum.SETTLE_SUBMIT). */
    public static final String PROJECT_LOG_SETTLE_SUBMIT = "发起结算申请";

    private ProjectCustomerLockEvidenceConstants() {
    }
}
