package com.jc.oa.hros.personnel.enums;

import com.jc.oa.hros.personnel.PersonnelFlowTexts;

/**
 * 离职原因分组 (原站 leave_reason/list 5 组; 组与条目都带 is_enable,
 * 退休/非正常离职/自动离职三组原站 is_enable=false 仍可读)。
 */
public enum LeaveReasonGroupEnum {

    VOLUNTARY(1, PersonnelFlowTexts.LEAVE_REASON_GROUP_VOLUNTARY, true),
    PASSIVE(2, PersonnelFlowTexts.LEAVE_REASON_GROUP_PASSIVE, true),
    RETIRE(3, PersonnelFlowTexts.LEAVE_REASON_GROUP_RETIRE, false),
    ABNORMAL(4, PersonnelFlowTexts.LEAVE_REASON_GROUP_ABNORMAL, false),
    AUTO(5, PersonnelFlowTexts.LEAVE_REASON_GROUP_AUTO, false);

    private final int code;
    private final String text;
    private final boolean enabled;

    LeaveReasonGroupEnum(int code, String text, boolean enabled) {
        this.code = code;
        this.text = text;
        this.enabled = enabled;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public boolean enabled() {
        return enabled;
    }
}
