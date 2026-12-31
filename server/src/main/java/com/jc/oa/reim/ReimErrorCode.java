package com.jc.oa.reim;

import com.jc.oa.common.web.ErrorCode;

/**
 * 报销域错误码 (REIM-xxxx), 语义照契约 §2 逐字。
 * 业务失败恒 HTTP 200 + envelope code, 不用 4xx 表达。
 * REIM-0002/0003/0005/0006 四码随写端点退役 (引擎链回写不走业务码), 0001/0004/0007 存活面 = 引擎回写与 /mark-paid。
 */
public enum ReimErrorCode implements ErrorCode {

    /** REIM-0001 报销单不存在或已删除 (引擎回写按 form_id 定位镜像行) */
    NOT_FOUND("REIM-0001", "报销单不存在或已删除"),

    /** REIM-0004 表单校验失败 (mark-paid ids 空; 引擎回写金额缺失/费用类型兜底) */
    FORM_INVALID("REIM-0004", "表单校验失败"),

    /** REIM-0007 单号查重重试耗尽 (BXM+8 位 32 连撞 = 系统级异常, 走 envelope 不裸 500) */
    CODE_RETRY_EXHAUSTED("REIM-0007", "单号生成冲突重试耗尽"),

    /** REIM-0008 报销单当前状态不允许打款 (并发打款或重复提交打款拦截) */
    STATE_INVALID("REIM-0008", "报销单当前状态不允许打款"),

    /** REIM-0009 报销页签参数不合法 (GET /api/reimTabs?tab=mine|all) */
    TAB_INVALID("REIM-0009", "报销页签参数不合法"),

    /** REIM-0010 无权查看该报销页签 (缺少对应 act:reim.tab.* 权限点) */
    TAB_FORBIDDEN("REIM-0010", "无权查看该报销页签");

    private final String code;
    private final String message;

    ReimErrorCode(String code, String message) {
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
