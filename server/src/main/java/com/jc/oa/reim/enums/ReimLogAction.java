package com.jc.oa.reim.enums;

import com.jc.oa.common.audit.LogAction;

/**
 * reim_log 留痕「动作码 + 文案」配对枚举 (V18 列注释值域; 收编)。
 * 文案与契约 §2 逐字; %s/%d 为动态段; FINANCE/FINANCE_PATCH 的 detail 是打款备注/改档备注
 * 复合现算, 调用点走 addRaw (builder 在 ReimArchiveWriteService.Result)。
 * format 样板 (含 null 文案防御) 收编 common LogAction 单源 (2026-11-01 写法统一刀)。
 */
public enum ReimLogAction implements LogAction {

    /** 发起报销申请 */
    APPLY("APPLY", "发起报销申请"),

    /** 财务审批通过 (detail = approveLog 现算) */
    FINANCE("FINANCE", null),

    /** 财务补定档, 状态不变 (detail = patchLog(...) 现算) */
    FINANCE_PATCH("FINANCE_PATCH", null),

    /** 总经办审批通过, 生成付款待办 */
    GM("GM", "总经办审批通过，生成付款待办"),

    /** 驳回 (动态段: 驳回意见) */
    REJECT("REJECT", "驳回 · %s"),

    /** 修改并重新提交 (动态段: 版本次) */
    REDO("REDO", "修改并重新提交（第 %d 版）"),

    /** 支付成功, 打款完成 · 计入项目支出 */
    PAY("PAY", "支付成功，打款完成 · 计入项目支出"),

    /** 引擎链整单通过, 入待付款池 (刀3 迁引擎; 替代 FINANCE+GM 两级留痕) */
    APPROVAL("APPROVAL", "引擎审批通过，进入待付款"),

    /** 引擎链驳回/撤销 (动态段: 驳回意见或撤销落库词) */
    APPROVAL_REJECT("APPROVAL_REJECT", "引擎驳回 · %s"),

    /** 财务调整费用归属月 (V382; 动态段: 原归属月/新归属月) */
    ATTRIBUTION_MONTH("ATTRIBUTION_MONTH", "调整费用归属月 · %s → %s");

    private final String code;
    private final String text;

    ReimLogAction(String code, String text) {
        this.code = code;
        this.text = text;
    }

    public String code() {
        return code;
    }

    public String text() {
        return text;
    }
}
