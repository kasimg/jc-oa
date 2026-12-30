package com.jc.oa.msg;

import com.jc.oa.common.web.ErrorCode;

/**
 * 消息域错误码 (MSG-0001), 语义照契约 message.md §2 逐字。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 * 读不改状态、无状态机, 一条码即够 (read-all / publish 的其余失败走系统码)。
 */
public enum MsgErrorCode implements ErrorCode {

    /** MSG-0001 公告标题为必填 (publish 入参校验; body 可空) */
    TITLE_REQUIRED("MSG-0001", "公告标题为必填"),

    /** MSG-0002 消息不存在 (read 单条已读: id 定位不到 / 不是发给当前人的 / 已被隐藏 —— 视角隔离下三种合一句, 不泄露他人行的存在) */
    NOT_FOUND("MSG-0002", "消息不存在"),

    /** MSG-0003 模板不存在 (模板保存/恢复按 msg_type 定位不到) */
    TPL_NOT_FOUND("MSG-0003", "消息模板不存在"),

    /** MSG-0004 模板标题必填 */
    TPL_TITLE_REQUIRED("MSG-0004", "模板标题为必填"),

    /** MSG-0005 模板正文必填 */
    TPL_CONTENT_REQUIRED("MSG-0005", "模板正文为必填"),

    /** MSG-0006 模板使用了代码未声明的变量 (前端自造变量名) */
    TPL_VAR_UNKNOWN("MSG-0006", "模板使用了未声明的变量: {}"),

    /** MSG-0007 模板缺少变量占位 (声明了但正文没用) */
    TPL_VAR_MISSING("MSG-0007", "模板缺少变量占位: {}"),

    /** MSG-0008 标题超长 (列宽 200) */
    TPL_TITLE_TOO_LONG("MSG-0008", "模板标题最多 200 字"),

    /** MSG-0009 正文超长 (TEXT 列, 2000 为界面可维护上限) */
    TPL_CONTENT_TOO_LONG("MSG-0009", "模板正文最多 2000 字"),

    /** MSG-0010 未注册模板不可编辑 (无变量契约可校验) */
    TPL_NOT_EDITABLE("MSG-0010", "该模板未在代码注册变量契约, 不可编辑");

    private final String code;
    private final String message;

    MsgErrorCode(String code, String message) {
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
