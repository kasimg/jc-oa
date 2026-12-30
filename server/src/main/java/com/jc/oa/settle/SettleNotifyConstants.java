package com.jc.oa.settle;

/** 结算流转通知: 模板 key / 变量名 / 变量界面标签与示例 (与 V75 迁移逐字对应)。 */
public final class SettleNotifyConstants {

    /** 提交/重提 → 项目商务负责人 */
    public static final String TPL_SUBMITTED = "settle_apply_submitted";
    /** 到达供应商确认 */
    public static final String TPL_SUPPLIER_CONFIRM = "supplier_confirm";
    /** 供应商确认后 → 总经办 */
    public static final String TPL_GM = "settle_apply_gm";
    /** 总经办通过后 → 财务 */
    public static final String TPL_FIN = "settle_apply_fin";
    /** 已结算 → 发起人 + 供应商 */
    public static final String TPL_DONE = "settle_apply_done";
    /** 任一节点驳回 → 发起人 */
    public static final String TPL_REJECTED = "settle_rejected";
    /** 商务退回 (status 2/3/4) → 对应供应商门户账号 (V447) */
    public static final String TPL_BIZ_RETURNED = "settle_biz_returned";

    /** 成单 (待财务审批) → 财务审批权限人 */
    public static final String TPL_BILL_GEN = "settle_bill_gen";
    /** 财务审批通过 → 供应商 (待上传盖章件与发票) */
    public static final String TPL_BILL_APPROVED = "settle_bill_approved";
    /** 财务审批退回 → 供应商 */
    public static final String TPL_BILL_RETURNED = "settle_bill_returned";
    /** 供应商上传 → 财务确认权限人 */
    public static final String TPL_BILL_FIN_PENDING = "settle_bill_fin_pending";
    /** 财务确认驳回 → 供应商 */
    public static final String TPL_BILL_REJECTED = "settle_bill_rejected";
    /** 财务确认通过 → 结算打款权限人 */
    public static final String TPL_BILL_PAY_PENDING = "settle_bill_pay_pending";
    /** 支付成功 → 供应商 */
    public static final String TPL_BILL_PAID = "settle_bill_paid";
    /** 支付失败 → 供应商 */
    public static final String TPL_BILL_PAY_FAILED = "settle_bill_pay_failed";
    /** 支付失败重付 (回待付款) → 结算打款权限人 */
    public static final String TPL_BILL_REPAY_PENDING = "settle_bill_repay_pending";
    /** 结算申请催办 (财务在催促看板手动发起) → 被催项目负责人 (V226) */
    public static final String TPL_URGE = "settle_urge";

    /** 变量名 (英文; 前端显示 LABEL_*) */
    public static final String VAR_APPLY_CODE = "applyCode";
    public static final String VAR_BILL_CODE = "billCode";
    public static final String VAR_PROJECT_NAME = "projectName";
    public static final String VAR_SUPPLIER_NAME = "supplierName";
    public static final String VAR_MONTH = "month";
    public static final String VAR_PAY_MONTH = "payMonth";
    public static final String VAR_AMOUNT = "amount";
    public static final String VAR_INITIATOR = "initiator";
    public static final String VAR_NODE = "node";
    public static final String VAR_REASON = "reason";
    public static final String VAR_OPERATOR = "operator";
    public static final String VAR_UNDONE_COUNT = "undoneCount";
    public static final String VAR_SUPPLIER_NAMES = "supplierNames";
    public static final String VAR_NOTE = "note";

    /** 变量界面标签 */
    public static final String LABEL_APPLY_CODE = "申请单号";
    public static final String LABEL_BILL_CODE = "结算单号";
    public static final String LABEL_PROJECT_NAME = "项目名称";
    public static final String LABEL_SUPPLIER_NAME = "供应商";
    public static final String LABEL_MONTH = "结算周期";
    public static final String LABEL_PAY_MONTH = "付款月份";
    public static final String LABEL_AMOUNT = "金额合计";
    public static final String LABEL_INITIATOR = "发起人";
    public static final String LABEL_NODE = "审批节点";
    public static final String LABEL_REASON = "驳回意见";
    public static final String LABEL_OPERATOR = "催办人";
    public static final String LABEL_UNDONE_COUNT = "未完成张数";
    public static final String LABEL_SUPPLIER_NAMES = "涉及供应商";
    public static final String LABEL_NOTE = "催办说明";

    /** 变量示例值 (前端预览代入) */
    public static final String SAMPLE_APPLY_CODE = "SA-2603-001";
    public static final String SAMPLE_BILL_CODE = "SB-2603-001";
    public static final String SAMPLE_PROJECT_NAME = "示例项目";
    public static final String SAMPLE_SUPPLIER_NAME = "示例供应商";
    public static final String SAMPLE_MONTH = "2026-03";
    public static final String SAMPLE_PAY_MONTH = "2026-04";
    public static final String SAMPLE_AMOUNT = "12,345.00";
    public static final String SAMPLE_INITIATOR = "张三";
    public static final String SAMPLE_NODE = "商务审批";
    public static final String SAMPLE_REASON = "金额与结算周期不符";
    public static final String SAMPLE_OPERATOR = "李四";
    public static final String SAMPLE_UNDONE_COUNT = "2";
    public static final String SAMPLE_SUPPLIER_NAMES = "示例供应商、示例供应商二";
    public static final String SAMPLE_NOTE = "请尽快完成本月结算申请";

    /** 催办「涉及供应商」变量: 多家以「、」连接; 未完成申请都没挂供应商名时出「—」 */
    public static final String URGE_SUPPLIER_SEP = "、";
    public static final String URGE_SUPPLIER_NONE = "—";

    private SettleNotifyConstants() {
    }
}
