package com.jc.oa.hros.contract.enums;

/**
 * 合同侧只读的员工在职状态词面 (-2/-1/1/2/3/4, 与人事域 WorkStatusEnum 同码)。
 * 为什么在本域单列: 未签合同列表的 workStatusText 要用人事域口径, 但 contract 反向
 * import personnel 枚举是冻结回头边 (HrosCycleTest, 2026-11-07 从严刀删除);
 * 本枚举只承载列表文案 (照 hros/org OrgEmployeeWorkStatusEnum 先例)。
 * 值域由 hros_employee 的 DB CHECK 冻结, 词面照 WorkStatusEnum 抄;
 * personnel 改词表时此处同步 (钉测试 ContractNotSignedVocabularyTest 对照两域 textOf 逐字一致)。
 */
public enum ContractWorkStatusEnum {

    GIVE_UP(-2, "放弃入职"),
    NOT_FILLED(-1, "未填写"),
    PROBATION(1, "试用"),
    FORMAL(2, "正式"),
    PRE_LEAVE(3, "待离职"),
    LEFT(4, "已离职");

    private final int code;
    private final String text;

    ContractWorkStatusEnum(int code, String text) {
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
        for (ContractWorkStatusEnum value : values()) {
            if (value.code == code) {
                return value.text;
            }
        }
        return "";
    }
}
