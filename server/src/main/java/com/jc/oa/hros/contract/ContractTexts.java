package com.jc.oa.hros.contract;

/**
 * 人事合同族文案单源 (红线 C21): 动作 tips / 逐行错误 / 批量空提示。
 */
public final class ContractTexts {

    public static final String TIP_RENEW = "批量续签合同成功";
    public static final String TIP_BATCH_FINALIZE = "批量办结合同成功";
    public static final String TIP_BATCH_REMOVE = "批量解除合同成功";
    public static final String TIP_BATCH_TERMINATE = "批量终止合同成功";

    /** 逐行错误句式 (与人事流程层同形: 员工/合同名 + 冒号 + 原因) */
    public static final String BATCH_ROW_FAILED = "%s：%s";

    /** 续签新合同编号后缀 (原合同号 + 后缀 + 第几次) */
    public static final String RENEW_NO_TEMPLATE = "%s-R%d";

    /** 解除/终止动作名 (日期越界文案与 tips 共用) */
    public static final String ACTION_REMOVE = "解除";
    public static final String ACTION_TERMINATE = "终止";

    /** 无固定期限合同的结束日占位文案 */
    public static final String OPEN_ENDED_LABEL = "长期";

    private ContractTexts() {
    }
}
