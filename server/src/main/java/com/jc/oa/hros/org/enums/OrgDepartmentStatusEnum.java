package com.jc.oa.hros.org.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 部门状态值域枚举 (V125 hros_department.status)。
 * 〔翻案依据 org.md §7.1〕部门 status 为反向编号: 2=启用 实测钉正 (org 样与探测轮一致),
 * 与岗位侧 1=启用/2=停用 体系相反 —— 两实体禁共用枚举, 岗位另有 OrgPositionStatusEnum。
 * 1=停用 的具体码值原站不可观测 (回收站只观测到「不在 tree」), 取 1 属沙箱裁量。
 */
public enum OrgDepartmentStatusEnum {

    CLOSED(1, "已停用"),
    OPEN(2, "启用");

    private final int code;
    private final String text;

    OrgDepartmentStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 可空语义方法 (红线 10「查无」口径): null = 非码值 */
    public static OrgDepartmentStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (OrgDepartmentStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        OrgDepartmentStatusEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }
}
