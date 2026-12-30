package com.jc.oa.common.trail;

import com.jc.oa.common.web.ErrorCode;

/**
 * 统一业务留痕错误码 (TRL-0001~0009): 业务失败 HTTP 200 + envelope code, 不造 4xx。
 */
public enum TrailErrorCode implements ErrorCode {

    /** TRL-0001 金额/时间归属/项目归属更正缺少原因 */
    REASON_REQUIRED("TRL-0001", "变更{}必须填写原因"),

    /** TRL-0002 单据类型无效或单据标识缺失 */
    DOC_INVALID("TRL-0002", "留痕单据信息不完整或类型无效"),

    /** TRL-0003 操作来源/操作人非法 */
    ACTOR_INVALID("TRL-0003", "留痕操作来源无效"),

    /** TRL-0004 字段变更列表为空 */
    CHANGES_EMPTY("TRL-0004", "字段变更记录不能为空"),

    /** TRL-0005 状态流转缺少前后状态 */
    STATUS_INVALID("TRL-0005", "状态流转需保留前后状态"),

    /** TRL-0006 对账确认快照为空 */
    SNAPSHOT_INVALID("TRL-0006", "对账确认快照不能为空"),

    /** TRL-0007 时间线查询条件非法 */
    QUERY_INVALID("TRL-0007", "查询条件无效"),

    /** TRL-0008 原始凭证记录为空 */
    SOURCE_INVALID("TRL-0008", "原始凭证记录不能为空"),

    /** TRL-0009 字段变更缺字段名 */
    FIELD_INVALID("TRL-0009", "字段变更必须填写字段名");

    private final String code;
    private final String message;

    TrailErrorCode(String code, String message) {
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
