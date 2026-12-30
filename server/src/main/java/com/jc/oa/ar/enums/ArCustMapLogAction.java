package com.jc.oa.ar.enums;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.audit.LogAction;

/**
 * fin_cust_map_log 留痕「动作码 + 文案」配对枚举 (原站「映射变更留痕」)。
 * 动态段 = pdf 名与客户名 (新增/更新两侧), 由 ArFactory.custMapLog 填充。
 * format 样板收编 common LogAction 单源 (2026-11-01 写法统一刀)。
 */
public enum ArCustMapLogAction implements LogAction {

    /** 「新增映射 {pdf} → {客户}」 */
    CREATE(ArConstants.CREATE, "新增映射 %s → %s"),

    /** 「更新映射 {旧pdf} → {新pdf}」 */
    UPDATE(ArConstants.UPDATE, "更新映射 %s → %s");

    private final String code;
    private final String text;

    ArCustMapLogAction(String code, String text) {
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
