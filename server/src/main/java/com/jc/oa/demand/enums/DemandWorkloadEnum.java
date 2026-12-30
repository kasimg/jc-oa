package com.jc.oa.demand.enums;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.demand.DemandTexts;

/**
 * 需求工作量档位 (demand_main.workload, V273): 1 轻 / 2 中 / 3 重。
 *
 * <p>受理人完成 (1→2) 时必填; 统计加权分 = Σ workload (轻 1 / 中 2 / 重 3, 码即权重)。</p>
 */
public enum DemandWorkloadEnum {

    LIGHT(1, DemandTexts.WORKLOAD_LIGHT),
    MEDIUM(2, DemandTexts.WORKLOAD_MEDIUM),
    HEAVY(3, DemandTexts.WORKLOAD_HEAVY);

    private final int code;
    private final String text;

    DemandWorkloadEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (null / 未登记码 → null) */
    public static DemandWorkloadEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (DemandWorkloadEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (脏码兜空串) */
    public static String textOf(Integer code) {
        DemandWorkloadEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}