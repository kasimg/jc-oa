package com.jc.oa.hros.personnel.enums;

/** 员工来源码 (V142 hros_employee.entry_source): 手动添加 / 扫码入职 / 审批入职。 */
public enum EntrySourceEnum {

    MANUAL(1, "手动添加"),
    QR_ENTRY(2, "扫码入职"),
    APPROVAL_ENTRY(3, "审批入职");

    private final int code;
    private final String text;

    EntrySourceEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (EntrySourceEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
