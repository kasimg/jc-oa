package com.jc.oa.fin;

import com.jc.oa.common.web.ErrorCode;

/**
 * 公司账户写域错误码 (COA-xxxx, —— /coacct 页写动作:
 * 账户新增/编辑 (/api/coacct/save) 与删除 (/api/coacct/remove)。
 *
 * <p>提示语与本仓前端 {@code src/data/coaccts.ts} 的校验文案逐字同源 (两轨同一句人话);
 * 删除拦截带动态「主体 · 银行」段的分支由 {@code BizException(枚举, 拼好的句子)} 覆盖 message,
 * 本枚举只登记默认段与码位。</p>
 */
public enum CoAcctErrorCode implements ErrorCode {

    /** COA-0001 公司主体留空 */
    PAYER_EMPTY("COA-0001", "公司主体不能为空"),

    /** COA-0002 开户银行留空 */
    BANK_EMPTY("COA-0002", "开户银行不能为空"),

    /** COA-0003 银行账号留空 */
    ACCT_NO_EMPTY("COA-0003", "银行账号不能为空"),

    /** COA-0004 账号唯一 (归一化后比; 库侧 uk_co_account_no 兜底, 撞唯一折同句防 500) */
    ACCT_NO_DUP("COA-0004", "该银行账号已存在"),

    /** COA-0005 账户不存在 (编辑/删除按 CA 编码定位不到 live 行) */
    NOT_FOUND("COA-0005", "账户不存在"),

    /** COA-0006 被银行流水引用 (bank_flow → bank_account 折成 主体·银行 判, 本仓流水无对方账号列) */
    FLOW_USED("COA-0006", "已有流水挂在这个 {} · {} 上（本仓流水没有「对方账号」列，引用按 {} · {} 判），不能删除"),

    /** COA-0007 账户类型值域 (前端下拉限死两值, 此为服务端兜底) */
    KIND_BAD("COA-0007", "账户类型只能是 普通账户 或 还款账户");

    private final String code;

    private final String message;

    CoAcctErrorCode(String code, String message) {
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
