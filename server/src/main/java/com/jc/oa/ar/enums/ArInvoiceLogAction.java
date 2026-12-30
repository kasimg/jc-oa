package com.jc.oa.ar.enums;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.audit.LogAction;

/**
 * fin_invoice_log 留痕「动作码 + 文案」配对枚举 (V17; 开票即写一痕 CREATE)。
 * 文案为三段动态 (票种/金额/项目号), 由 ArFactory.invoiceLog 填充。
 * format 样板收编 common LogAction 单源 (2026-11-01 写法统一刀)。
 */
public enum ArInvoiceLogAction implements LogAction {

    /** 开票留痕 (V17 BR-AR-2): 「销项{票种} {金额} · 项目 {编号}」 */
    CREATE(ArConstants.CREATE, "销项%s %s · 项目 %s");

    private final String code;
    private final String text;

    ArInvoiceLogAction(String code, String text) {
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
