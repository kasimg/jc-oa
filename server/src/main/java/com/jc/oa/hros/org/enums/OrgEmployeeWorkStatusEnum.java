package com.jc.oa.hros.org.enums;

/**
 * 组织侧只读的员工在职状态词面 (试用/正式/待离职 = 1/2/3, 与人事域 WorkStatusEnum 同码)。
 * 为什么在本域单列: 人事域已依赖组织域 (部门合并事件监听), 组织域反向 import 人事枚举
 * 会形成域循环 (ArchUnit domains_must_be_free_of_cycles); 本枚举只承载列表文案。
 */
public enum OrgEmployeeWorkStatusEnum {

    PROBATION(1, "试用"),
    FORMAL(2, "正式"),
    PRE_LEAVE(3, "待离职");

    private final int code;
    private final String text;

    OrgEmployeeWorkStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 文案 (未登记码折空串, 不炸列表) */
    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (OrgEmployeeWorkStatusEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
