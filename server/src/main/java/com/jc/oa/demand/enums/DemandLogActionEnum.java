package com.jc.oa.demand.enums;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.demand.DemandTexts;

/**
 * 需求流水动作 (demand_log.action, V273): 12 值, 码即库值 (与 V273 CHECK 清单逐字一致)。
 *
 * <p>每次成功状态迁移恰落一行流水; 受理/完成/驳回为受理人侧, 提交/编辑/撤回/留言/退回/验收
 * 为提交人侧, 代录/改派/强制完成为 admin 侧 (admin_override 标记照旧)。流水 append-only,
 * 动作只增不删 —— 增动作 = 新迁移补 CHECK 清单同批。</p>
 */
public enum DemandLogActionEnum {

    SUBMIT("submit", DemandTexts.ACT_SUBMIT),
    EDIT("edit", DemandTexts.ACT_EDIT),
    ACCEPT("accept", DemandTexts.ACT_ACCEPT),
    REJECT("reject", DemandTexts.ACT_REJECT),
    CANCEL("cancel", DemandTexts.ACT_CANCEL),
    FINISH("finish", DemandTexts.ACT_FINISH),
    RETURN("return", DemandTexts.ACT_RETURN),
    VERIFY("verify", DemandTexts.ACT_VERIFY),
    FORCE_FINISH("force_finish", DemandTexts.ACT_FORCE_FINISH),
    REASSIGN("reassign", DemandTexts.ACT_REASSIGN),
    PROXY_CREATE("proxy_create", DemandTexts.ACT_PROXY_CREATE),
    COMMENT("comment", DemandTexts.ACT_COMMENT);

    private final String code;
    private final String text;

    DemandLogActionEnum(String code, String text) {
        this.code = code;
        this.text = text;
    }

    public String code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (null / 未登记码 → null) */
    public static DemandLogActionEnum ofCode(String code) {
        if (code == null) {
            return null;
        }
        for (DemandLogActionEnum value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (脏码兜空串) */
    public static String textOf(String code) {
        DemandLogActionEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}