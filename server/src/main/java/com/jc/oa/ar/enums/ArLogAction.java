package com.jc.oa.ar.enums;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.audit.LogAction;

/**
 * fin_ar_log 留痕「动作码 + 文案」配对枚举 (V16 列注释值域; 收编, 码与文案物理同点)。
 * 文案与契约 §2 逐字; %s/%d 为 String.format 动态段; detail 复合现算的调用点走 addRaw。
 * CREATE 引 ArConstants —— 三张 log 表共用值域单源 (fin_ar_log/fin_cust_map_log/fin_invoice_log)。
 * format 样板收编 common LogAction 单源 (2026-11-01 写法统一刀)。
 */
public enum ArLogAction implements LogAction {

    /** 手动录入 */
    CREATE(ArConstants.CREATE, "AR 手动录入"),

    /** 录入完成, 进入回款跟踪 */
    ENTRY_DONE("ENTRY_DONE", "录入完成, 进入回款跟踪"),

    /** 确认收款到账 */
    RECEIVE("RECEIVE", "确认收款到账"),

    /** 开票并生成待收款 */
    INVOICE("INVOICE", "开票并生成待收款"),

    /** 上传客户结算单 (动态段: 个数) */
    CUST_BILL("CUST_BILL", "上传客户结算单 %d 个"),

    /** 记录催收 (动态段: 催收方式) */
    DUNNING("DUNNING", "记录催收 · %s");

    private final String code;
    private final String text;

    ArLogAction(String code, String text) {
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
