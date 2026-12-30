package com.jc.oa.demand.enums;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.demand.DemandTexts;

/**
 * 需求状态 (demand_main.status, V273): 0 待受理 / 1 处理中 / 2 待验收 / 3 已完成 /
 * 4 已驳回 / 5 已取消。
 *
 * <p>合法迁移仅六条: 0→1 受理 / 0→4 驳回 / 0→5 撤回 / 1→2 完成 / 2→1 退回 / 2→3 验收通过
 * (admin 强制完成同 2→3); 3/4/5 为终态, 再操作拒 DEMAND-1010。逾期未验收不落库 (读侧现算),
 * 状态码与 {@link DemandTexts#STATE_TEXT} 下标一一对齐。</p>
 */
public enum DemandStatusEnum {

    PENDING(0, DemandTexts.STATE_PENDING),
    PROCESSING(1, DemandTexts.STATE_PROCESSING),
    WAITING_ACCEPT(2, DemandTexts.STATE_WAITING_ACCEPT),
    DONE(3, DemandTexts.STATE_DONE),
    REJECTED(4, DemandTexts.STATE_REJECTED),
    CANCELLED(5, DemandTexts.STATE_CANCELLED);

    private final int code;
    private final String text;

    DemandStatusEnum(int code, String text) {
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
    public static DemandStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (DemandStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限值域, 脏码兜空串不炸列表) */
    public static String textOf(Integer code) {
        DemandStatusEnum value = ofCode(code);
        return value == null ? OaConstants.EMPTY : value.text;
    }

    /** 终态判定 (已完成/已驳回/已取消): 再操作或留言一律拒 DEMAND-1010 */
    public boolean isClosed() {
        return this == DONE || this == REJECTED || this == CANCELLED;
    }
}