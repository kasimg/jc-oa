package com.jc.oa.hros.org.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 数据范围四类对象 (§7.8 scope/info 的四个键)。
 * code = 原站请求/响应键名 (snake_case), 同时是 hros_data_scope_setting /
 * hros_data_scope_object 的 scope_type 列值, 三处同一词表。
 * contract_company / business_line 在沙箱无实体源: 读口恒回空对象, 明细不接受具体 id。
 */
public enum OrgScopeTypeEnum {

    /** 部门树 */
    DEPT("dept"),

    /** 工作区域树 */
    WORK_AREA("work_area"),

    /** 签约主体 (沙箱无实体源) */
    CONTRACT_COMPANY("contract_company"),

    /** 业务线 (沙箱无实体源) */
    BUSINESS_LINE("business_line");

    private final String code;

    OrgScopeTypeEnum(String code) {
        this.code = code;
    }

    /** 范围类型码 (入库值与 JSON 键同形) */
    public String code() {
        return code;
    }

    /** 解析入参 (可空语义: null = 不在四类枚举内, 调用方折 ORG-1089) */
    public static OrgScopeTypeEnum parseOrNull(String rawType) {
        String normalized = OaTexts.trim(OaTexts.text(rawType));
        for (OrgScopeTypeEnum type : values()) {
            if (type.code.equals(normalized)) {
                return type;
            }
        }
        return null;
    }

    /** 是否在沙箱有实体树可校验 (dept / work_area) */
    public boolean hasEntitySource() {
        return this == DEPT || this == WORK_AREA;
    }
}
