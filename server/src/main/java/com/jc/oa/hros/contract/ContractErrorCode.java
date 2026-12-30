package com.jc.oa.hros.contract;

import com.jc.oa.common.web.ErrorCode;

/**
 * 人事合同族错误码 (CTR-1xxx) —— 业务失败一律 HTTP 200 + envelope code。
 * 与电子合同台账桩 (CON-1xxx) 分前缀: 两表两套语义, 码段不复用 (排障时一眼分域)。
 */
public enum ContractErrorCode implements ErrorCode {

    /** 合同不存在 (含逻辑删 / id 非数字) */
    CONTRACT_NOT_FOUND("CTR-1001", "合同记录不存在或已删除"),

    /** 合同编号未删行内唯一 (DB partial unique 兜底) */
    CONTRACT_NO_DUPLICATE("CTR-1002", "合同编号「{}」已存在"),

    /** 签订对象不存在 / 已离职 (只能给在职员工签合同) */
    EMPLOYEE_NOT_FOUND("CTR-1003", "员工不存在或已删除"),

    /** 签订对象须在在职状态 (试用/正式) */
    EMPLOYEE_STATUS_INVALID("CTR-1004", "员工「{}」当前不在职，不能签订合同"),

    /** 合同类型不存在或已停用 */
    TYPE_NOT_FOUND("CTR-1005", "合同类型不存在或已停用"),

    /** 合同类型不适用于该员工的用工性质 */
    TYPE_WORK_TYPE_MISMATCH("CTR-1006", "合同类型「{}」不适用于该员工的用工性质"),

    /** 签约主体不存在 */
    COMPANY_NOT_FOUND("CTR-1007", "签约主体不存在或已删除"),

    /** 日期非 yyyy-MM-dd */
    DATE_INVALID("CTR-1008", "日期「{}」不是合法的 yyyy-MM-dd"),

    /** 结束日早于开始日 */
    DATE_RANGE_INVALID("CTR-1009", "合同结束日期 {} 早于开始日期 {}"),

    /** 固定期限/实习/劳务类合同必填结束日 */
    END_DATE_REQUIRED("CTR-1010", "该合同类型必须填写合同结束日期"),

    /** 无固定期限合同禁带结束日 */
    END_DATE_FORBIDDEN("CTR-1011", "无固定期限合同不需要填写结束日期"),

    /** 解除/终止/续签等动作的状态机闸 (带当前态文案) */
    STATUS_NOT_ALLOWED("CTR-1012", "合同当前状态「{}」不允许该操作"),

    /** 解除/终止日期须落在合同期内 */
    END_DATE_OUT_OF_RANGE("CTR-1013", "{}日期 {} 须在合同期 {} ~ {} 内"),

    /** 写侧 id 必须为数字串 */
    ID_INVALID("CTR-1014", "id「{}」不是合法数字");

    private final String code;
    private final String message;

    ContractErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
