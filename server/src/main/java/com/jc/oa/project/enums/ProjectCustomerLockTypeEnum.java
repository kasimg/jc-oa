package com.jc.oa.project.enums;

/**
 * 所属客户永久锁定事实类型 (ADR 0014). ticket 02 只含生产事实; ticket 03/04 在末尾追加
 * 结算/财务事实, 并同步在对应写入口 recordFact + 查询侧存量证据 (如可追溯历史).
 */
public enum ProjectCustomerLockTypeEnum {

    /** 填报过项目日报 (即使零量日报, 删除后仍锁) */
    DAILY_REPORT("daily_report", "已填报项目日报"),

    /** 项目手填完成量曾大于零 (含遗留完成量基线) */
    MANUAL_DONE("manual_done", "项目手填完成量曾大于零"),

    /** 基地任务日报完成量曾大于零 */
    BASE_TASK_DONE("base_task_done", "基地任务日报完成量曾大于零"),

    /** 项目报销 (含已驳回/删除, 发生即永久锁定) */
    REIMBURSEMENT("reimbursement", "已发生项目报销"),

    /** 项目专项费用 (财务直接登记或待归属转项目) */
    PROJECT_EXPENSE("project_expense", "已发生项目专项费用"),

    /** 销项开票 */
    INVOICE("invoice", "已发生开票"),

    /** 应收录入/开票生成应收 */
    RECEIVABLE("receivable", "已发生应收"),

    /** 客户回款到账 (含历史已回款应收) */
    RECEIPT("receipt", "已发生客户回款"),

    /** 供应商结算申请曾正式提交 (含直接发起/草稿提交, 退回删除不解锁) */
    SUPPLIER_SETTLE_SUBMIT("supplier_settle_submit", "已正式提交供应商结算申请"),

    /** 曾录入客户结算 (含明细与含税总额, 无明细也算) */
    CUSTOMER_SETTLE("customer_settle", "已录入客户结算");

    private final String code;
    private final String reason;

    ProjectCustomerLockTypeEnum(String code, String reason) {
        this.code = code;
        this.reason = reason;
    }

    public String code() {
        return code;
    }

    /** 面向项目维护界面的可见原因 (不得含金额/单据等敏感细节) */
    public String reason() {
        return reason;
    }

    /** DB 码反查; 未知/脏值返回 null (忽略) */
    public static ProjectCustomerLockTypeEnum ofCode(String code) {
        for (ProjectCustomerLockTypeEnum value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        return null;
    }
}
