package com.jc.oa.demand.enums;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.demand.DemandTexts;

/**
 * 需求优先级 (demand_main.priority, V273): 1 高 / 2 中 (默认) / 3 低。
 *
 * <p>只参与列表排序与行色, 不参与状态机与通知口径; 默认码 = {@code DemandConstants.DEFAULT_PRIORITY}。</p>
 */
public enum DemandPriorityEnum {

    HIGH(1, DemandTexts.PRIORITY_HIGH),
    MIDDLE(2, DemandTexts.PRIORITY_MIDDLE),
    LOW(3, DemandTexts.PRIORITY_LOW);

    private final int code;
    private final String text;

    DemandPriorityEnum(int code, String text) {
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
    public static DemandPriorityEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (DemandPriorityEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (脏码兜空串) */
    public static String textOf(Integer code) {
        DemandPriorityEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }
}