package com.jc.oa.hros.contract.enums;

/**
 * 合同侧只读的用工性质词面 (0~4, 与人事域 WorkTypeEnum 同码)。
 * 为什么在本域单列: 未签合同列表的 workTypeText 要用人事域口径, 但 contract 反向
 * import personnel 枚举是冻结回头边 (HrosCycleTest, 2026-11-07 从严刀删除);
 * 本枚举只承载列表文案 (照 hros/org OrgEmployeeWorkStatusEnum 先例)。
 * 值域由 hros_employee 的 DB CHECK 冻结, 词面照 WorkTypeEnum 抄;
 * personnel 改词表时此处同步 (钉测试 ContractNotSignedVocabularyTest 对照两域 textOf 逐字一致)。
 */
public enum ContractWorkTypeEnum {

    FULL_TIME(0, "全职"),
    INTERN(1, "实习"),
    PART_TIME(2, "兼职"),
    LABOR(3, "劳务"),
    OTHER(4, "其他");

    private final int code;
    private final String text;

    ContractWorkTypeEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        if (code == null) {
            return "";
        }
        for (ContractWorkTypeEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
