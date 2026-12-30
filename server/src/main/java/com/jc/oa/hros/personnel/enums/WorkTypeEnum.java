package com.jc.oa.hros.personnel.enums;

/** 用工性质码 (探测证实 0=全职; 其余码值为沙箱同族补齐, 不冒充原站码)。 */
public enum WorkTypeEnum {

    FULL_TIME(0, "全职"),
    INTERN(1, "实习"),
    PART_TIME(2, "兼职"),
    LABOR(3, "劳务"),
    OTHER(4, "其他");

    private final int code;
    private final String text;

    WorkTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static WorkTypeEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (WorkTypeEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    public static String textOf(Integer code) {
        WorkTypeEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
