package com.jc.oa.hros.personnel.enums;

/** 亲属/联系人关系码 (V142 hros_emp_emergency / hros_emp_family 共用)。 */
public enum RelationshipEnum {

    FATHER(1, "父亲"),
    MOTHER(2, "母亲"),
    SPOUSE(3, "配偶"),
    CHILD(4, "子女"),
    SIBLING(5, "兄弟姐妹"),
    FRIEND(6, "朋友"),
    OTHER(7, "其他");

    private final int code;
    private final String text;

    RelationshipEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static RelationshipEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (RelationshipEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        RelationshipEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
