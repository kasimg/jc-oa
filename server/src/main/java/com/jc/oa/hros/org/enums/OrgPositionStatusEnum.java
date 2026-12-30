package com.jc.oa.hros.org.enums;

/**
 * 岗位状态值域枚举 (V131 hros_position.status)。
 * 〔实测依据 org.md §7.3〕岗位 1=启用 / 2=停用, 与部门 2=启用 / 1=停用**反向**
 * (§7.1 同轮钉正) —— 两实体禁共用枚举, 部门侧另有 {@link OrgDepartmentStatusEnum}。
 */
public enum OrgPositionStatusEnum {

    OPEN(1, "启用"),
    DISABLED(2, "停用");

    private final int code;
    private final String text;

    OrgPositionStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 可空语义方法: null/脏码折空串, 不炸导出与列表 */
    public static OrgPositionStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (OrgPositionStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (脏码折空串) */
    public static String textOf(Integer code) {
        OrgPositionStatusEnum value = ofCode(code);
        return value == null ? "" : value.text();
    }
}
