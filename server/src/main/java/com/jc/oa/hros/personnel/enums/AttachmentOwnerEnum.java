package com.jc.oa.hros.personnel.enums;

/** 附件归属类型码 (V142 hros_emp_attachment.owner_type)。 */
public enum AttachmentOwnerEnum {

    EMPLOYEE(1, "员工"),
    CONTRACT(2, "合同"),
    ENTRY_FORM(3, "入职登记表");

    private final int code;
    private final String text;

    AttachmentOwnerEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }
}
