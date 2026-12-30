package com.jc.oa.expense;

import com.jc.oa.common.web.ErrorCode;

/**
 * 费用域错误码 (EXP-xxxx): 登记/归属调整/更正/退款/收付/凭证关联校验失败。
 * HTTP 恒 200 + envelope code, 与全域一致。
 */
public enum ExpenseErrorCode implements ErrorCode {

    /** EXP-0017 费用记录不存在或已删除 */
    NOT_FOUND("EXP-0017", "费用记录不存在或已删除"),

    /** EXP-0018 费用登记/修改信息不完整或格式不正确 */
    FORM_INVALID("EXP-0018", "费用登记信息不完整或格式不正确"),

    /** EXP-0019 更正/退款/归属调整/收付登记须填写原因 */
    REASON_REQUIRED("EXP-0019", "更正、退款或归属调整须填写原因"),

    /** EXP-0020 退款金额须大于 0 且不超过当前有效费用金额 */
    REFUND_INVALID("EXP-0020", "退款金额须大于 0 且不超过费用金额"),

    /** EXP-0021 同一凭证已关联本费用 */
    VOUCHER_DUPLICATE("EXP-0021", "该凭证已关联本费用"),

    /** EXP-0022 报销单已关联其他费用记录 (同一笔费用只计一次) */
    VOUCHER_IN_USE("EXP-0022", "该报销单已关联其他费用记录"),

    /** EXP-0023 凭证类型或引用无效 (报销单仅可关联项目专项费用) */
    VOUCHER_INVALID("EXP-0023", "凭证类型或引用无效：报销单仅可关联项目专项费用");

    private final String code;
    private final String message;

    ExpenseErrorCode(String code, String message) {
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
