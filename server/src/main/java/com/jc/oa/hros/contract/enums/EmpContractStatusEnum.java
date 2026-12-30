package com.jc.oa.hros.contract.enums;

import com.jc.oa.common.base.OaTexts;

/**
 * 员工合同状态机 (hros_emp_contract.status)。
 * 0 执行中 / 1 已解除 / 2 已到期 / 3 未执行 (起期在未来) / 4 已终止;
 * DB 写侧只落 0/1/3/4 —— 2 由读时按结束日现算 (ContractMapping.displayStatus), 无定时任务翻转。
 * 解除 (1) = 双方提前解约; 终止 (4) = 到期/法定情形结束, 两者都须填日期且落在合同期内。
 */
public enum EmpContractStatusEnum {

    ACTIVE(0, "执行中"),
    REMOVED(1, "已解除"),
    EXPIRED(2, "已到期"),
    NOT_STARTED(3, "未执行"),
    TERMINATED(4, "已终止");

    private final int code;
    private final String text;

    EmpContractStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public static EmpContractStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (EmpContractStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表) */
    public static String textOf(Integer code) {
        EmpContractStatusEnum found = ofCode(code);
        return found == null ? OaTexts.text("") : found.text();
    }
}
