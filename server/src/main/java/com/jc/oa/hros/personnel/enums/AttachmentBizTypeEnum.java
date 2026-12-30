package com.jc.oa.hros.personnel.enums;

/** 附件材料类型码 (V142 hros_emp_attachment.biz_type)。 */
public enum AttachmentBizTypeEnum {

    OTHER(0, "其他"),
    PHOTO(1, "员工照片"),
    ID_FRONT(2, "身份证人像面"),
    ID_BACK(3, "身份证国徽面"),
    DEGREE_CERT(4, "学位证书"),
    GRADUATION_CERT(5, "毕业证书"),
    LEAVE_PROVE(6, "前公司离职证明"),
    AWARD_PROVE(7, "奖励证明"),
    NO_CRIME_PROVE(8, "无犯罪证明"),
    CONTRACT(9, "合同附件");

    private final int code;
    private final String text;

    AttachmentBizTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static AttachmentBizTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttachmentBizTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        AttachmentBizTypeEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
