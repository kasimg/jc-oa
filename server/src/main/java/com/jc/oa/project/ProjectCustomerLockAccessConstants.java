package com.jc.oa.project;

/**
 * 所属客户锁定原因可见性权限词值 (消费域自持; 与归属域权限常量双源校验见
 * ProjectCustomerLockVocabularyTest).
 */
public final class ProjectCustomerLockAccessConstants {

    public static final String SETTLE_POINT_PREFIX = "settle.";
    public static final String BILL_POINT_PREFIX = "bill.";
    public static final String SETTLE_BIZ_APPROVE_POINT = "settle.bizApprove";
    public static final String SETTLE_FIN_APPROVE_POINT = "settle.finApprove";
    public static final String REIM_POINT_PREFIX = "reim.";
    public static final String EXPENSE_POINT = "cost.edit";
    public static final String AR_POINT_PREFIX = "ar.";
    public static final String DUNNING_POINT = "dunning";

    private ProjectCustomerLockAccessConstants() {
    }
}
